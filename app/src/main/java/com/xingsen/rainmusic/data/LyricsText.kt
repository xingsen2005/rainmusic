package com.xingsen.rainmusic.data

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * 歌词原文的解码：只做一件事——把磁盘/SAF/ID3 里读出来的字节变成字符串。
 *
 * 解析格式是 `LyricsParser` 的事，读取来源是 `LyricsRepository` 的事，
 * 这里不掺和任何"这是哪种歌词格式"的判断。
 *
 * 为什么不能一律 `String(bytes, UTF_8)`：中文音乐库里大量 `.lrc` 是 GBK/GB18030，
 * UTF-8 解码会把整首歌词变成替换符 `U+FFFD`，交给解析器就是"解析失败"。
 * 先认 BOM，再严格试 UTF-8，失败才退回 GB18030——不猜、不按文件扩展名猜。
 */
internal object LyricsText {

    private val GB18030: Charset = Charset.forName("GB18030")

    fun decode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }

        strictDecode(bytes, StandardCharsets.UTF_8)?.let { return it }
        return strictDecode(bytes, GB18030) ?: String(bytes, StandardCharsets.UTF_8)
    }

    /** 严格解码：遇到非法序列直接判失败，避免"半 UTF-8 半 GBK"的乱码进入解析器 */
    private fun strictDecode(bytes: ByteArray, charset: Charset): String? = runCatching {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val buffer: CharBuffer = decoder.decode(ByteBuffer.wrap(bytes))
        buffer.toString()
    }.getOrNull()
}
