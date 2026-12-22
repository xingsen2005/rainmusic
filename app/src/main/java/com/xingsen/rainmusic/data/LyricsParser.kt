package com.xingsen.rainmusic.data

import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import com.mocharealm.accompanist.lyrics.core.parser.AutoParser

/**
 * 歌词解析的唯一入口：原文进去，`lyrics-ui` 能直接渲染的模型出来。
 *
 * 格式识别完全交给 `lyrics-core` 的 [AutoParser]（LRC / 增强 LRC / TTML / Lyricify /
 * KRC / YRC 等）。本文件不再自己写正则解析、也不再产出第二份"纯文本行"表示——
 * 那正是旧方案两套渲染路径、两套点击判定、两套排版的源头。
 *
 * 解析器只负责过滤明显不可用的行（空文本、负时间），不做"猜格式"的事：
 * 猜不出来就返回 null，由调用方转成失败态。
 */
internal object LyricsParser {

    private val parser = AutoParser()

    fun parse(raw: String): SyncedLyrics? {
        if (raw.isBlank()) return null
        val parsed = runCatching { parser.parse(raw) }.getOrNull() ?: return null
        val usable = parsed.lines.filter(::isUsable)
        if (usable.isEmpty()) return null
        // 库内部会按时间重排；这里保持它给出的顺序，只是把无效行拿掉。
        return SyncedLyrics(usable)
    }

    private fun isUsable(line: ISyncedLine): Boolean {
        if (line.start < 0) return false
        return when (line) {
            is SyncedLine -> usableText(line.content)
            is KaraokeLine -> usableText(line.syllables.joinToString("") { it.content })
            else -> true
        }
    }

    /** 词曲/编曲等制作信息不是歌词，留在列表里会被当成一句来唱 */
    private val MetadataLine = Regex(
        """^\s*(词|曲|编曲|作词|作曲|演唱|原唱|lyrics?|music|composer|arranger)\s*[:：]""",
        RegexOption.IGNORE_CASE
    )

    private fun usableText(text: String): Boolean =
        text.isNotBlank() && !MetadataLine.containsMatchIn(text)
}
