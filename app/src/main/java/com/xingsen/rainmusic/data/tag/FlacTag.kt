package com.xingsen.rainmusic.data.tag

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * FLAC 标签写入器：Vorbis Comment（块类型 4）+ PICTURE（块类型 6）。
 *
 * 和 MP3 的思路一致——只重建需要改的两类元数据块，其余块（STREAMINFO、SEEKTABLE、
 * CUESHEET、APPLICATION…）逐字节原样搬过去。FLAC 的元数据块自带长度字段，所以
 * 重建时必须重算每块的长度前缀，并把最后一块的「last」标志位重新打对（否则解码器
 * 会把音频帧当成元数据块接着读）。
 *
 * 两个刻意的取舍：
 * 1. **封面只保留一张**。替换或清除时，所有 PICTURE 块都会被去掉（多数文件里就是
 *    一张正面封面）。保留"艺术家照片"之类的次要图需要按 picture type 分类，而
 *    "清除封面"在用户心里就是"这张歌没封面了"，留一张隐藏的图反而是 bug。
 * 2. **不改 STREAMINFO**。它记录整段的 MD5 与总采样数，改标签不影响音频数据，
 *    所以 MD5 依然有效，不必重算（重算意味着解码整个文件）。
 *
 * 文件开头的 ID3v2 前缀（有些打标工具会给 FLAC 套一层）在重写时会被丢掉：
 * FLAC 规范里没有 ID3，留着只会让部分解码器多跳一段。
 */
internal object FlacTag {

    private const val BLOCK_STREAMINFO = 0
    private const val BLOCK_VORBIS_COMMENT = 4
    private const val BLOCK_PICTURE = 6

    /** 单块长度上限：16MB。超过这个数的元数据块不是我们能安全处理的，宁可拒绝 */
    private const val MAX_BLOCK = 16 * 1024 * 1024

    private const val KEY_TITLE = "TITLE"
    private const val KEY_ARTIST = "ARTIST"
    private const val KEY_ALBUM = "ALBUM"
    private const val KEY_GENRE = "GENRE"
    private const val KEY_DATE = "DATE"

    private class Block(val type: Int, val data: ByteArray)

    private class Parsed(val blocks: List<Block>) {
        /** 音频帧在文件中的偏移 = 4（fLaC）+ 所有块头与块体之和；由 [write] 现算 */
        var audioStart: Long = 0
    }

    fun write(file: File, values: TagValues) {
        val parsed = parse(file)
        if (parsed.blocks.isEmpty() || parsed.blocks.first().type != BLOCK_STREAMINFO) {
            throw TagWriteException("missing STREAMINFO")
        }

        val cover = values.cover
        val rebuilt = mutableListOf<Block>()
        for (block in parsed.blocks) {
            when (block.type) {
                // 用户没碰封面时必须逐字节保留原 PICTURE 块。
                // 这里曾经无条件丢弃，效果是"只改流派、封面却没了"——文件小了 375KB，
                // 列表里的封面也跟着消失，属于静默的数据损失，比写失败严重得多。
                BLOCK_PICTURE -> if (cover == CoverUpdate.Keep) rebuilt += block
                BLOCK_VORBIS_COMMENT -> rebuilt += Block(BLOCK_VORBIS_COMMENT, rebuildComment(block.data, values))
                else -> rebuilt += block
            }
        }
        // 原文件没有 VORBIS_COMMENT 时也要补上，否则标题/艺术家根本无处可写
        if (rebuilt.none { it.type == BLOCK_VORBIS_COMMENT }) {
            rebuilt += Block(BLOCK_VORBIS_COMMENT, rebuildComment(null, values))
        }
        if (cover is CoverUpdate.Replace) rebuilt += Block(BLOCK_PICTURE, buildPicture(cover))

        splice(file, rebuilt, parsed.audioStart)
    }

    // ---------------------------------------------------------------- 读

    private fun parse(file: File): Parsed = RandomAccessFile(file, "r").use { raf ->
        var pos = 0L
        // 跳过可能存在的 ID3v2 前缀（"ID3" + 4 字节版本/标志 + 4 字节 syncsafe 长度）
        val head = ByteArray(10)
        raf.seek(0)
        if (raf.read(head) == 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() &&
            head[2] == '3'.code.toByte()
        ) {
            val size = ((head[6].toInt() and 0x7f) shl 21) or
                ((head[7].toInt() and 0x7f) shl 14) or
                ((head[8].toInt() and 0x7f) shl 7) or
                (head[9].toInt() and 0x7f)
            pos = 10L + size
        }

        val magic = ByteArray(4)
        raf.seek(pos)
        if (raf.read(magic) < 4 || magic[0] != 'f'.code.toByte() || magic[1] != 'L'.code.toByte() ||
            magic[2] != 'a'.code.toByte() || magic[3] != 'C'.code.toByte()
        ) {
            throw TagWriteException("not flac")
        }
        pos += 4

        val blocks = mutableListOf<Block>()
        while (true) {
            val header = ByteArray(4)
            raf.seek(pos)
            if (raf.read(header) < 4) throw TagWriteException("truncated block header")
            val isLast = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7f
            val length = ((header[1].toInt() and 0xff) shl 16) or
                ((header[2].toInt() and 0xff) shl 8) or
                (header[3].toInt() and 0xff)
            if (length > MAX_BLOCK) throw TagWriteException("block too large")
            if (type == 127) throw TagWriteException("invalid block type")
            pos += 4
            val data = ByteArray(length)
            raf.seek(pos)
            raf.readFully(data)
            blocks += Block(type, data)
            pos += length
            if (isLast) break
        }

        Parsed(blocks).also { it.audioStart = pos }
    }

    // ---------------------------------------------------------------- Vorbis Comment

    private fun rebuildComment(raw: ByteArray?, values: TagValues): ByteArray {
        val kept = mutableListOf<String>()
        var vendor = "RainMusic"

        if (raw != null) {
            val cursor = Cursor(raw)
            runCatching {
                vendor = cursor.string()
                val count = cursor.uint32()
                repeat(count) { kept += cursor.string() }
            }.onFailure {
                // 解析失败当作"没有旧注释"：宁可少保留几条自定义字段，也不能把坏字节写回去
                kept.clear()
            }
        }

        val managed = mapOf(
            KEY_TITLE to values.title,
            KEY_ARTIST to values.artist,
            KEY_ALBUM to values.album,
            KEY_GENRE to values.genre,
            KEY_DATE to values.year.filter { it.isDigit() }.take(4)
        )

        val result = mutableListOf<String>()
        for (entry in kept) {
            val key = entry.substringBefore('=', "").uppercase()
            if (key in managed.keys) continue          // 受管字段统一在下面按新值重写
            if (entry.isNotBlank()) result += entry
        }
        managed.forEach { (key, value) ->
            if (value.isNotBlank()) result += "$key=$value"
        }

        val out = ByteArrayOutputStream()
        val vendorBytes = vendor.toByteArray(StandardCharsets.UTF_8)
        out.writeUInt32LE(vendorBytes.size)
        out.write(vendorBytes)
        out.writeUInt32LE(result.size)
        result.forEach { entry ->
            val bytes = entry.toByteArray(StandardCharsets.UTF_8)
            out.writeUInt32LE(bytes.size)
            out.write(bytes)
        }
        return out.toByteArray()
    }

    // ---------------------------------------------------------------- PICTURE

    private fun buildPicture(cover: CoverUpdate.Replace): ByteArray {
        val out = ByteArrayOutputStream()
        out.writeUInt32BE(3)                                        // 3 = 正面封面
        val mime = cover.mime.toByteArray(StandardCharsets.US_ASCII)
        out.writeUInt32BE(mime.size)
        out.write(mime)
        out.writeUInt32BE(0)                                        // 空描述
        out.writeUInt32BE(cover.width.coerceAtLeast(0))
        out.writeUInt32BE(cover.height.coerceAtLeast(0))
        out.writeUInt32BE(24)                                       // 颜色深度：JPEG 无意义，填 24
        out.writeUInt32BE(0)                                        // 调色板色数：非索引图填 0
        out.writeUInt32BE(cover.jpeg.size)
        out.write(cover.jpeg)
        return out.toByteArray()
    }

    // ---------------------------------------------------------------- 落盘

    private fun splice(file: File, blocks: List<Block>, audioStart: Long) {
        val length = file.length()
        if (audioStart >= length) throw TagWriteException("no audio frames")

        val temp = File(file.parentFile, file.name + ".tagtmp")
        try {
            RandomAccessFile(file, "r").use { src ->
                temp.outputStream().buffered(1 shl 16).use { dst ->
                    dst.write("fLaC".toByteArray(StandardCharsets.US_ASCII))
                    blocks.forEachIndexed { index, block ->
                        val isLast = index == blocks.lastIndex
                        val header = ByteArray(4)
                        header[0] = ((if (isLast) 0x80 else 0) or (block.type and 0x7f)).toByte()
                        header[1] = ((block.data.size shr 16) and 0xff).toByte()
                        header[2] = ((block.data.size shr 8) and 0xff).toByte()
                        header[3] = (block.data.size and 0xff).toByte()
                        dst.write(header)
                        dst.write(block.data)
                    }
                    src.seek(audioStart)
                    val buffer = ByteArray(1 shl 16)
                    var remaining = length - audioStart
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

    // ---------------------------------------------------------------- 工具

    /** 注释区的游标：全是小端 uint32 + UTF-8 字符串 */
    private class Cursor(private val data: ByteArray) {
        private var pos = 0

        fun uint32(): Int {
            if (pos + 4 > data.size) throw TagWriteException("truncated comment")
            val value = (data[pos].toInt() and 0xff) or
                ((data[pos + 1].toInt() and 0xff) shl 8) or
                ((data[pos + 2].toInt() and 0xff) shl 16) or
                ((data[pos + 3].toInt() and 0xff) shl 24)
            pos += 4
            return value
        }

        fun string(): String {
            val length = uint32()
            if (length < 0 || pos + length > data.size) throw TagWriteException("truncated string")
            val text = String(data, pos, length, StandardCharsets.UTF_8)
            pos += length
            return text
        }
    }

    private fun ByteArrayOutputStream.writeUInt32LE(value: Int) {
        write(value and 0xff)
        write((value shr 8) and 0xff)
        write((value shr 16) and 0xff)
        write((value shr 24) and 0xff)
    }

    private fun ByteArrayOutputStream.writeUInt32BE(value: Int) {
        write((value shr 24) and 0xff)
        write((value shr 16) and 0xff)
        write((value shr 8) and 0xff)
        write(value and 0xff)
    }
}
