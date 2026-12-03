package com.xingsen.rainmusic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SortKeyUtilTest {

    @Test
    fun englishTitleGeneratesSortKeyAndInitial() {
        val key = SortKeyUtil.sortKey("Back in Black")
        assertEquals("BACKINBLACK", key)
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
        assertEquals("123NIHAO", key)
        assertEquals("#", SortKeyUtil.initial(key))
    }

    @Test
    fun emptyAndSymbolTitlesGoToHashGroup() {
        assertEquals("#", SortKeyUtil.initial(SortKeyUtil.sortKey("")))
        assertEquals("#", SortKeyUtil.initial(SortKeyUtil.sortKey("（）")))
    }

    @Test
    fun hashGroupIsOrderedFirst() {
        val list = SortKeyUtil.orderedInitials()
        assertEquals("#", list.first())
        assertEquals(27, list.size)
        assertEquals("Z", list.last())
    }
}
