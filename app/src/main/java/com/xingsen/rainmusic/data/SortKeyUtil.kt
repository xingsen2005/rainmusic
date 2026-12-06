package com.xingsen.rainmusic.data

import com.github.promeg.pinyinhelper.Pinyin

/**
 * 排序键与字母索引（用户确认：标题升序 + 中文拼音 A-Z 索引）。
 *
 * - 中文逐字转拼音，多音字取 TinyPinyin 默认首个读音；
 * - 英文/数字按原字符处理；
 * - 非 A-Z 开头（含空标题、符号、纯中文无法转写）统一归入 "#" 组；
 * - sortKey 与 initial 同时用于列表排序和右侧字母索引跳转。
 *
 * 2026-12-06 起列表改成**三段**：中文 → 其它语言 → `#`（见 [tierOf]）。
 */
object SortKeyUtil {

    /**
     * 名称的「文字段」——决定它在列表里的先后。
     *
     * 只看**首字符**：整串逐字判断会让"「3」的钢琴曲"这种先出现符号的标题
     * 掉进 `#`，而它实际是中文名。首字符判定与用户"中文在最前"的直觉一致。
     */
    enum class Tier {
        /** 中文（含汉字）：按拼音排 */
        CHINESE,

        /** 拉丁字母：按原字母排 */
        LATIN,

        /** 日韩文字、数字、符号、空标题：全部归 `#`，排在最后 */
        OTHER
    }

    /**
     * 判断一个名称属于哪一段。
     *
     * [Pinyin.isChinese] 是码点区间判断、不触发转写，所以可以在比较器里逐次调用——
     * 600 首的列表排序也就几千次比较。
     */
    fun tierOf(name: String): Tier {
        val first = name.trim().firstOrNull() ?: return Tier.OTHER
        return when {
            Pinyin.isChinese(first) -> Tier.CHINESE
            first.isAsciiLetter() -> Tier.LATIN
            else -> Tier.OTHER
        }
    }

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

    /** 字母索引：A-Z 或 "#" */
    fun initial(sortKey: String): String {
        val first = sortKey.firstOrNull() ?: return "#"
        return if (first in 'A'..'Z') first.toString() else "#"
    }

    /**
     * 三段排序的第二个比较键。
     *
     * 中文块用拼音键、英文块用原字母键，都能得到正确的字典序；
     * 但 `#` 段的 sortKey 是一串占位符 `#`——"ヒル"是 `##`、"はるめく"是 `####`，
     * 直接比就变成"先按标题字数排"，看着像没排。这一段改用原名小写比较。
     */
    fun secondaryKey(name: String): String =
        if (tierOf(name) == Tier.OTHER) name.trim().lowercase() else sortKey(name).lowercase()

    /**
     * 初始索引顺序：A-Z 在前，`#` 在最后。
     *
     * 原来是 `#` 置顶，与三段排序（中文 → 其它语言 → `#`）的列表顺序相反：
     * 索引条第一格按下去却落在整页最末，方向是反的。两处必须同序。
     */
    fun orderedInitials(): List<String> = ('A'..'Z').map { it.toString() } + "#"

    /**
     * 三段列表里，"点字母 [letter] 应该滚到第几行"。
     *
     * 同一个字母会出现两次（中文块的 A、英文块的 A），所以不能简单地取首个匹配：
     * 还没越过英文块起点就跳中文块，已经越过了就跳英文块；
     * 两段都没有这个字母时退到 `#` 段（日韩/数字/符号的 initial 恒为 `#`，
     * 只看前两段的话点 `#` 会一个候选都找不到、高亮了却原地不动）。
     *
     * @param current 当前首行下标，用来判断"现在在哪一段"
     * @return 目标行下标，找不到返回 -1
     */
    fun <T> tieredTargetIndex(
        items: List<T>,
        letter: String,
        current: Int,
        initialOf: (T) -> String,
        nameOf: (T) -> String
    ): Int {
        var chinese = -1
        var latin = -1
        var other = -1
        for (i in items.indices) {
            val item = items[i]
            if (initialOf(item) != letter) continue
            when (tierOf(nameOf(item))) {
                Tier.CHINESE -> if (chinese < 0) chinese = i
                Tier.LATIN -> if (latin < 0) latin = i
                Tier.OTHER -> if (other < 0) other = i
            }
            // 三段各自的首项都找到了就没必要继续扫
            if (letter != "#" && chinese >= 0 && latin >= 0) break
        }
        return when {
            chinese >= 0 && (latin < 0 || current < latin) -> chinese
            latin >= 0 -> latin
            else -> other
        }
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'A'..'Z' || this in 'a'..'z'
    private fun Char.isAsciiLetterOrDigit(): Boolean = isAsciiLetter() || this in '0'..'9'
}
