package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.xingsen.rainmusic.ui.theme.Radius

/**
 * 页面内容的底部让位高度（底部导航胶囊 / 迷你播放器占据的区域）。
 *
 * 由 [com.xingsen.rainmusic.ui.AppScaffold] 提供，列表页用它作为 `contentPadding` 的底部值：
 * 这样最后一项不会被胶囊挡住，而滚动中的内容又能**钻到**胶囊下方被毛玻璃糊掉——
 * 这正是原型里"内容在导航条背后流动"的观感。若改为给内容整体加 padding，就什么都糊不到了。
 */
val LocalBottomInset = compositionLocalOf { 0.dp }

/** 列表页统一的内容内边距：底部留出胶囊高度 */
@Composable
fun listContentPadding(top: Dp = 0.dp, bottomExtra: Dp = 0.dp): PaddingValues =
    PaddingValues(top = top, bottom = LocalBottomInset.current + bottomExtra)

/**
 * 浮动面板 —— 现在只是 [GlassSurface] 的一层兼容壳。
 *
 * 保留这个名字是因为全项目 37 处调用都在用它，逐个改成 `GlassSurface` 只会制造 diff；
 * 材质升级在 [GlassSurface] 里完成。
 *
 * 需要显式指定"实心/带色/玻璃"三档时直接调 [GlassSurface]，别在这里加参数。
 */
@Composable
fun FloatingSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.card),
    /** 传了颜色就退化成不模糊的实心面（背后没内容可透的位置用它，免得白得发灰） */
    color: Color = Color.Unspecified,
    shadow: Dp = 16.dp,
    /** 按下辉光：光学件（高光 / 亮线）变亮，替代 M3 涟漪。见 [GlassSurface] */
    glow: Float = 0f,
    /**
     * 按下进度 0..1：去霜 + 折射环 / 内阴影升满。与 [glow] 分工不同，可同时给。
     *
     * **函数形式**：绘制期才求值。拖动底栏时按下进度每帧都在变，
     * 写成普通入参就意味着整块面板每帧重组一次。
     */
    press: () -> Float = { 0f },
    /**
     * 玻璃变体。**默认 Solid（实心面）**——§18.10 主修复：贴页面底色的卡片不许带玻璃感
     * （半透明发灰、深色下暗黑外泄），只有真正的悬浮玻璃件显式传 [GlassVariant.Glass]
     * （底栏 / 迷你条 / 返回键三处）。
     */
    variant: GlassVariant = GlassVariant.Solid,
    /** 折射环宽度；null 用材质档算出的值 */
    rimWidth: Dp? = null,
    /** 内阴影带宽度；null 用材质档算出的值 */
    innerShadeWidth: Dp? = null,
    /** 真折射折射高度；null 用默认 24dp（返回键这类小圆钮传 16dp） */
    refractionHeight: Dp? = null,
    /** 真折射折射量（**像素**）；null 用默认 18dp */
    refractionAmount: Dp? = null,
    /** 真折射模糊半径；null 用默认 18dp（返回键传 12dp） */
    refractionBlur: Dp? = null,
    /** 真折射背景源（§23.15）；null 或材质档不支持时走分层降级 */
    backdrop: LayerBackdrop? = null,
    /** 暗面混合系数 0..1（播放页底栏用，详见 [GlassSurface] 的同名参数） */
    darkMix: Float = 0f,
    /** 绘制期的图层变换（放大镜等），详见 [GlassSurface] 的同名参数 */
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier,
        shape = shape,
        variant = variant,
        tint = color,
        shadow = shadow,
        glow = glow,
        press = press,
        rimWidth = rimWidth,
        innerShadeWidth = innerShadeWidth,
        refractionHeight = refractionHeight,
        refractionAmount = refractionAmount,
        refractionBlur = refractionBlur,
        backdrop = backdrop,
        darkMix = darkMix,
        layerBlock = layerBlock,
        contentPadding = contentPadding,
        content = content
    )
}
