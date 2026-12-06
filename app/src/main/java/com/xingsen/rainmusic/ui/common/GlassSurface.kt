package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.DividerColor
import com.xingsen.rainmusic.ui.theme.GlassColors
import com.xingsen.rainmusic.ui.theme.LocalGlass
import com.xingsen.rainmusic.ui.theme.Radius
import dev.chrisbanes.haze.HazeState

/**
 * 玻璃材质的三档：决定"这块面板有多像玻璃"。
 *
 * - [Glass]：真模糊 + 56% 面色。浮在内容之上、背后有东西可透的容器都用它。
 * - [Solid]：不模糊的纯色面。用于背后没有内容可透的位置（例如贴在页面底色上的说明卡），
 *   免得为了模糊而模糊——透明 56% 的白色贴在 #F1F3F5 上只会显得发灰。
 * - [Tinted]：玻璃 + 一层 12% 主色，用于需要"属主"身份的容器（当前播放的一条、选中项）。
 */
enum class GlassVariant { Glass, Solid, Tinted }

/**
 * 液态玻璃面板：模糊 → 面色 → 1dp 亮边 → 顶部高光 → 大散射投影。
 *
 * 五层顺序不能换：
 * 1. 投影在最外层（`shadow` 不裁剪、不参与内容绘制）；
 * 2. 模糊只作用于"背后的世界"，因此要在 clip 之后、border 之前；
 * 3. 亮线与高光属于玻璃本体，画在面色之上；
 * 4. 内容在最里层，靠 [contentPadding] 与边缘拉开距离，否则文字会压住亮线。
 *
 * @param hazeState 需要真模糊时必须传入（由 `hazeSource` 采集的内容区域）；为 null 时退化为纯色面，
 *   低版本系统上 haze 也会自动走 fallbackTint。
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.card),
    variant: GlassVariant = GlassVariant.Glass,
    hazeState: HazeState? = null,
    tint: Color = Color.Unspecified,
    shadow: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlass.current
    // Composable 读取必须在 Modifier 链之外算好：Modifier.then 的参数不是 @Composable 上下文
    val tintLayer = if (variant == GlassVariant.Tinted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        Color.Transparent
    }
    /**
     * 能否真模糊。
     *
     * haze 只能模糊"同一窗口内、先于自己绘制的内容"。跨窗口的 Popup / Dialog 拿不到背后画面。
     *
     * 更关键的是：**本机的 haze 1.6.10 连同一窗口内也不出图**——把面色 alpha 调成 0 做对照，
     * 浮层背后的封面与文字依然清晰，底栏同样；说明 effect 的绘制整体是空操作，连
     * `backgroundColor` 都没画出来（真机实测，见 theme/Glass.kt 的说明）。
     * 因此这里一律走实心磨砂：面 + 亮线 + 高光 + 投影，不依赖 haze。
     * [hazeState] 参数保留着——将来 haze 修好（升级到 2.x 并换 API）时只需改这一处。
     */
    val face = tint.takeIf { it != Color.Unspecified && variant == GlassVariant.Solid }
        ?: glass.face
    val line = if (variant == GlassVariant.Solid) DividerColor else glass.line

    val base = modifier
        // ambient 比 spot 淡一半：环境光从四周来、方向光只在上方，两者同值会显得"发肿"
        .shadow(
            elevation = shadow,
            shape = shape,
            clip = false,
            ambientColor = glass.shadow.copy(alpha = glass.shadow.alpha * 0.5f),
            spotColor = glass.shadow
        )
        .clip(shape)
        .background(
            // 垂直渐变而不是纯色：纯白面上"顶部高光"和"边缘亮线"都会白叠白、彻底失效；
            // 让面上端最亮、下端压一档，高光才有落点，卡面才有体积
            Brush.verticalGradient(listOf(face, glass.faceDeep))
        )

    Box(
        modifier = base
            .then(if (tintLayer != Color.Transparent) Modifier.background(tintLayer) else Modifier)
            .border(1.dp, line, shape)
            .topHighlight(glass.highlight)
            .bottomShade()
            .padding(contentPadding),
        content = content
    )
}

/**
 * 底部 1dp 暗线：等价于 CSS 的 `inset 0 -1px 0 rgba(0,0,0,.06)`。
 *
 * 玻璃的"厚"是上亮下暗成对出现的——只有顶部高光时，下边缘会显得像是切开的纸。
 */
private fun Modifier.bottomShade(): Modifier = drawWithContent {
    drawContent()
    val h = 1.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color(0x10000000)),
            startY = size.height - h,
            endY = size.height
        ),
        topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - h),
        size = GeometrySize(size.width, h)
    )
}

/**
 * 顶部 1dp 高光：等价于 CSS 的 `inset 0 1px 0 rgba(255,255,255,.9)`。
 *
 * 用 1dp 垂直渐变而不是纯色线：渐变让亮线自然消失在两侧圆角里，
 * 纯色线在圆角处会断出一个突兀的直角色块。
 */
private fun Modifier.topHighlight(color: Color): Modifier = drawWithContent {
    drawContent()
    val h = 1.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(color, Color.Transparent),
            startY = 0f,
            endY = h
        ),
        size = GeometrySize(size.width, h)
    )
}
