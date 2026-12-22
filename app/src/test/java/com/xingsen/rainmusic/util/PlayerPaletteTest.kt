package com.xingsen.rainmusic.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 播放页配色（§23.19 B11）单元测试。
 *
 * 播放页的配色从"按封面色相算出来的底色 + 浓版字色"改成了
 * "**模糊封面 + 压暗遮罩**"与"**固定白色**"两档，所以钉的不再是色相，
 * 而是三件更要紧的事：
 *
 * 1. **白色就是白色**：两档白都不带色相，且次白确实比主白低一档；
 * 2. **压暗后的底色压得住白字**：主白与次白对底色的对比度都要 ≥ 4.5（WCAG AA）；
 * 3. **遮罩浓度跟封面亮度走**：纯白封面必须压得比纯黑封面狠得多，
 *    而且算出来的浓度始终落在 [PlayerPalette.MinScrim] ~ [PlayerPalette.MaxScrim] 之间。
 *
 * 全部走 ARGB Int，不碰 Compose 的 `Color`——后者在纯 JVM 单测里需要 Compose 运行时。
 */
class PlayerPaletteTest {

    private fun gray(v: Int): Int = CoverTint.pack(v, v, v)

    // ── ① 固定白色 ───────────────────────────────────────────────────────────

    @Test
    fun `两档白都是纯白不带色相`() {
        val c = PlayerPalette.fixed()
        assertEquals(0xFFFFFFFF.toInt(), c.lyric)
        assertEquals(0xB8FFFFFF.toInt(), c.secondary)
        // 次白 = 白 72%：三个通道一样，且都低于 255
        for (shift in intArrayOf(16, 8, 0)) {
            val channel = (c.secondary shr shift) and 0xFF
            assertEquals("次白的通道不相等", channel, (c.secondary shr 16) and 0xFF)
            assertTrue("次白不是白", channel in 0x80..0xFF)
        }
    }

    @Test
    fun `墨色是深色，白底上的镂空靠它`() {
        val ink = PlayerPalette.fixed().ink
        val lum = CoverTint.relativeLuminance(ink)
        assertTrue("墨色不够深：$lum", lum < 0.02f)
    }

    // ── ② 可读性护栏 ─────────────────────────────────────────────────────────

    @Test
    fun `主白与底色基准的对比度不低于四点五`() {
        val c = PlayerPalette.fixed()
        val ratio = CoverTint.contrast(c.lyric, c.background)
        assertTrue("主白与底色的对比度只有 $ratio", ratio >= PlayerPalette.MinContrast)
    }

    @Test
    fun `次白压在底色上的对比度不低于四点五`() {
        val c = PlayerPalette.fixed()
        // 次白是 72% 的白：真正压在底色上之后是 0.72×白 + 0.28×底色
        val bg = c.background
        val mixed = gray(((0.72f * 255f + 0.28f * ((bg shr 16) and 0xFF)).toInt()))
        val ratio = CoverTint.contrast(mixed, bg)
        assertTrue("次白与底色的对比度只有 $ratio", ratio >= PlayerPalette.MinContrast)
    }

    // ── ③ 遮罩浓度跟封面亮度走 ───────────────────────────────────────────────

    @Test
    fun `纯白封面需要很厚的遮罩，纯黑封面几乎不用`() {
        val white = PlayerPalette.scrimForPixel(255, 255, 255)
        val black = PlayerPalette.scrimForPixel(0, 0, 0)
        assertTrue("纯白封面的遮罩只有 $white", white >= 0.6f)
        assertTrue("纯黑封面也要压 $black", black <= 0.05f)
        assertTrue("亮封面压得不够狠", white > black + 0.5f)
    }

    @Test
    fun `最终遮罩浓度落在预设区间内`() {
        // 单像素算出来的"最小所需浓度"可以低于下限（暗封面本来就不必压），
        // 真正落到页面上的是 [PlayerPalette.fromPixels] 汇总后的那个值——
        // 区间约束落在它身上。
        for (v in listOf(0, 16, 64, 128, 200, 255)) {
            val c = PlayerPalette.fromPixels(IntArray(64) { gray(v) })
            assertTrue(
                "灰阶 $v 的遮罩 ${c.scrim} 越界",
                c.scrim >= PlayerPalette.MinScrim - 0.001f &&
                    c.scrim <= PlayerPalette.MaxScrim + 0.001f
            )
        }
    }

    @Test
    fun `压暗之后次白确实压得住`() {
        // 判据就是遮罩本身的定义：算出来的浓度必须让次白与背景达到 4.5:1
        for (v in listOf(32, 96, 160, 224, 255)) {
            val a = PlayerPalette.scrimForPixel(v, v, v)
            val bg = gray((v * (1f - a)).toInt())
            val mixed = gray((0.72f * 255f + 0.28f * ((bg shr 16) and 0xFF)).toInt())
            val ratio = CoverTint.contrast(mixed, bg)
            assertTrue("灰阶 $v（遮罩 $a）的对比度只有 $ratio", ratio >= PlayerPalette.MinContrast)
        }
    }

    @Test
    fun `整张纯白封面产出厚遮罩与深底色`() {
        val white = IntArray(64) { 0xFFFFFFFF.toInt() }
        val c = PlayerPalette.fromPixels(white)
        assertTrue("遮罩只有 ${c.scrim}", c.scrim >= 0.6f)
        // 压暗后的平均底色必须真的暗下来
        val lum = CoverTint.relativeLuminance(c.background)
        assertTrue("压暗后的底色亮度还有 $lum", lum < 0.12f)
    }

    @Test
    fun `整张纯黑封面产出薄遮罩与更暗的底色`() {
        val black = IntArray(64) { 0xFF101010.toInt() }
        val c = PlayerPalette.fromPixels(black)
        assertTrue("遮罩有 ${c.scrim}", c.scrim <= PlayerPalette.MinScrim + 0.001f)
        val lum = CoverTint.relativeLuminance(c.background)
        assertTrue("底色亮度 $lum 比原封面还亮", lum < 0.01f)
    }

    @Test
    fun `空采样走兜底配色`() {
        val c = PlayerPalette.fromPixels(IntArray(0))
        assertEquals(PlayerPalette.fixed().lyric, c.lyric)
        assertEquals(PlayerPalette.fixed().secondary, c.secondary)
        assertEquals(PlayerPalette.fixed().ink, c.ink)
    }

    @Test
    fun `遮罩浓度随封面亮度单调下降`() {
        var previous = Float.MAX_VALUE
        for (v in listOf(255, 224, 192, 160, 128)) {
            val a = PlayerPalette.scrimForPixel(v, v, v)
            assertTrue("灰阶 $v 的遮罩 $a 没有比上一个更小", a <= previous + 0.001f)
            previous = a
        }
    }

    @Test
    fun `亮度的量化误差不影响遮罩档位`() {
        // 同一个亮度附近（±1）算出来的遮罩必须落在同一档：
        // 否则换一张封面时遮罩会在两档之间跳，背景亮度会跟着抖
        val base = PlayerPalette.scrimForPixel(200, 200, 200)
        for (delta in listOf(-1, 0, 1)) {
            val a = PlayerPalette.scrimForPixel(200 + delta, 200 + delta, 200 + delta)
            assertTrue("±1 的差异让遮罩跳了 ${abs(a - base)}", abs(a - base) < 0.05f)
        }
    }
}
