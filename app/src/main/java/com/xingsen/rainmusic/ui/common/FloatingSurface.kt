package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.DividerColor
import com.xingsen.rainmusic.ui.theme.Radius
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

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
 * 浮动卡片：白面 + 双层阴影 + 0.5dp 描边 +（可选）背部模糊。
 *
 * 原型的面板都不是标准 Material Surface 的投影（M3 的 elevation 会带主色调 tint，
 * 在 #F1F3F5 灰底上显得发脏），所以这里自己叠：
 * 一层扩散很大的柔和阴影负责"浮起"，一层很浅的描边负责在浅色底上勾出边界。
 *
 * @param hazeState 传入即启用毛玻璃；为 null 时是纯白卡片（低版本系统会自动退化为纯色）。
 */
@Composable
fun FloatingSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.card),
    color: Color = Color.Unspecified,
    hazeState: HazeState? = null,
    hazeAlpha: Float = 0.78f,
    borderColor: Color = DividerColor,
    shadow: Dp = 16.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val face = if (color == Color.Unspecified) MaterialTheme.colorScheme.surface else color
    val base = modifier
        .shadow(
            elevation = shadow,
            shape = shape,
            clip = false,
            ambientColor = Color(0x14000000),
            spotColor = Color(0x1F000000)
        )
        .clip(shape)

    val withBlur = if (hazeState != null) {
        // Haze 1.6 起 HazeStyle 有 List<HazeTint>/HazeTint 两个构造重载，
        // 用具名参数会触发歧义，改用 EffectScope 逐项赋值更稳妥。
        base.hazeEffect(state = hazeState) {
            backgroundColor = face.copy(alpha = hazeAlpha)
            blurRadius = 26.dp
            noiseFactor = 0.04f
            fallbackTint = HazeTint(face.copy(alpha = hazeAlpha))
        }
    } else {
        base.background(face)
    }

    Box(
        modifier = withBlur
            .border(0.5.dp, borderColor, shape)
            .padding(contentPadding),
        content = content
    )
}
