package com.xingsen.rainmusic.data

import com.github.promeg.pinyinhelper.Pinyin

/**
 * 排序键与字母索引。
 *
 * 2026-12-06 起用户把列表分成**两段**（原来是中文 → 其它语言 → `#` 三段）：
 *
 * - 中文与拉丁字母**混在同一段 A-Z 里**：中文转拼音后与英文直接比较（"爱"→AI 落在
 *   Adele 附近），这才是"中文英文混合的 A-Z"；
 * - 其它所有语言（日文假名、韩文、西里尔文…）连同数字、符号、空标题一律归 `#`，排在最后。
 *
 * `#` 段内部按原名小写排（假名有自己的码点序），不能用 sortKey——那串是占位符 `#`，
 * 比出来就是"先按标题字数排"。
 *
 * 降序时只有**段内名称**反向，段顺序不动：`#` 段永远在最后。否则 `sortedWith(reversed())`
 * 会把日韩歌曲顶到最前面，索引条变成"# 在第一个"，与 Z→A 的直觉冲突。
 */
object SortKeyUtil {

    /** 名称的「文字段」——决定它在列表里的先后 */
    enum class Tier {
        /** 中文（按拼音）与拉丁字母（按原字母），混排成一段 A-Z */
        ALPHABETIC,

        /** 其它语言、数字、符号、空标题：全部归 `#`，排在最后 */
        OTHER
    }

    /**
     * 判断一个名称属于哪一段。
     *
     * 只看**首字符**：整串逐字判断会让"「3」的钢琴曲"这种先出现符号的标题掉进 `#`，
     * 而它实际是中文名。首字符判定与用户"中文在最前"的直觉一致。
     *
     * [Pinyin.isChinese] 是码点区间判断、不触发转写，所以可以在比较器里逐次调用。
     */
    fun tierOf(name: String): Tier {
        val first = name.trim().firstOrNull() ?: return Tier.OTHER
        return when {
            Pinyin.isChinese(first) -> Tier.ALPHABETIC
            first.isAsciiLetter() -> Tier.ALPHABETIC
            else -> Tier.OTHER
        }
    }

    /** 生成用于排序的大写键（不含分隔符）：中文转拼音、拉丁原样、其它占位 `#` */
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

    /** 段内比较键：A-Z 段用拼音/字母键，`#` 段用原名小写 */
    fun secondaryKey(name: String): String =
        if (tierOf(name) == Tier.OTHER) name.trim().lowercase() else sortKey(name).lowercase()

    /**
     * 按"已算好的 [sortKey]"求段内比较键，与 `secondaryKey(name)` 逐字符一致。
     *
     * 扫描期（`Song.sortKey` / `Album.sortKey` / `Artist.sortKey` / `Genre.sortKey`）已经把
     * 名称逐字转了一遍拼音；比较器再调 [secondaryKey] 等于每次比较都重算一遍。
     * 这里只做判定：`sortKey` 首字符落在 A-Z 就 `lowercase()`（`#` 段占位符不参与），
     * 否则 `#` 段——沿用原规则"按名称（trim 后小写）比较"。
     */
    fun secondaryKeyFrom(sortKey: String, name: String): String {
        val first = sortKey.firstOrNull()
        return if (first == '#' || first == null) name.trim().lowercase() else sortKey.lowercase()
    }

    /**
     * 索引条的字母序列：升序 A-Z + `#`，降序 Z-A + `#`。
     *
     * `#` 恒在最后——它对应列表最末的那一段，两处必须同序。
     */
    fun orderedInitials(descending: Boolean = false): List<String> {
        val letters = if (descending) ('Z' downTo 'A') else ('A'..'Z')
        return letters.map { it.toString() } + "#"
    }

    /**
     * 按名称排序的统一比较器：中文与英文混排 A-Z，其它语言收在末尾的 `#` 段。
     *
     * 段顺序**恒为升序**（ALPHABETIC 在前、OTHER 在后），`descending` 只让段内名称反向。
     * 各页面（歌单 / 专辑 / 艺术家 / 流派）共用它，保证同一套口径。
     */
    fun <T> byName(descending: Boolean = false, nameOf: (T) -> String): Comparator<T> {
        val tier = compareBy<T> { tierOf(nameOf(it)).ordinal }
        return if (descending) {
            tier.thenByDescending { secondaryKey(nameOf(it)) }
                .thenByDescending { nameOf(it).lowercase() }
        } else {
            tier.thenBy { secondaryKey(nameOf(it)) }
                .thenBy { nameOf(it).lowercase() }
        }
    }

    /**
     * 与 [byName] 完全等价，但段内比较键直接读扫描期已算好的 [sortKeyOf]。
     *
     * 排序结果与原实现逐项一致（`secondaryKeyFrom` 与 `secondaryKey` 同值），
     * 省掉的是每次比较时的逐字符 `Pinyin.toPinyin`。
     * 注意：调用方必须保证 [sortKeyOf] 的值就是 `sortKey(nameOf(item))`。
     */
    fun <T> byNameUsingSortKey(
        descending: Boolean = false,
        nameOf: (T) -> String,
        sortKeyOf: (T) -> String
    ): Comparator<T> {
        val tier = compareBy<T> { tierOf(nameOf(it)).ordinal }
        return if (descending) {
            tier.thenByDescending { secondaryKeyFrom(sortKeyOf(it), nameOf(it)) }
                .thenByDescending { nameOf(it).lowercase() }
        } else {
            tier.thenBy { secondaryKeyFrom(sortKeyOf(it), nameOf(it)) }
                .thenBy { nameOf(it).lowercase() }
        }
    }

    /**
     * 点字母 [letter] 应该滚到第几行；找不到返回 -1。
     *
     * 两段之后同一个字母最多出现一次（中文与英文已在同一段里混排），
     * 所以取首个匹配即可——降序也一样，列表本身已经是反序的。
     */
    fun <T> targetIndex(items: List<T>, letter: String, initialOf: (T) -> String): Int =
        items.indexOfFirst { initialOf(it) == letter }

    /**
     * 一次 O(n) 预计算「字母 → 首个下标」。
     *
     * 字母索引条每换一个字母都会要求跳转；[targetIndex] 的 `indexOfFirst` 在 ALBUM / ARTIST
     * 排序下还要逐首重算拼音，快速拖拽时这些扫描会全部落在主线程的同一批帧里。
     * 这里在列表顺序变化时算一次，拖拽热路径只剩一次 HashMap 查表。
     *
     * 同一个字母取**第一个**下标，与 [targetIndex] 的语义逐项一致。
     */
    fun <T> firstIndexByInitial(items: List<T>, initialOf: (T) -> String): Map<String, Int> {
        val result = HashMap<String, Int>(27)
        for (i in items.indices) {
            val initial = initialOf(items[i])
            // putIfAbsent：保留首个匹配，不因后面的同名首字母被覆盖
            result.putIfAbsent(initial, i)
        }
        return result
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'A'..'Z' || this in 'a'..'z'
    private fun Char.isAsciiLetterOrDigit(): Boolean = isAsciiLetter() || this in '0'..'9'
}
