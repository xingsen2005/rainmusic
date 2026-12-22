package com.xingsen.rainmusic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `SortKeyUtil` 的排序口径测试。
 *
 * ## 为什么这份测试被整体重写过（2026-12-09）
 *
 * 它停留在 2026-12-06 之前的口径，三条断言与实现相反：
 *
 * | 断言 | 旧期望 | 现实现 | 谁对 |
 * |---|---|---|---|
 * | 排序键里空格怎么处理 | 丢掉 → `BACKINBLACK` | 用 `#` 占位 → `BACK#IN#BLACK` | **实现对**：丢掉会让 "Back in Black" 与 "Backinblack" 撞成同一个键 |
 * | 数字开头标题的键 | `123NIHAO` | `123#NIHAO` | 同上 |
 * | 索引条 `#` 的位置 | 排**最前** | 排**最后** | **实现对**：2026-12-06 用户改成两段制（A-Z 段 + `#` 段），`#` 段就是列表最末那段 |
 *
 * 所以这是**测试过期**，不是实现退化。修法是把断言对齐实现，
 * 并把"两段制 + `#` 恒在最后"这条新口径显式钉住（原来完全没有覆盖）。
 */
class SortKeyUtilTest {

    // ── sortKey / initial ──────────────────────────────────────────────

    @Test
    fun englishTitleGeneratesSortKeyAndInitial() {
        // 空格是 `#` 占位而不是被丢掉：否则 "Back in Black" 与 "Backinblack" 键相同，
        // 排序结果依赖输入顺序（不稳定）
        val key = SortKeyUtil.sortKey("Back in Black")
        assertEquals("BACK#IN#BLACK", key)
        assertEquals("B", SortKeyUtil.initial(key))
    }

    @Test
    fun chineseTitleConvertsToPinyinInitial() {
        val key = SortKeyUtil.sortKey("晴天")
        assertEquals("QINGTIAN", key)
        assertEquals("Q", SortKeyUtil.initial(key))
    }

    @Test
    fun mixedChineseEnglishTitleKeepsFirstLetter() {
        val key = SortKeyUtil.sortKey("夜曲 Op.9 No.2")
        assertEquals("Y", SortKeyUtil.initial(key))
        assertTrue(key.contains("YEQU"))
        assertTrue(key.contains("OP"))
        assertTrue(key.contains("NO"))
    }

    @Test
    fun digitLeadingTitleGoesToHashGroup() {
        val key = SortKeyUtil.sortKey("123 你好")
        assertEquals("123#NIHAO", key)
        // 首字符是数字 → 索引条落在 `#`
        assertEquals("#", SortKeyUtil.initial(key))
    }

    @Test
    fun emptyAndSymbolTitlesGoToHashGroup() {
        assertEquals("#", SortKeyUtil.initial(SortKeyUtil.sortKey("")))
        assertEquals("#", SortKeyUtil.initial(SortKeyUtil.sortKey("（）")))
    }

    // ── 索引条顺序（两段制：`#` 恒在最后）────────────────────────────

    @Test
    fun hashGroupIsOrderedLast() {
        val asc = SortKeyUtil.orderedInitials()
        assertEquals(27, asc.size)
        assertEquals("A", asc.first())
        assertEquals("#", asc.last())

        // 降序时只有段内反向，`#` 仍在最后 —— 否则索引条会变成"# 在第一个"
        val desc = SortKeyUtil.orderedInitials(descending = true)
        assertEquals(27, desc.size)
        assertEquals("Z", desc.first())
        assertEquals("#", desc.last())
    }

    // ── 分段判定 ──────────────────────────────────────────────────────

    @Test
    fun tierOfSplitsAlphabeticAndOther() {
        // 中文与拉丁字母混在同一段
        assertEquals(SortKeyUtil.Tier.ALPHABETIC, SortKeyUtil.tierOf("晴天"))
        assertEquals(SortKeyUtil.Tier.ALPHABETIC, SortKeyUtil.tierOf("Adele"))
        // 其它语言 / 数字 / 符号 / 空标题归 `#`
        assertEquals(SortKeyUtil.Tier.OTHER, SortKeyUtil.tierOf("ひまわり"))
        assertEquals(SortKeyUtil.Tier.OTHER, SortKeyUtil.tierOf("123 你好"))
        assertEquals(SortKeyUtil.Tier.OTHER, SortKeyUtil.tierOf("（）"))
        assertEquals(SortKeyUtil.Tier.OTHER, SortKeyUtil.tierOf(""))
    }

    @Test
    fun byNameKeepsHashGroupLastInBothDirections() {
        val items = listOf("ひまわり", "Adele", "晴天", "123")

        val asc = items.sortedWith(SortKeyUtil.byName { it })
        val desc = items.sortedWith(SortKeyUtil.byName(descending = true) { it })

        // `#` 段恒在最后，升序降序都一样
        assertTrue(asc.take(2).all { SortKeyUtil.tierOf(it) == SortKeyUtil.Tier.ALPHABETIC })
        assertTrue(asc.takeLast(2).all { SortKeyUtil.tierOf(it) == SortKeyUtil.Tier.OTHER })
        assertTrue(desc.take(2).all { SortKeyUtil.tierOf(it) == SortKeyUtil.Tier.ALPHABETIC })
        assertTrue(desc.takeLast(2).all { SortKeyUtil.tierOf(it) == SortKeyUtil.Tier.OTHER })

        // 段内名称反向（Adele 的 adele < 晴天的 qingtian）
        assertEquals(listOf("Adele", "晴天"), asc.take(2))
        assertEquals(listOf("晴天", "Adele"), desc.take(2))
    }

    @Test
    fun targetIndexFindsFirstMatch() {
        val items = listOf("Adele", "Back in Black", "晴天")
        val initialOf: (String) -> String = { SortKeyUtil.initial(SortKeyUtil.sortKey(it)) }
        assertEquals(0, SortKeyUtil.targetIndex(items, "A", initialOf))
        assertEquals(2, SortKeyUtil.targetIndex(items, "Q", initialOf))
        // 找不到给 -1，调用方据此不滚动
        assertEquals(-1, SortKeyUtil.targetIndex(items, "Z", initialOf))
    }

    @Test
    fun firstIndexByInitialMatchesTargetIndexForEveryLetter() {
        val items = listOf(
            "Adele", "Back in Black", "晴天", "Adele 2", "비", "ひまわり", "123", "Zack"
        )
        val initialOf: (String) -> String = { SortKeyUtil.initial(SortKeyUtil.sortKey(it)) }
        val map = SortKeyUtil.firstIndexByInitial(items, initialOf)
        for (letter in SortKeyUtil.orderedInitials()) {
            val expected = SortKeyUtil.targetIndex(items, letter, initialOf)
            assertEquals("letter=$letter", expected, map[letter] ?: -1)
        }
    }
}
