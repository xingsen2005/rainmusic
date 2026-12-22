package com.xingsen.rainmusic.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 果冻形变的积分测试。
 *
 * 这段是**纯逻辑**（零 Compose 依赖，所以能直接跑 JVM 单测）。要守住三件事：
 * ① 速度量纲（dp/s → 千 dp/s）不能错——错了果冻会"完全不动"；
 * ② 弹簧必须是**追**驱动量，不能是把驱动量直接当形变；
 * ③ 驱动量骤降到 0 时必须有**过冲**（负值），否则"急停"读不出被甩了一下的手感。
 */
class JellyMathTest {

    /** 60fps 的帧间隔 */
    private val dt = 1f / 60f

    @Test
    fun `速度量纲是千dp每秒`() {
        // 1000dp/s → 1.0；16ms 走 16dp 也是 1.0
        assertEquals(1f, JellyMath.velocity(16f, 0.016f), 1e-3f)
        assertEquals(1f, JellyMath.velocity(1000f, 1f), 1e-6f)
    }

    @Test
    fun `速度取绝对值_反向甩动也变形`() {
        assertEquals(JellyMath.velocity(16f, 0.016f), JellyMath.velocity(-16f, 0.016f), 1e-6f)
    }

    @Test
    fun `零或负帧间隔是安全的`() {
        assertEquals(0f, JellyMath.velocity(10f, 0f), 1e-6f)
        assertEquals(0f, JellyMath.velocity(10f, -0.01f), 1e-6f)
    }

    @Test
    fun `恒定驱动下形变收敛到驱动量`() {
        var s = JellyMath.Stretch()
        repeat(240) { s = JellyMath.step(s, 0.4f, dt) }
        assertEquals(0.4f, s.value, 5e-3f)
    }

    @Test
    fun `驱动骤降到零时形变过冲成负值_这就是急停的果冻`() {
        // 先甩到稳态
        var s = JellyMath.Stretch()
        repeat(60) { s = JellyMath.step(s, 0.5f, dt) }
        assertTrue("甩动中形变应为正", s.value > 0.3f)
        // 手指停住：驱动当帧归零
        var minValue = Float.MAX_VALUE
        repeat(60) {
            s = JellyMath.step(s, 0f, dt)
            if (s.value < minValue) minValue = s.value
        }
        assertTrue("急停后必须冲过零（过冲）", minValue < -0.05f)
        // 最后一定会静下来
        repeat(600) { s = JellyMath.step(s, 0f, dt) }
        assertTrue(JellyMath.settled(s))
    }

    @Test
    fun `形变收敛后不再有残余速度`() {
        var s = JellyMath.Stretch()
        repeat(900) { s = JellyMath.step(s, 0f, dt) }
        assertEquals(0f, s.value, 1e-3f)
        assertTrue(JellyMath.settled(s))
    }

    @Test
    fun `静止状态不被判为运动中`() {
        assertTrue(JellyMath.settled(JellyMath.Stretch()))
        assertFalse(JellyMath.settled(JellyMath.Stretch(value = 0.2f)))
    }

    @Test
    fun `形变映射到横向拉长与纵向压扁`() {
        assertEquals(1f, JellyMath.scaleX(0f), 1e-6f)
        assertEquals(1f, JellyMath.scaleY(0f), 1e-6f)
        assertTrue(JellyMath.scaleX(0.5f) > 1f)
        assertTrue(JellyMath.scaleY(0.5f) < 1f)
        // 纵向压扁比横向拉长更明显（mochi: 0.128 / 0.194）
        assertTrue(1f - JellyMath.scaleY(0.5f) > JellyMath.scaleX(0.5f) - 1f)
    }
}
