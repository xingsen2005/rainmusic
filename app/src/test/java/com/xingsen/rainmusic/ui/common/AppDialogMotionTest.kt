package com.xingsen.rainmusic.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 对话框进出场的取值范围（[AppDialogMotion]）。
 *
 * 这套参数抄自「动效与界面标准」的 `MochiDialog`，抄错的表现和按钮按压一样：
 * 不报错、不崩溃，只是"没有弹出感"——1.12 写成 0.12 就是"从一个点长出来"，
 * 淡入区间写成 0~1 就是"整块慢慢显影"，肉眼很难判断是没生效还是参数不对。
 *
 * 所以守四件事：
 * ① 进场从 1.12、退场收到 0.94（一放一收，方向相反）；
 * ② 两端必须正好落在 1.0（卡片最终就是实际尺寸，不能差一点点）；
 * ③ 透明度只取进度的一段，进场早显、退场早退；
 * ④ 弹簧刚度按标准稿的 `(2π / response)²` 换算，不是"响应时间当刚度用"。
 */
class AppDialogMotionTest {

    // ---------- 缩放 ----------

    @Test
    fun `进场从 1_12 缩到 1`() {
        assertEquals(1.12f, AppDialogMotion.scale(closing = false, progress = 0f), 1e-6f)
        assertEquals(1f, AppDialogMotion.scale(closing = false, progress = 1f), 1e-6f)
        // 单调：不能中途回弹（回弹归弹簧管，这里只是进度→尺寸的映射）
        var last = Float.MAX_VALUE
        for (i in 0..20) {
            val s = AppDialogMotion.scale(false, i / 20f)
            assertTrue("进度 $i 处缩放 $s 不小于上一步 $last", s <= last + 1e-6f)
            last = s
        }
    }

    @Test
    fun `退场从 1 收到 0_94`() {
        assertEquals(1f, AppDialogMotion.scale(closing = true, progress = 1f), 1e-6f)
        assertEquals(0.94f, AppDialogMotion.scale(closing = true, progress = 0f), 1e-6f)
    }

    @Test
    fun `缩放夹在 0 到 1 之间`() {
        // 弹簧会过冲，进度可能略微越界；落位时不能变成 1.001 倍（会有一像素的抖动）
        assertEquals(1.12f, AppDialogMotion.scale(false, -0.2f), 1e-6f)
        assertEquals(1f, AppDialogMotion.scale(false, 1.4f), 1e-6f)
        assertEquals(1f, AppDialogMotion.scale(true, 1.4f), 1e-6f)
        assertEquals(0.94f, AppDialogMotion.scale(true, -0.2f), 1e-6f)
    }

    // ---------- 透明度 ----------

    @Test
    fun `进场在前 35% 就显出来`() {
        assertEquals(0f, AppDialogMotion.alpha(closing = false, progress = 0f), 1e-6f)
        assertTrue(AppDialogMotion.alpha(false, 0.175f) in 0.01f..0.99f)
        assertEquals(1f, AppDialogMotion.alpha(closing = false, progress = 0.35f), 1e-6f)
        assertEquals(1f, AppDialogMotion.alpha(closing = false, progress = 1f), 1e-6f)
    }

    @Test
    fun `退场在前段就退干净`() {
        assertEquals(1f, AppDialogMotion.alpha(closing = true, progress = 1f), 1e-6f)
        assertEquals(0f, AppDialogMotion.alpha(closing = true, progress = 0.3f), 1e-6f)
        // 1.0 → 0.3 之间才在淡出，越往后越透明
        var last = 0f
        for (i in 3..10) {
            val a = AppDialogMotion.alpha(true, i / 10f)
            assertTrue("退场透明度必须随进度增大", a >= last)
            last = a
        }
    }

    // ---------- 遮罩 / 弹簧 ----------

    @Test
    fun `遮罩跟着整段进度`() {
        assertEquals(0f, AppDialogMotion.scrim(0f), 1e-6f)
        assertEquals(0.5f, AppDialogMotion.scrim(0.5f), 1e-6f)
        assertEquals(1f, AppDialogMotion.scrim(1f), 1e-6f)
        assertEquals(1f, AppDialogMotion.scrim(1.3f), 1e-6f)
    }

    @Test
    fun `弹簧刚度按 response 换算`() {
        // (2π / 0.36)² ≈ 304.6（标准稿 Pop）
        assertEquals(304.6f, AppDialogMotion.stiffnessFor(0.36f), 0.5f)
        // (2π / 0.28)² ≈ 503.5（标准稿 Settle）
        assertEquals(503.5f, AppDialogMotion.stiffnessFor(0.28f), 0.5f)
        // 响应越短刚度越大：这是"退场比进场快"的物理前提
        assertTrue(AppDialogMotion.stiffnessFor(0.28f) > AppDialogMotion.stiffnessFor(0.36f))
    }
}
