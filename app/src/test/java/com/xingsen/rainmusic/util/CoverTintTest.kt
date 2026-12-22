package com.xingsen.rainmusic.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 专辑取色（§23.17）单元测试。
 *
 * 这里钉的是**四条硬约束**，都是"改参数就会回归"的那种：
 * 1. 输出色永远落在低饱和 / 高明度区间（不会把页面染艳）；
 * 2. 黑白 / 灰阶封面**不给色**（返回 null，页面保留默认底色）；
 * 3. 任何色相的输出与正文（#1A1A1A）的对比度都 ≥ 4.5（WCAG AA）；
 * 4. 输出与页面默认底色 `Bg`（#F1F3F5）的对比度 ≥ 1.05（否则"染了跟没染一样"）。
 *
 * 全部走 ARGB Int，不碰 Compose 的 `Color`——后者在纯 JVM 单测里需要 Compose 运行时
 * （`ColorKt`），而 `runUnitTests` 的类路径只保证 android.jar 桩件可用。
 */
class CoverTintTest {

    private val body = CoverTint.BodyTextArgb

    /** 浅色主题的页面底色 #F1F3F5，作为"染色必须能看出来"的参照 */
    private val pageBg = 0xFFF1F3F5.toInt()

    private fun hsvOf(argb: Int): FloatArray = CoverTint.rgbToHsv(argb, FloatArray(3))

    private fun rgb(r: Int, g: Int, b: Int): Int = CoverTint.pack(r, g, b)

    // ── ① 不艳 ──────────────────────────────────────────────────────────────

    @Test
    fun `高饱和封面的输出饱和度被压到上限以内`() {
        for (hue in listOf(0f, 60f, 120f, 240f, 300f)) {
            val tint = CoverTint.tintFromColor(hue, sourceSaturation = 1f)
            assertNotNull("hue=$hue 应当给出颜色", tint)
            val s = hsvOf(tint!!)[1]
            assertTrue("hue=$hue 饱和度 $s 超过上限", s <= CoverTint.TintSaturation + 0.01f)
        }
    }

    @Test
    fun `输出的明度不低于 TintLuminance`() {
        // 通道取整会让"最亮通道"顶到 255，所以只能断言下界
        val tint = CoverTint.tintFromColor(200f, sourceSaturation = 0.8f)!!
        assertTrue(hsvOf(tint)[2] >= CoverTint.TintLuminance - 0.02f)
    }

    @Test
    fun `源饱和度不影响输出的艳度`() {
        val low = CoverTint.tintFromColor(210f, sourceSaturation = 0.2f)!!
        val high = CoverTint.tintFromColor(210f, sourceSaturation = 1f)!!
        // 两个都该落在同一档；差异只来自取整，容许 ±2 级
        assertTrue(abs(((low shr 16) and 0xFF) - ((high shr 16) and 0xFF)) <= 2)
        assertTrue(abs(((low shr 8) and 0xFF) - ((high shr 8) and 0xFF)) <= 2)
        assertTrue(abs((low and 0xFF) - (high and 0xFF)) <= 2)
    }

    // ── ② 黑白 / 灰阶不给色 ─────────────────────────────────────────────────

    @Test
    fun `无彩色封面返回 null`() {
        assertNull(CoverTint.tintFromColor(0f, sourceSaturation = 0f))
        assertNull(CoverTint.tintFromColor(123f, sourceSaturation = 0.05f))
    }

    @Test
    fun `纯白与纯黑封面返回 null`() {
        assertNull(CoverTint.tintFromPixels(IntArray(24 * 24) { 0xFFFFFFFF.toInt() }))
        assertNull(CoverTint.tintFromPixels(IntArray(24 * 24) { 0xFF000000.toInt() }))
    }

    @Test
    fun `灰阶封面返回 null`() {
        // 从 #202020 到 #DFDFDF 的灰阶：明度在区间内，但饱和度全程为 0
        val pixels = IntArray(24 * 24) { i ->
            val v = 0x20 + (i * 0xBF / (24 * 24))
            rgb(v, v, v)
        }
        assertNull(CoverTint.tintFromPixels(pixels))
    }

    @Test
    fun `透明像素被跳过`() {
        assertNull(CoverTint.tintFromPixels(IntArray(24 * 24) { 0x00FF0000 }))
    }

    // ── ③ 可读性护栏 ───────────────────────────────────────────────────────

    @Test
    fun `任何色相的输出与正文对比度都不低于 4dot5`() {
        var worst = Float.MAX_VALUE
        var worstHue = 0f
        var hue = 0f
        while (hue < 360f) {
            val tint = CoverTint.tintFromColor(hue, sourceSaturation = 1f)!!
            val guarded = CoverTint.readableTint(tint, body)
            val c = CoverTint.contrast(guarded, body)
            if (c < worst) {
                worst = c
                worstHue = hue
            }
            hue += 5f
        }
        assertTrue("hue=$worstHue 对比度只有 $worst", worst >= 4.5f)
    }

    @Test
    fun `护栏不会把本来就没问题的颜色改掉`() {
        val light = 0xFFF7F8FA.toInt()
        assertEquals(light, CoverTint.readableTint(light, body))
    }

    // ── ④ 与默认底色要能分辨 ────────────────────────────────────────────────

    @Test
    fun `输出与默认底色的对比度不低于 1dot05`() {
        var worst = Float.MAX_VALUE
        var worstHue = 0f
        var hue = 0f
        while (hue < 360f) {
            val tint = CoverTint.tintFromColor(hue, sourceSaturation = 1f)!!
            val c = CoverTint.contrast(tint, pageBg)
            if (c < worst) {
                worst = c
                worstHue = hue
            }
            hue += 5f
        }
        assertTrue("hue=$worstHue 与页面底几乎同色（对比度 $worst）", worst >= 1.05f)
    }

    // ── 真实封面色形态：面积大的浅色底 + 一小块饱和色 ──────────────────────

    @Test
    fun `大面积浅底加小色块也能取到那个色相`() {
        // 576 个像素里 540 近白、36 个饱和蓝（模拟"白底 + 蓝色图形"的封面）
        val pixels = IntArray(24 * 24) { i ->
            if (i < 36) rgb(30, 90, 220)
            else rgb(248, 248, 250)
        }
        val tint = CoverTint.tintFromPixels(pixels)
        assertNotNull(tint)
        val h = hsvOf(tint!!)[0]
        assertTrue("取到的色相 $h 偏离蓝色", h in 200f..245f)
    }

    @Test
    fun `近同色判定用于跳过无效染色`() {
        assertTrue(CoverTint.isNearlySame(0xFFF1F3F5.toInt(), 0xFFF2F4F6.toInt()))
        assertTrue(!CoverTint.isNearlySame(0xFFF1F3F5.toInt(), 0xFFE8F0FF.toInt()))
    }
}
