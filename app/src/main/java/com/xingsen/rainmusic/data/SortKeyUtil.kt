package com.xingsen.rainmusic.data

import com.github.promeg.pinyinhelper.Pinyin

/**
 * 排序键与字母索引（用户确认：标题升序 + 中文拼音 A-Z 索引）。
 *
 * - 中文逐字转拼音，多音字取 TinyPinyin 默认首个读音；
 * - 英文/数字按原字符处理；
 * - 非 A-Z 开头（含空标题、符号、纯中文无法转写）统一归入 "#" 组并置顶；
 * - sortKey 与 initial 同时用于列表排序和右侧字母索引跳转。
 */
object SortKeyUtil {

    /** 生成用于排序的大写键（不含分隔符） */
    fun sortKey(title: String): String {
        val normalized = title.trim()
        if (normalized.isEmpty()) return ""

        val sb = StringBuilder(normalized.length * 4)
        for (ch in normalized) {
            when {
                ch.isAsciiLetterOrDigit() -> sb.append(ch.uppercaseChar())
                Pinyin.isChinese(ch) -> {
                    val py = Pinyin.toPinyin(ch)
                    if (py.isNullOrBlank()) {
                        sb.append('#')
                    } else {
                        sb.append(py.filter { it.isAsciiLetter() }.uppercase())
                    }
                }
                else -> sb.append('#') // 空格/符号统一占位，排序稳定
            }
        }
        return sb.toString()
    }

    /** 字母索引：A-Z 或 "#"（# 组置顶） */
    fun initial(sortKey: String): String {
        val first = sortKey.firstOrNull() ?: return "#"
        return if (first in 'A'..'Z') first.toString() else "#"
    }

    /** 初始索引顺序：# 置顶，其次 A-Z */
    fun orderedInitials(): List<String> = listOf("#") + ('A'..'Z').map { it.toString() }

    private fun Char.isAsciiLetter(): Boolean = this in 'A'..'Z' || this in 'a'..'z'
    private fun Char.isAsciiLetterOrDigit(): Boolean = isAsciiLetter() || this in '0'..'9'
}
