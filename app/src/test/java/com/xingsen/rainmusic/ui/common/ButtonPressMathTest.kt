package com.xingsen.rainmusic.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 按住滑动的两件纯逻辑：形变的取值公式（[ButtonPressMath]）与跟手弹簧（[FollowSpring]）。
 *
 * 为什么值得单独测：这套参数是从「动效与界面标准」mochi-compose 抄来的，
 * 抄错一个量纲（dp 当 px、半径当直径、response 当 stiffness）在真机上的表现是
 * **"按下去毫无反应"**——不报错、不崩溃，只是手感没了，肉眼很难判断是没生效还是参数太小。
 *
 * 因此守三件事：
 * ① 宽按钮放大必须被 6dp 封顶（否则整行按钮会把卡片撑开）；
 * ② 跟手偏移必须单调、有界、在中心处为 0；
 * ③ 弹簧必须真的收敛、且松手时有**过冲**（不回弹就不是这套手感）。
 */
class ButtonPressMathTest {

    private val dt = 1f / 60f

    // ---------- 放大 ----------

    @Test
    fun `普通宽度按钮按满 pressScale`() {
        // 140px 宽、每边最多长 6px：1 + 12/140 = 1.0857 > 1.08，所以取 1.08
        assertEquals(1.08f, ButtonPressMath.targetScale(1.08f, 6f, 140f), 1e-4f)
    }

    @Test
    fun `整行宽按钮被 maxGrow 封顶`() {
        // 360px 宽：1 + 12/360 = 1.0333，远小于 1.08 —— 这正是"撑出卡片"的防线
        assertEquals(1.0333f, ButtonPressMath.targetScale(1.08f, 6f, 360f), 1e-3f)
        // 封顶后每边实际长出的量必须正好是 6px
        val s = ButtonPressMath.targetScale(1.08f, 6f, 360f)
        assertEquals(6f, (s - 1f) * 360f / 2f, 1e-2f)
    }

    @Test
    fun `未布局或不限宽时退回 pressScale`() {
        assertEquals(1.08f, ButtonPressMath.targetScale(1.08f, 6f, 0f), 1e-6f)
        assertEquals(
            1.08f,
            ButtonPressMath.targetScale(1.08f, Float.POSITIVE_INFINITY, 360f),
            1e-6f
        )
    }

    // ---------- 跟手 ----------

    @Test
    fun `手指在中心不偏移`() {
        assertEquals(0f, ButtonPressMath.followTarget(4f, 50f, 50f, 50f), 1e-6f)
    }

    @Test
    fun `偏移有界且左右对称`() {
        val right = ButtonPressMath.followTarget(4f, 100f, 50f, 50f)
        val left = ButtonPressMath.followTarget(4f, 0f, 50f, 50f)
        assertTrue("必须朝手指方向", right > 0f)
        assertEquals(-right, left, 1e-6f)
        // 手指拉到很远也不会超过上限（tanh 软封顶）
        val far = ButtonPressMath.followTarget(4f, 5000f, 50f, 50f)
        assertTrue("上限是 follow：$far", far <= 4f + 1e-4f)
        assertTrue("但确实很接近上限", far > 3.9f)
    }

    @Test
    fun `偏移随位移单调递增`() {
        var prev = Float.NEGATIVE_INFINITY
        var x = 0f
        while (x <= 200f) {
            val v = ButtonPressMath.followTarget(4f, x, 50f, 50f)
            assertTrue("x=$x 时应单调", v >= prev)
            prev = v
            x += 5f
        }
    }

    // ---------- 高光 ----------

    @Test
    fun `光半径主要看短边并被夹住`() {
        // 44dp 高、140dp 宽（按 2.75 密度取 px）：短边 121 × 1.2 + 长边 385 × 0.15 = 203
        assertEquals(203f, ButtonPressMath.glowRadius(121f, 385f, 110f, 440f), 0.5f)
        // 又大又长的面板封顶，不会整块发白
        assertEquals(440f, ButtonPressMath.glowRadius(600f, 1200f, 110f, 440f), 1e-3f)
        // 很小的按钮也有下限，否则光只亮一个点
        assertEquals(110f, ButtonPressMath.glowRadius(10f, 20f, 110f, 440f), 1e-3f)
    }

    @Test
    fun `压层浓度跟着放大程度走`() {
        assertEquals(0f, ButtonPressMath.pressAmount(1f, 1.08f), 1e-6f)
        assertEquals(1f, ButtonPressMath.pressAmount(1.08f, 1.08f), 1e-6f)
        assertEquals(0.5f, ButtonPressMath.pressAmount(1.04f, 1.08f), 1e-3f)
        // 过冲时不能超过 1（8% × 1.0 就是上限）
        assertEquals(1f, ButtonPressMath.pressAmount(1.2f, 1.08f), 1e-6f)
    }

    // ---------- 弹簧 ----------

    @Test
    fun `跟手弹簧收敛到目标`() {
        val spring = FollowSpring(ButtonPressSpec.ScaleResponse, ButtonPressSpec.ScaleDamping)
        repeat(180) { spring.step(1.08f, dt) }
        assertEquals(1.08f, spring.value, 1e-3f)
        assertTrue("速度应归零", abs(spring.velocity) < 0.01f)
    }

    @Test
    fun `松手时过冲_这是回弹的来源`() {
        val spring = FollowSpring(ButtonPressSpec.ScaleResponse, ButtonPressSpec.ScaleDamping, 1f)
        repeat(120) { spring.step(1.08f, dt) }
        var minValue = Float.MAX_VALUE
        repeat(120) {
            spring.step(1f, dt)
            if (spring.value < minValue) minValue = spring.value
        }
        assertTrue("松手后必须压过 1.0（过冲），实际 $minValue", minValue < 0.999f)
        repeat(240) { spring.step(1f, dt) }
        assertEquals(1f, spring.value, 1e-3f)
    }

    @Test
    fun `掉帧时积分不发散`() {
        // 20Hz 的极端帧间隔：240Hz 子步长要顶住
        val spring = FollowSpring(ButtonPressSpec.FollowResponse, ButtonPressSpec.FollowDamping)
        repeat(60) { spring.step(4f, 0.05f) }
        assertEquals(4f, spring.value, 1e-2f)
        assertTrue("不能爆掉：${spring.value}", abs(spring.value) < 10f)
    }

    @Test
    fun `snapTo 清零速度`() {
        val spring = FollowSpring(ButtonPressSpec.FollowResponse, ButtonPressSpec.FollowDamping)
        repeat(10) { spring.step(4f, dt) }
        assertTrue(spring.velocity > 0f)
        spring.snapTo(0f)
        assertEquals(0f, spring.value, 1e-6f)
        assertEquals(0f, spring.velocity, 1e-6f)
    }
}
