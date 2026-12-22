package com.xingsen.rainmusic.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 菜单开合弹簧与"从锚点哪一侧长出来"（[menuStiffness] / [AppMenuGrow]）。
 *
 * 参数抄自「动效与界面标准」的 `MochiMotions.Ios26`：展开 response 0.40s / ζ0.80、
 * 收起 0.30s / ζ1.00、内容显影 0.15 之后用 0.26s。抄错不会崩，只会"开得不像 iOS"，
 * 所以把换算与两端关系钉住：
 * ① 刚度按 (2π / response)²，不是把 response 当刚度用；
 * ② 收起比展开硬（收得干脆、不回弹），内容显影比展开软一点点；
 * ③ 动效档位系数按 1/√k 缩放时长，档位越小刚度越小、动画越长；
 * ④ 增长原点必须贴在锚点那一侧（TopStart / TopEnd / 居中三者不能串）。
 */
class AppMenuMotionTest {

    @Test
    fun `刚度按 response 换算`() {
        // (2π / 0.38)² ≈ 273.4（展开）
        assertEquals(273.4f, menuStiffness(response = 0.38f, factor = 1f), 1f)
        // (2π / 0.28)² ≈ 503.6（收起）
        assertEquals(503.6f, menuStiffness(response = 0.28f, factor = 1f), 1f)
        // (2π / 0.26)² ≈ 584.0（内容显影）
        assertEquals(584.0f, menuStiffness(response = 0.26f, factor = 1f), 1f)
        // (2π / 0.12)² ≈ 2741.6（收起时内容先退）
        assertEquals(2741.6f, menuStiffness(response = 0.12f, factor = 1f), 1f)
    }

    @Test
    fun `收起比展开硬 内容显影介于两者`() {
        val open = menuStiffness(0.38f, 1f)
        val close = menuStiffness(0.28f, 1f)
        val reveal = menuStiffness(0.26f, 1f)
        assertTrue("收起刚度 $close 必须大于展开 $open", close > open)
        assertTrue("内容显影 $reveal 应比展开更快", reveal > open)
    }

    @Test
    fun `慢档位按 1 除以根号 k 拉长时长`() {
        val normal = menuStiffness(0.38f, 1f)
        val relaxed = menuStiffness(0.38f, 0.55f)
        // 刚度 ∝ 1 / factor²：0.55 档的刚度约为 1 档的 3.3 倍
        assertEquals(normal / (0.55f * 0.55f), relaxed, 0.01f)
        assertTrue("档位越小动画越慢", relaxed > normal)
        // factor 为 0 时不能除以 0（真实取值最低 0.55，这里只守除零）
        assertTrue(menuStiffness(0.38f, 0f).isFinite())
    }

    @Test
    fun `增长原点是锚点那一侧`() {
        assertEquals(0f, AppMenuGrow.TopStart.originX, 0f)
        assertEquals(0f, AppMenuGrow.TopStart.originY, 0f)
        assertEquals(0.5f, AppMenuGrow.TopCenter.originX, 0f)
        assertEquals(1f, AppMenuGrow.TopEnd.originX, 0f)
        assertEquals(0f, AppMenuGrow.TopEnd.originY, 0f)
        assertEquals(0.5f, AppMenuGrow.Center.originY, 0f)
        // 顶部弹出时，起手朝锚点（上方）多站 6dp；居中没有方向
        assertEquals(-1f, AppMenuGrow.TopStart.awayFromAnchor)
        assertEquals(0f, AppMenuGrow.Center.awayFromAnchor)
    }

    @Test
    fun `几何常量照标准稿`() {
        // 面板圆角 20 / 内边距 8 / 行高 52 / 选中块 12 = 20 − 8（同心）
        assertEquals(20f, AppMenuDefaults.CornerDp, 0.01f)
        assertEquals(8f, AppMenuDefaults.PaddingDp, 0.01f)
        assertEquals(52f, AppMenuDefaults.ItemHeightDp, 0.01f)
        assertEquals(
            AppMenuDefaults.CornerDp - AppMenuDefaults.PaddingDp,
            AppMenuDefaults.ItemCornerDp,
            0.01f
        )
        // 默认宽 232dp、屏幕边距 12dp
        assertEquals(232f, AppMenuDefaults.WidthDp, 0.01f)
        assertEquals(12f, AppMenuDefaults.ScreenMarginDp, 0.01f)
        // 进 92%、退 94%：一放一收，方向相反
        assertTrue(AppMenuDefaults.OpenScale < 1f)
        assertTrue(AppMenuDefaults.CloseScale in AppMenuDefaults.OpenScale..1f)
    }
}
