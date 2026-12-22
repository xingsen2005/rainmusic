package com.xingsen.rainmusic.data.tag

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * 极简 ID3v2 读写器（只做音频标签编辑需要的部分，不引第三方库）。
 *
 * 为什么手写而不上 jaudiotagger：那套库依赖 `java.nio.file`，本项目 minSdk 24 上没有
 * （`java.nio.file` 是 API 26），要么整包 desugar 要么把 minSdk 抬上去，两个代价都比
 * 这段代码大。我们只需要「改 5 个文本帧 + 1 个封面帧」，规矩范围内的实现只有两百来行。
 *
 * 策略是**保留一切我们不认识的帧**（歌词 USLT、作曲 TCOM、ReplayGain 的 TXXX…），
 * 只替换/删除受管帧。整块重写而不是原地打补丁：体积会变（封面可能大很多），
 * 原地改会留下半截旧帧。
 *
 * 会主动拒绝而不是硬来的情况：
 * - **ID3v2.2**（3 字符帧 ID）：帧结构完全不同，混着写会把标签写坏。这类文件极少。
 * - **整标签 unsynchronisation**（头标志位 0x80）：按字节替换 0xFF 的方案会让帧偏移全错，
 *   而我们只读不改那部分，无法保证重写后仍然合法。
 * 拒绝时抛 [TagWriteException]，UI 会把它原样显示给用户，不会静默失败。
 */
internal object Mp3Tag {

    private const val ID_TITLE = "TIT2"
    private const val ID_ARTIST = "TPE1"
    private const val ID_ALBUM = "TALB"
    private const val ID_GENRE = "TCON"
    private const val ID_YEAR_V23 = "TYER"
    private const val ID_YEAR_V24 = "TDRC"
    private const val ID_APIC = "APIC"

    /** 留 1KB 空白，让后续其它工具（或又一次编辑）有原地写入的余地 */
    private const val PADDING = 1024

    private const val ID3V1_SIZE = 128

    private class Frame(val id: String, val flags: Int, val body: ByteArray)

    private class Parsed(
        /** 0 表示文件没有 ID3v2 标签 */
        val version: Int,
        val frames: List<Frame>,
        /** 音频数据在文件中的起始偏移（跳过整个标签） */
        val audioStart: Long
    )

    fun write(file: File, values: TagValues) {
        val parsed = parse(file)
        val version = if (parsed.version == 0) 3 else parsed.version
        val frames = rebuild(parsed, values, version)
        val tag = buildTag(version, frames)
        splice(file, tag, parsed.audioStart)
    }

    // ---------------------------------------------------------------- 读

    private fun parse(file: File): Parsed = RandomAccessFile(file, "r").use { raf ->
        val header = ByteArray(10)
        if (raf.read(header) < 10) return@use Parsed(0, emptyList(), 0)
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() ||
            header[2] != '3'.code.toByte()
        ) {
            // 没有 ID3v2：音频从 0 开始（末尾的 ID3v1 在 splice 时再剥）
            return@use Parsed(0, emptyList(), 0)
        }

        val version = header[3].toInt() and 0xff
        if (version < 3) throw TagWriteException("ID3v2.2")
        val flags = header[5].toInt() and 0xff
        if (flags and 0x80 != 0) throw TagWriteException("ID3v2 unsync")

        val tagSize = syncSafe(header, 6)
        var pos = 10L
        val tagEnd = 10L + tagSize

        // 扩展头：v2.3 的长度不含自身 4 字节，v2.4 的长度含自身且为 syncsafe
        if (flags and 0x40 != 0) {
            val ext = ByteArray(4)
            raf.seek(pos)
            raf.readFully(ext)
            pos += if (version >= 4) syncSafe(ext, 0).toLong() else 4L + plain32(ext, 0)
        }

        val frames = mutableListOf<Frame>()
        while (pos + 10 <= tagEnd) {
            raf.seek(pos)
            val fh = ByteArray(10)
            if (raf.read(fh) < 10) break
            val id = String(fh, 0, 4, StandardCharsets.ISO_8859_1)
            // 帧区结束就是填充区：填充是 0x00，不可能构成合法帧 ID
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break
            val size = if (version >= 4) syncSafe(fh, 4) else plain32(fh, 4)
            if (size <= 0 || pos + 10 + size > tagEnd) break
            val frameFlags = ((fh[8].toInt() and 0xff) shl 8) or (fh[9].toInt() and 0xff)
            val body = ByteArray(size)
            raf.seek(pos + 10)
            raf.readFully(body)
            frames += Frame(id, frameFlags, body)
            pos += 10 + size
        }

        // v2.4 的页脚（标志位 0x10）不计入 tagSize，音频还要再往后 10 字节
        val audioStart = tagEnd + if (flags and 0x10 != 0) 10 else 0
        Parsed(version, frames, audioStart)
    }

    // ---------------------------------------------------------------- 重组

    private fun rebuild(parsed: Parsed, values: TagValues, version: Int): List<Frame> {
        val managed = setOf(ID_TITLE, ID_ARTIST, ID_ALBUM, ID_GENRE, ID_YEAR_V23, ID_YEAR_V24)
        val dropCover = values.cover != CoverUpdate.Keep

        val kept = parsed.frames.filter { frame ->
            frame.id !in managed && !(dropCover && frame.id == ID_APIC)
        }

        val added = mutableListOf<Frame>()
        fun text(id: String, value: String) {
            if (value.isNotBlank()) added += textFrame(id, value.trim(), version)
        }
        text(ID_TITLE, values.title)
        text(ID_ARTIST, values.artist)
        text(ID_ALBUM, values.album)
        text(ID_GENRE, values.genre)
        val year = values.year.filter { it.isDigit() }.take(4)
        if (year.length == 4) text(if (version >= 4) ID_YEAR_V24 else ID_YEAR_V23, year)

        val cover = values.cover
        if (cover is CoverUpdate.Replace) added += apicFrame(cover, version)

        // 顺序在 ID3v2 里没有语义（读取方按帧 ID 查），追加到末尾最简单也最不会错位
        return kept + added
    }

    private fun textFrame(id: String, text: String, version: Int): Frame {
        val body = if (version >= 4) {
            // v2.4 支持 UTF-8（编码字节 3）
            byteArrayOf(3) + text.toByteArray(StandardCharsets.UTF_8)
        } else {
            // v2.3 没有 UTF-8，只能 UTF-16 + BOM
            byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(StandardCharsets.UTF_16LE)
        }
        return Frame(id, 0, body)
    }

    private fun apicFrame(cover: CoverUpdate.Replace, version: Int): Frame {
        val out = java.io.ByteArrayOutputStream()
        out.write(if (version >= 4) 3 else 0)                 // 文本编码：简介字段用
        // 注意：MIME 与简介在 v2.3 里恒为 ISO-8859-1 单字节 0 结尾，编码字节不影响它们
        out.write(cover.mime.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0)
        out.write(3)                                          // 图片类型 3 = 正面封面
        out.write(0)                                          // 空简介 + 终止符
        out.write(cover.jpeg)
        return Frame(ID_APIC, 0, out.toByteArray())
    }

    private fun buildTag(version: Int, frames: List<Frame>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        frames.forEach { frame ->
            val header = ByteArray(10)
            val idBytes = frame.id.toByteArray(StandardCharsets.ISO_8859_1)
            System.arraycopy(idBytes, 0, header, 0, minOf(4, idBytes.size))
            if (version >= 4) writeSyncSafe(header, 4, frame.body.size) else writePlain32(header, 4, frame.body.size)
            header[8] = ((frame.flags shr 8) and 0xff).toByte()
            header[9] = (frame.flags and 0xff).toByte()
            out.write(header)
            out.write(frame.body)
        }

        val bodySize = out.size() + PADDING
        val result = ByteArray(10 + bodySize)
        result[0] = 'I'.code.toByte()
        result[1] = 'D'.code.toByte()
        result[2] = '3'.code.toByte()
        result[3] = version.toByte()
        result[4] = 0
        result[5] = 0                       // 无 unsync / 无扩展头 / 无页脚
        writeSyncSafe(result, 6, bodySize)
        val frameBytes = out.toByteArray()
        System.arraycopy(frameBytes, 0, result, 10, frameBytes.size)
        // 其余留给 0x00 填充
        return result
    }

    // ---------------------------------------------------------------- 落盘

    private fun splice(file: File, tag: ByteArray, audioStart: Long) {
        val end = audioEnd(file)
        if (end <= audioStart) throw TagWriteException("no audio data")

        val temp = File(file.parentFile, file.name + ".tagtmp")
        try {
            RandomAccessFile(file, "r").use { src ->
                temp.outputStream().buffered(1 shl 16).use { dst ->
                    dst.write(tag)
                    src.seek(audioStart)
                    val buffer = ByteArray(1 shl 16)
                    var remaining = end - audioStart
                    while (remaining > 0) {
                        val read = src.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (read <= 0) break
                        dst.write(buffer, 0, read)
                        remaining -= read
                    }
                }
            }
            if (!file.delete() || !temp.renameTo(file)) throw IOException("replace failed")
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    /** 尾部 128 字节若是 ID3v1（"TAG"），重写时一并丢掉：它存的是旧值，留着会让部分播放器显示旧信息 */
    private fun audioEnd(file: File): Long {
        val length = file.length()
        if (length <= ID3V1_SIZE) return length
        return RandomAccessFile(file, "r").use { raf ->
            raf.seek(length - ID3V1_SIZE)
            val tag = ByteArray(3)
            raf.readFully(tag)
            val isV1 = tag[0] == 'T'.code.toByte() && tag[1] == 'A'.code.toByte() &&
                tag[2] == 'G'.code.toByte()
            if (isV1) length - ID3V1_SIZE else length
        }
    }

    // ---------------------------------------------------------------- 工具

    private fun syncSafe(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0x7f) shl 21) or
            ((b[off + 1].toInt() and 0x7f) shl 14) or
            ((b[off + 2].toInt() and 0x7f) shl 7) or
            (b[off + 3].toInt() and 0x7f)

    private fun plain32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xff) shl 24) or
            ((b[off + 1].toInt() and 0xff) shl 16) or
            ((b[off + 2].toInt() and 0xff) shl 8) or
            (b[off + 3].toInt() and 0xff)

    private fun writeSyncSafe(b: ByteArray, off: Int, value: Int) {
        b[off] = ((value shr 21) and 0x7f).toByte()
        b[off + 1] = ((value shr 14) and 0x7f).toByte()
        b[off + 2] = ((value shr 7) and 0x7f).toByte()
        b[off + 3] = (value and 0x7f).toByte()
    }

    private fun writePlain32(b: ByteArray, off: Int, value: Int) {
        b[off] = ((value shr 24) and 0xff).toByte()
        b[off + 1] = ((value shr 16) and 0xff).toByte()
        b[off + 2] = ((value shr 8) and 0xff).toByte()
        b[off + 3] = (value and 0xff).toByte()
    }
}
