package com.xingsen.rainmusic.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 字母索引条的几何：手指纵坐标 ↔ 字母下标。
 *
 * 字母是紧凑堆叠的（上下各 4dp 留白），所以下标必须按"实际行高"折算——
 * 手指落在第 i 个字母的中心时，选中的必须正好是 i。
 */
class AlphabetIndexGeometryTest {

    /** 27 个字母（# + A-Z），高 386px、上下各 4px 留白 */
    private val height = 386f
    private val padding = 4f
    private val count = 27

    @Test
    fun letterCenterSelectsItself() {
        for (i in 0 until count) {
            val center = AlphabetIndexGeometry.centerOf(i, height, padding, count)
            assertEquals(
                "第 $i 个字母中心应选第 $i 个",
                i,
                AlphabetIndexGeometry.indexAt(center, height, padding, count)
            )
        }
    }

    @Test
    fun outOfRangeIsClamped() {
        assertEquals(0, AlphabetIndexGeometry.indexAt(-50f, height, padding, count))
        assertEquals(0, AlphabetIndexGeometry.indexAt(0f, height, padding, count))
        assertEquals(count - 1, AlphabetIndexGeometry.indexAt(height - 1f, height, padding, count))
        assertEquals(count - 1, AlphabetIndexGeometry.indexAt(9999f, height, padding, count))
    }

    @Test
    fun emptyOrUnmeasuredIsSafe() {
        assertEquals(0, AlphabetIndexGeometry.indexAt(10f, 0f, padding, count))
        assertEquals(0, AlphabetIndexGeometry.indexAt(10f, height, padding, 0))
        assertEquals(0f, AlphabetIndexGeometry.centerOf(0, height, padding, 0), 0.0001f)
    }

    @Test
    fun centersAreEvenlySpread() {
        val first = AlphabetIndexGeometry.centerOf(0, height, padding, count)
        val second = AlphabetIndexGeometry.centerOf(1, height, padding, count)
        val last = AlphabetIndexGeometry.centerOf(count - 1, height, padding, count)
        val step = second - first
        for (i in 1 until count) {
            val delta = AlphabetIndexGeometry.centerOf(i, height, padding, count) -
                AlphabetIndexGeometry.centerOf(i - 1, height, padding, count)
            assertEquals("第 $i 个字母应与上一个等距", step, delta, 0.0001f)
        }
        // 第一个字母中心在留白之后，最后一个在末尾留白之前
        assertEquals(padding + step / 2f, first, 0.0001f)
        assertEquals(height - padding - step / 2f, last, 0.0001f)
    }
}
