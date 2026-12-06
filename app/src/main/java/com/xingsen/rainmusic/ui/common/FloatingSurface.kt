package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.Radius
import dev.chrisbanes.haze.HazeState

/**
 * 页面内容的底部让位高度（底部导航胶囊 / 迷你播放器占据的区域）。
 *
 * 由 [com.xingsen.rainmusic.ui.AppScaffold] 提供，列表页用它作为 `contentPadding` 的底部值：
 * 这样最后一项不会被胶囊挡住，而滚动中的内容又能**钻到**胶囊下方被毛玻璃糊掉——
 * 这正是原型里"内容在导航条背后流动"的观感。若改为给内容整体加 padding，就什么都糊不到了。
 */
val LocalBottomInset = compositionLocalOf { 0.dp }

/**
 * 页面级 haze 状态：由 [com.xingsen.rainmusic.ui.AppScaffold] 提供，采集的是整页内容。
 *
 * 弹层想"真模糊"就必须复用这个已注册的采集源——自己 new 一个 HazeState 再包一层 hazeSource，
 * 在 1.6.x 上采不到内容（effect 只画出色、没有模糊），真机已验证。
 */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

/** 列表页统一的内容内边距：底部留出胶囊高度 */
@Composable
fun listContentPadding(top: Dp = 0.dp, bottomExtra: Dp = 0.dp): PaddingValues =
    PaddingValues(top = top, bottom = LocalBottomInset.current + bottomExtra)

/**
 * 浮动面板 —— 现在只是 [GlassSurface] 的一层兼容壳。
 *
 * 保留这个名字是因为全项目 37 处调用都在用它，逐个改成 `GlassSurface` 只会制造 diff；
 * 材质升级在 [GlassSurface] 里完成：面色 78% → 56%、加 1dp 边缘亮线与顶部高光、
 * 投影色换成玻璃专用的带紫深色（原来用 M3 的 `Modifier.shadow` 默认色，在 #F1F3F5 上发灰）。
 *
 * 需要显式指定"实心/带色/玻璃"三档时直接调 [GlassSurface]，别在这里加参数。
 */
@Composable
fun FloatingSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.card),
    /** 传了颜色就退化成不模糊的实心面（背后没内容可透的位置用它，免得白得发灰） */
    color: Color = Color.Unspecified,
    hazeState: HazeState? = null,
    shadow: Dp = 16.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier,
        shape = shape,
        variant = if (color == Color.Unspecified) GlassVariant.Glass else GlassVariant.Solid,
        hazeState = hazeState,
        tint = color,
        shadow = shadow,
        contentPadding = contentPadding,
        content = content
    )
}
