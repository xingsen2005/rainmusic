package com.xingsen.rainmusic.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 材质档 → 渲染参数的纯映射测试。
 *
 * 这组断言锁的是审计报告点名的那个缺陷：「档位 2 是语义空洞」。
 * 上一版把"要不要真折射"写死成 `tier >= 3`，于是档 2 既不是纯色板、
 * 也拿不到真折射——用户在滑块上看到的是"玻璃突然没了"。
 * 现在这张表是唯一真相来源，所以直接测它。
 */
class GlassTierSpecTest {

    @Test
    fun `档 0 是纯色板_没有任何光学件`() {
        val spec = GlassTierSpec.of(0)
        assertFalse("档 0 不能有真模糊", spec.blurEnabled)
        assertFalse("档 0 不能有真折射", spec.refractionEnabled)
        assertFalse("档 0 不能有色散", spec.chromaticAberration)
        assertEquals("档 0 的面必须是不打折的纯色面", 1f, spec.faceScale, 1e-6f)
        assertEquals("档 0 没有折射量", 0f, spec.refractionAmountFactor, 1e-6f)
        assertEquals("档 0 没有焦散", 0f, spec.causticFactor, 1e-6f)
    }

    @Test
    fun `档 1 是静态磨砂_有模糊但没有折射`() {
        val spec = GlassTierSpec.of(1)
        assertTrue("档 1 应当有真模糊", spec.blurEnabled)
        assertFalse("档 1 不该有真折射", spec.refractionEnabled)
        assertFalse("档 1 不该有色散", spec.chromaticAberration)
        assertEquals("档 1 的面要比档 0 透", 0.68f, spec.faceScale, 1e-6f)
    }

    @Test
    fun `档 2 必须已经是液态玻璃_不能是语义空洞`() {
        val spec = GlassTierSpec.of(2)
        assertTrue("档 2 应当有真模糊", spec.blurEnabled)
        assertTrue(
            "档 2 必须有真折射：上一版这里没有折射，档 2 成了'有面有亮线有投影却不是玻璃'的空洞",
            spec.refractionEnabled
        )
        assertFalse("色散是纯装饰，从档 3 才有", spec.chromaticAberration)
        assertTrue("档 2 的折射量必须大于 0", spec.refractionAmountFactor > 0f)
    }

    @Test
    fun `档 3 档 4 带色散`() {
        assertTrue(GlassTierSpec.of(3).chromaticAberration)
        assertTrue(GlassTierSpec.of(4).chromaticAberration)
    }

    @Test
    fun `不存在既没有模糊也没有折射的中间档`() {
        // 语义空洞的通用定义：这一档有光学件的痕迹（面更透 / 有折射环），
        // 却又拿不到任何真光学件。逐档断言"要么是纯色板(0)，要么至少要有真模糊"。
        for (tier in 0..4) {
            val spec = GlassTierSpec.of(tier)
            if (tier == 0) {
                assertFalse("档 0 必须是纯色板", spec.blurEnabled || spec.refractionEnabled)
            } else {
                assertTrue("档 $tier 至少要有真模糊，不能是空洞", spec.blurEnabled)
            }
        }
    }

    @Test
    fun `折射量随档单调不减`() {
        var prev = -1f
        for (tier in 0..4) {
            val v = GlassTierSpec.of(tier).refractionAmountFactor
            assertTrue("档 $tier 的折射量不该比上一档小", v >= prev)
            prev = v
        }
    }

    @Test
    fun `折射带宽度随档单调不减`() {
        var prev = -1f
        for (tier in 0..4) {
            val v = GlassTierSpec.of(tier).refractionHeightFactor
            assertTrue("档 $tier 的折射带不该比上一档窄", v >= prev)
            prev = v
        }
    }

    @Test
    fun `模糊半径随档单调不减`() {
        var prev = -1f
        for (tier in 0..4) {
            val v = GlassTierSpec.of(tier).blurRadiusFactor
            assertTrue("档 $tier 的模糊不该比上一档弱", v >= prev)
            prev = v
        }
    }

    @Test
    fun `面透明度随档单调不减地更透`() {
        var prev = Float.MAX_VALUE
        for (tier in 0..4) {
            val v = GlassTierSpec.of(tier).faceScale
            assertTrue("档 $tier 的面不该比上一档更不透明", v <= prev)
            prev = v
        }
    }

    @Test
    fun `焦散从档 2 起才有`() {
        assertEquals(0f, GlassTierSpec.of(0).causticFactor, 1e-6f)
        assertEquals(0f, GlassTierSpec.of(1).causticFactor, 1e-6f)
        assertTrue(GlassTierSpec.of(2).causticFactor > 0f)
        assertTrue(GlassTierSpec.of(4).causticFactor >= GlassTierSpec.of(2).causticFactor)
    }

    @Test
    fun `越界档位被夹到有效区间`() {
        assertEquals(GlassTierSpec.of(0).tier, GlassTierSpec.of(-5).tier)
        assertEquals(GlassTierSpec.of(4).tier, GlassTierSpec.of(99).tier)
    }

    @Test
    fun `降级路径的面也不能压成一块白卡片`() {
        // 没有真模糊时（API 24–30）面要略透，靠斜射高光 / 颗粒 / 边缘光学件补层次；
        // 但也不能透到"透字"（那要 ≥ 0.25 的透出量）。
        for (tier in 1..4) {
            val s = GlassTierSpec.of(tier).fallbackFaceScale
            assertTrue("档 $tier 的降级面不该是完全不透明", s < 1f)
            assertTrue("档 $tier 的降级面不该透到能读出背后的字", s > 0.8f)
        }
    }
}
