package com.xingsen.rainmusic.data

import android.content.Context
import android.util.LruCache
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale

/**
 * ReplayGain 读取与缓存。
 *
 * 标签本身没有统一的系统 API 可读（MediaMetadataRetriever 不暴露 ReplayGain），所以直接解析文件头：
 * - MP3/ID3v2：`TXXX` 帧里的 `REPLAYGAIN_TRACK_GAIN` / `REPLAYGAIN_ALBUM_GAIN`
 * - FLAC：`VORBIS_COMMENT` 元数据块里的同名键
 * - MP4/M4A：`moov → udta → meta → ilst → ----` 的 free-form 标签
 *
 * 取值优先 track（单曲增益），缺失时退回 album（整张专辑增益）——这也是原型的「音量均衡」只有一个开关
 * 时的合理语义：用户要的是"响度统一"，不是"选哪种基准"。
 */
class ReplayGainRepository(private val context: Context) {

    /** NaN 当作"已确认没有标签"的哨兵，避免同一首无标签的歌每次切回都重复读盘 */
    private val cache = LruCache<Long, Float>(96)

    suspend fun gainDb(song: Song): Float? = withContext(Dispatchers.IO) {
        cache.get(song.id)?.let { cached -> return@withContext if (cached.isNaN()) null else cached }
        val value = runCatching { TagReader.read(context, song) }.getOrNull()
        cache.put(song.id, value ?: Float.NaN)
        value
    }
}

/** 文件头解析。所有读取都走随机访问，MP4 的 moov 在文件尾部时同样能定位到。 */
internal object TagReader {

    fun read(context: Context, song: Song): Float? {
        val pfd = context.contentResolver.openFileDescriptor(song.uri, "r") ?: return null
        return try {
            FileInputStream(pfd.fileDescriptor).use { stream ->
                val channel = stream.channel
                val head = channel.readAt(0, 12) ?: return null
                when {
                    head.startsWithAscii("ID3") -> readId3(channel)
                    head.startsWithAscii("fLaC") -> readFlac(channel)
                    head.size >= 8 && head.startsWithAscii("ftyp", offset = 4) ->
                        readMp4(channel, channel.size())
                    else -> null
                }
            }
        } finally {
            // FileInputStream 关闭时已经关掉了底层 fd，这里只做兜底，失败不影响结果
            runCatching { pfd.close() }
        }
    }

    // ---------- ID3v2 ----------

    private fun readId3(channel: FileChannel): Float? {
        val header = channel.readAt(0, 10) ?: return null
        val major = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val tagEnd = 10L + synchsafe(header, 6)
        var pos = 10L

        // v2.3 的扩展头长度是普通 32 位大端，v2.4 是 synchsafe，两者差 4 字节头
        if (flags and 0x40 != 0) {
            val ext = channel.readAt(pos, 4) ?: return null
            val extSize = if (major >= 4) synchsafe(ext, 0) else be32(ext, 0)
            pos += if (major >= 4) extSize.toLong() else extSize + 4L
        }

        // v2.2 的帧头是 3(ID) + 3(size)；v2.3 / v2.4 是 4(ID) + 4(size) + 2(flags)。
        // 那 2 字节 flags 极易漏掉，一旦按 8 字节推进，从第二帧起就整段错位，TXXX 永远读不到。
        val idSize = if (major == 2) 3 else 4
        val sizeSize = if (major == 2) 3 else 4
        val flagSize = if (major == 2) 0 else 2
        val frameHeaderSize = idSize + sizeSize + flagSize
        var track: Float? = null
        var album: Float? = null

        while (pos + frameHeaderSize <= tagEnd) {
            val frameHeader = channel.readAt(pos, frameHeaderSize) ?: break
            if (frameHeader[0].toInt() == 0) break // 进入 padding
            val id = String(frameHeader, 0, idSize, Charsets.ISO_8859_1)
            val frameSize = when {
                major == 2 -> (frameHeader[3].u() shl 16) or (frameHeader[4].u() shl 8) or frameHeader[5].u()
                major >= 4 -> synchsafe(frameHeader, 4)
                else -> be32(frameHeader, 4)
            }
            val dataStart = pos + frameHeaderSize
            if (frameSize <= 0 || dataStart + frameSize > tagEnd) break

            if (id == "TXXX" || id == "TXX") {
                val data = channel.readAt(dataStart, frameSize)
                if (data != null) {
                    val (name, db) = parseTxxx(data)
                    when (name.uppercase(Locale.US)) {
                        "REPLAYGAIN_TRACK_GAIN" -> track = db
                        "REPLAYGAIN_ALBUM_GAIN" -> album = db
                    }
                }
            }
            pos = dataStart + frameSize
            if (track != null && album != null) break
        }
        return track ?: album
    }

    /** TXXX = 编码字节 + 描述（空字符结尾）+ 值 */
    private fun parseTxxx(data: ByteArray): Pair<String, Float?> {
        if (data.size < 2) return "" to null
        val encoding = data[0].toInt() and 0xFF
        var index = 1
        val description = StringBuilder()
        if (encoding == 1 || encoding == 2) {
            while (index + 1 < data.size) {
                val lo = data[index].u()
                val hi = data[index + 1].u()
                index += 2
                if (lo == 0 && hi == 0) break
                description.append(((hi shl 8) or lo).toChar())
            }
        } else {
            while (index < data.size && data[index].toInt() != 0) {
                description.append((data[index].u()).toChar())
                index++
            }
            index++ // 跳过结尾的 0
        }
        if (index > data.size) index = data.size
        val charset = if (encoding == 3) Charsets.UTF_8 else Charsets.ISO_8859_1
        val value = String(data, index, data.size - index, charset)
        // enc=1 的 UTF-16 描述常带 BOM，比较前要剥掉
        return description.toString().trim('\uFEFF', '\u0000', ' ') to parseDb(value)
    }

    // ---------- FLAC ----------

    private fun readFlac(channel: FileChannel): Float? {
        var pos = 4L
        var guard = 0
        while (guard++ < 64) {
            val head = channel.readAt(pos, 4) ?: return null
            val isLast = (head[0].toInt() and 0x80) != 0
            val type = head[0].toInt() and 0x7F
            val length = (head[1].u() shl 16) or (head[2].u() shl 8) or head[3].u()
            val dataStart = pos + 4
            if (type == 4) { // VORBIS_COMMENT
                val data = channel.readAt(dataStart, length) ?: return null
                return parseVorbisComment(data)
            }
            pos = dataStart + length
            if (isLast) return null
        }
        return null
    }

    private fun parseVorbisComment(data: ByteArray): Float? {
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (buffer.remaining() < 4) return null
        val vendorLength = buffer.int
        if (vendorLength < 0 || vendorLength > buffer.remaining()) return null
        buffer.position(buffer.position() + vendorLength)
        if (buffer.remaining() < 4) return null
        val count = buffer.int
        var track: Float? = null
        var album: Float? = null
        var index = 0
        while (index < count && buffer.remaining() >= 4) {
            val length = buffer.int
            if (length < 0 || length > buffer.remaining()) break
            val entry = ByteArray(length)
            buffer.get(entry)
            val text = String(entry, Charsets.UTF_8)
            val split = text.indexOf('=')
            if (split > 0) {
                val key = text.substring(0, split).uppercase(Locale.US)
                val db = parseDb(text.substring(split + 1))
                when (key) {
                    "REPLAYGAIN_TRACK_GAIN" -> track = db
                    "REPLAYGAIN_ALBUM_GAIN" -> album = db
                }
            }
            index++
        }
        return track ?: album
    }

    // ---------- MP4 / M4A ----------

    private fun readMp4(channel: FileChannel, fileSize: Long): Float? {
        var pos = 0L
        while (pos + 8 <= fileSize) {
            val head = channel.readAt(pos, 8) ?: return null
            val type = String(head, 4, 4, Charsets.ISO_8859_1)
            var size = be32(head, 0).toLong() and 0xFFFFFFFFL
            if (size == 0L) size = fileSize - pos
            if (size < 8) return null
            if (type == "moov") {
                val found = HashMap<String, Float?>()
                scanMp4(channel, pos + 8, minOf(pos + size, fileSize), found)
                return found["replaygain_track_gain"] ?: found["replaygain_album_gain"]
            }
            pos += size
        }
        return null
    }

    /** 递归遍历容器原子；只有 free-form（`----`）才读内容 */
    private fun scanMp4(
        channel: FileChannel,
        start: Long,
        end: Long,
        out: MutableMap<String, Float?>
    ) {
        var pos = start
        while (pos + 8 <= end) {
            val head = channel.readAt(pos, 8) ?: return
            val type = String(head, 4, 4, Charsets.ISO_8859_1)
            var size = be32(head, 0).toLong() and 0xFFFFFFFFL
            if (size == 0L) size = end - pos
            if (size < 8) return
            val childStart = pos + 8
            val childEnd = minOf(pos + size, end)
            when (type) {
                // meta 在尺寸/类型之后多 4 字节 version+flags
                "meta" -> scanMp4(channel, childStart + 4, childEnd, out)
                "udta", "ilst" -> scanMp4(channel, childStart, childEnd, out)
                "----" -> readFreeform(channel, childStart, childEnd, out)
            }
            pos += size
        }
    }

    /** `----` 里：mean 是命名空间，name 是键名，data 是值（前 8 字节是类型/区域标记） */
    private fun readFreeform(
        channel: FileChannel,
        start: Long,
        end: Long,
        out: MutableMap<String, Float?>
    ) {
        var name: String? = null
        var value: Float? = null
        var pos = start
        while (pos + 8 <= end) {
            val head = channel.readAt(pos, 8) ?: return
            val type = String(head, 4, 4, Charsets.ISO_8859_1)
            var size = be32(head, 0).toLong() and 0xFFFFFFFFL
            if (size == 0L) size = end - pos
            if (size < 8) return
            val payload = channel.readAt(pos + 8, (size - 8).toInt())
            if (payload != null) {
                when (type) {
                    "name" -> name = String(payload, Charsets.UTF_8).trim('\u0000')
                    "data" -> if (payload.size > 8) {
                        value = parseDb(String(payload, 8, payload.size - 8, Charsets.UTF_8))
                    }
                }
            }
            pos += size
        }
        val key = name ?: return
        out[key.lowercase(Locale.US)] = value
    }

    // ---------- 公共 ----------

    /** "-7.53 dB" / "+3.2 dB" / "-7.53" 统一转成分贝数值 */
    private fun parseDb(raw: String): Float? {
        // 注意 substringBefore 的第二个参数是"找不到时的返回值"，默认才是返回原串（即接着往后处理）
        val cleaned = raw
            .replace('\u0000', ' ')
            .replace(',', '.')
            .substringBefore("dB")
            .substringBefore("db")
            .trim()
        return cleaned.toFloatOrNull()
    }

    private fun synchsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun be32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].u()) shl 24) or
            ((bytes[offset + 1].u()) shl 16) or
            ((bytes[offset + 2].u()) shl 8) or
            bytes[offset + 3].u()

    private fun Byte.u(): Int = toInt() and 0xFF

    private fun ByteArray.startsWithAscii(magic: String, offset: Int = 0): Boolean {
        if (size < offset + magic.length) return false
        for (i in magic.indices) {
            if (this[offset + i].toInt() != magic[i].code) return false
        }
        return true
    }

    private fun FileChannel.readAt(offset: Long, length: Int): ByteArray? {
        if (length <= 0) return null
        val buffer = ByteBuffer.allocate(length)
        var read = 0
        while (read < length) {
            val count = read(buffer, offset + read)
            if (count <= 0) break
            read += count
        }
        if (read < length) {
            return if (read == 0) null else buffer.array().copyOf(read)
        }
        return buffer.array()
    }
}
