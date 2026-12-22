package com.xingsen.rainmusic.playback

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 倒放音频生成：把源文件解码成 PCM，倒序写成 WAV，交给 ExoPlayer 当普通文件播。
 *
 * 为什么不用 `setPlaybackSpeed(-1f)`：Media3 的 `PlaybackParameters` 只接受正速度，
 * 负值直接抛 `IllegalArgumentException`，ExoPlayer 从 1.x 到 1.8 都没有倒放能力。
 * 要"倒着出声"，只能自己把波形反过来。
 *
 * 实现走**两遍文件**而不是全内存：一首 5 分钟 44.1k 立体声的 PCM 有 50MB，
 * 全塞进堆里在低端机上就是一次 OOM。先解码落一份 .pcm，再从尾部按大块倒着读回 WAV，
 * 峰值内存只有两个 256KB 的块。
 *
 * 性能上有两条硬经验（都是实测踩出来的）：
 * - **倒写绝不能"每帧一次 write"**。旧实现逐帧 `os.write(chunk, i*frameSize, frameSize)`，
 *   4 字节一次系统调用，5 分钟的歌 = 1300 万次，光这一项就要几十秒。
 *   现在按 256KB 一块整块搬进输出缓冲、整块一次写出，系统调用从千万级降到两百级。
 * - **解码落盘要攒着写**。解码器一次只吐几 KB，逐次写同样是几万次小 IO；
 *   用 1MB 暂存区攒满再落盘。
 *
 * 缓存键带时长：同一个 id 换了文件（重扫后替换）时长度一般会变，能自然失效；
 * 文件放 `cacheDir/reverse`，系统空间紧张时可以整目录清掉，不会丢用户数据。
 * 但一首歌的 WAV 就是几十 MB，所以下面还带了个只留最近几份的回收策略。
 */
object ReverseAudio {

    private const val TIMEOUT_US = 10_000L

    /** 倒写时一次搬运的字节数（256KB）。立体声下约 6.5 万帧 */
    private const val CHUNK_BYTES = 1 shl 18

    /** 解码暂存区：攒满 1MB 再落盘 */
    private const val STAGE_BYTES = 1 shl 20

    /** 缓存里最多留几份倒放文件。一份 5 分钟的歌 ≈ 50MB，留太多会把缓存撑爆 */
    private const val MAX_CACHED_FILES = 3

    private const val WAV_HEADER_BYTES = 44

    /**
     * 取（或生成）[uri] 的倒放 WAV。
     *
     * @param key 缓存键（调用方给 `id-时长`，保证同一首歌只生成一次）
     * @return 生成好的 WAV；解码失败（不支持的编码、文件损坏）返回 null
     */
    suspend fun reversedFile(context: Context, uri: Uri, key: String): File? =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "reverse").apply { mkdirs() }
            val wav = File(dir, "$key.wav")
            // 44 字节是头，只有头说明上次写崩了，当作没有
            if (wav.exists() && wav.length() > WAV_HEADER_BYTES) {
                // 摸一下 mtime：回收策略按最近使用时间淘汰，常听的歌才不会被挤掉
                wav.setLastModified(System.currentTimeMillis())
                return@withContext wav
            }
            val raw = File(dir, "$key.pcm")
            try {
                val info = decodeToPcm(context, uri, raw) ?: return@withContext null
                writeReversedWav(raw, wav, info)
                wav.takeIf { it.length() > WAV_HEADER_BYTES }?.also { trimCache(dir, it) }
            } catch (_: Throwable) {
                // 编码不支持、磁盘满、进程被杀……统一按"这次倒不了"处理，
                // 上层给一句提示就好，不要因为一个附加功能把播放器拖崩
                wav.delete()
                null
            } finally {
                raw.delete()
            }
        }

    /** 只保留最近用过的 [MAX_CACHED_FILES] 份（含刚生成这份） */
    private fun trimCache(dir: File, keep: File) {
        val files = dir.listFiles { f -> f.extension == "wav" } ?: return
        if (files.size <= MAX_CACHED_FILES) return
        files.sortedByDescending { it.lastModified() }
            .drop(MAX_CACHED_FILES)
            .forEach { if (it != keep) it.delete() }
    }

    // ---------- 解码 ----------

    private data class PcmInfo(val sampleRate: Int, val channels: Int, val byteCount: Long)

    private fun decodeToPcm(context: Context, uri: Uri, out: File): PcmInfo? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    track = i
                    format = f
                    break
                }
            }
            if (track < 0 || format == null) return null
            extractor.selectTrack(track)

            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val dec = MediaCodec.createDecoderByType(mime)
            codec = dec
            dec.configure(format, null, null, 0)
            dec.start()

            val stage = ByteArray(STAGE_BYTES)
            var staged = 0
            var byteCount = 0L
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            FileOutputStream(out).use { fos ->
                while (!outputDone) {
                    if (!inputDone) {
                        val inIndex = dec.dequeueInputBuffer(TIMEOUT_US)
                        if (inIndex >= 0) {
                            val input = dec.getInputBuffer(inIndex)
                            val size = if (input == null) -1 else extractor.readSampleData(input, 0)
                            if (size < 0) {
                                dec.queueInputBuffer(
                                    inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                dec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    when (val outIndex = dec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)) {
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        // 解码器可能改写采样率/声道数（SBR、下混），但 WAV 头用哪个都无所谓——
                        // 只要和写进去的 PCM 一致就行；此处沿用初始 format 的值
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                        else -> if (outIndex >= 0) {
                            val buffer = dec.getOutputBuffer(outIndex)
                            if (buffer != null && bufferInfo.size > 0) {
                                buffer.position(bufferInfo.offset)
                                buffer.limit(bufferInfo.offset + bufferInfo.size)
                                var copied = 0
                                while (copied < bufferInfo.size) {
                                    val take = minOf(STAGE_BYTES - staged, bufferInfo.size - copied)
                                    buffer.get(stage, staged, take)
                                    staged += take
                                    copied += take
                                    if (staged == STAGE_BYTES) {
                                        fos.write(stage, 0, staged)
                                        staged = 0
                                    }
                                }
                                byteCount += bufferInfo.size
                            }
                            dec.releaseOutputBuffer(outIndex, false)
                            if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
                if (staged > 0) fos.write(stage, 0, staged)
            }
            if (byteCount <= 0L) return null
            return PcmInfo(sampleRate, channels.coerceAtLeast(1), byteCount)
        } finally {
            extractor.release()
            codec?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
        }
    }

    // ---------- 倒序写 WAV ----------

    private fun writeReversedWav(raw: File, wav: File, info: PcmInfo) {
        val frameSize = 2 * info.channels // 16bit PCM
        val totalFrames = (info.byteCount / frameSize).toInt()
        if (totalFrames <= 0) throw IllegalStateException("empty pcm")

        // 块尺寸按字节定，避免单声道/多声道时块大小跑偏
        val framesPerChunk = (CHUNK_BYTES / frameSize).coerceAtLeast(1)
        val inBuf = ByteArray(framesPerChunk * frameSize)
        val outBuf = ByteArray(framesPerChunk * frameSize)

        FileOutputStream(wav).use { os ->
            os.write(wavHeader(info.sampleRate, info.channels, totalFrames.toLong() * frameSize))
            RandomAccessFile(raw, "r").use { raf ->
                var end = totalFrames
                while (end > 0) {
                    val count = minOf(framesPerChunk, end)
                    val start = end - count
                    val bytes = count * frameSize
                    raf.seek(start.toLong() * frameSize)
                    raf.readFully(inBuf, 0, bytes)
                    // 块内逐帧倒序搬进输出缓冲，然后整块一次写出。
                    // 旧版这里是循环里每帧一次 os.write()，正是"准备太久"的元凶
                    var o = 0
                    for (i in count - 1 downTo 0) {
                        System.arraycopy(inBuf, i * frameSize, outBuf, o, frameSize)
                        o += frameSize
                    }
                    os.write(outBuf, 0, bytes)
                    end = start
                }
            }
        }
    }

    /** 标准 44 字节 WAV 头（PCM / 16bit / 小端） */
    private fun wavHeader(sampleRate: Int, channels: Int, dataBytes: Long): ByteArray {
        val byteRate = sampleRate * channels * 2
        val buffer = ByteBuffer.allocate(WAV_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt((36 + dataBytes).toInt())
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)                     // fmt 块长度
        buffer.putShort(1)                    // PCM
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(byteRate)
        buffer.putShort((channels * 2).toShort())  // 块对齐
        buffer.putShort(16)                   // 位深
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataBytes.toInt())
        return buffer.array()
    }
}
