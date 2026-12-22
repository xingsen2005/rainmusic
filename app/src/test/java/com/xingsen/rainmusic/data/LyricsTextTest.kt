package com.xingsen.rainmusic.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset

/** 歌词原文解码：BOM 优先级 + 中文编码兜底 */
class LyricsTextTest {

    @Test
    fun `UTF8 BOM 被识别且不带进正文`() {
        val text = "[00:01.00]你好\n"
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray(Charsets.UTF_8)
        assertEquals(text, LyricsText.decode(bytes))
    }

    @Test
    fun `UTF16LE BOM 被识别`() {
        val text = "[00:02.00]hello"
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        assertEquals(text, LyricsText.decode(bytes))
    }

    @Test
    fun `GB18030 文本在 UTF8 严格解码失败后兜底成功`() {
        val text = "[00:03.00]月亮代表我的心"
        val gbk = Charset.forName("GB18030")
        assertEquals(text, LyricsText.decode(text.toByteArray(gbk)))
    }

    @Test
    fun `空输入返回空串`() {
        assertEquals("", LyricsText.decode(ByteArray(0)))
    }
}
