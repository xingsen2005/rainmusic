package com.xingsen.rainmusic.ui.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 液态玻璃的两种样式。
 *
 * 移植自「动效与界面标准」mochi-compose 0.3.0 的 `MochiGlassStyle`：
 * 厚实样式沿用标准的折射、边光、投影，只把磨砂加厚、面色换成更实的那一套
 * （网页版 liquid.refract.im 的 `recipe(style, dark, h)` 的 `Thick` 分支）。
 */
enum class GlassStyle {
    /** 标准玻璃：8pt 模糊、外折射、边缘渗色、按尺寸出现的投影和环形阴影 */
    Regular,

    /** 厚实玻璃：磨砂更厚、透出的背景更少（菜单、警告框一类大面积面板） */
    Thick
}

/**
 * 液态玻璃材质。
 *
 * 渲染管线移植自「动效与界面标准」mochi-compose 0.3.0 的 `MochiGlass`
 * （`ui/feice/mochi/theme/MochiGlass.kt`），字段与语义一一对应：
 *
 * - [style]：标准 / 厚实；
 * - [tint]：染色（iOS 的 `.tint(_:)`），null 不染；透明度就是染色层的不透明度；
 * - [adaptive]：按背后亮度自动翻转明暗（每 250ms 取样，浅色底 0.1/0.3、深色底 0.7/0.9 两道迟滞），
 *   玻璃里的内容色跟着在 110ms 后用 180ms 换过去；
 * - [fallback]：没有背景来源或系统不支持时整块画的纯色。
 *
 * 参数随玻璃短边（pt）连续变化这件事不在这里——那是引擎内部的事（见 `engine/LiquidRecipe.kt`）。
 */
@Immutable
data class GlassMaterial(
    val style: GlassStyle = GlassStyle.Regular,
    val tint: Color? = null,
    val adaptive: Boolean = true,
    val fallback: Color? = null
) {
    /** 没有背景时的纯色 */
    fun fallbackColor(dark: Boolean): Color = fallback ?: when (style) {
        GlassStyle.Thick -> if (dark) Color(0xF02C2C2E) else Color(0xF2F5F5F7)
        GlassStyle.Regular -> if (dark) Color(0xE62C2C2E) else Color(0xEBF5F5F7)
    }
}

/** 内置材质：标准、厚实 */
object GlassMaterialDefaults {
    /** 标准玻璃（底栏、迷你播放条、按钮、面板） */
    val Regular: GlassMaterial = GlassMaterial()

    /** 厚实玻璃（选择列表、警告框一类大面积面板） */
    val Thick: GlassMaterial = GlassMaterial(style = GlassStyle.Thick)
}

/**
 * 当前默认材质。栏与控件读它；本项目目前全部用 [GlassMaterialDefaults.Regular]。
 */
val LocalGlassMaterial: ProvidableCompositionLocal<GlassMaterial> =
    staticCompositionLocalOf { GlassMaterialDefaults.Regular }

/**
 * 玻璃外阴影的强度（0–1，乘在配方的 shadowOpacity 上），画的时候读，不引起重组。
 *
 * 影子是给「浮在内容上面」的玻璃用的：背后只有纯色底、没有内容时去掉。
 */
val LocalGlassShadow: ProvidableCompositionLocal<() -> Float> = compositionLocalOf { { 1f } }

/**
 * 玻璃里的内容所在的明暗：玻璃自适应翻到另一种明暗时和主题不同。
 * 玻璃外面是主题的深浅。
 */
val LocalGlassDark: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

/**
 * 玻璃上的文字和细节颜色（网页版 liquid.refract.im 的 CSS：--label-light / --label-dark、--sub、--hair）。
 *
 * 浅玻璃上是黑、深玻璃上是白，按不透明度分三档。
 */
object GlassContent {
    /** 标题、正文、图标：浅玻璃黑 86%，深玻璃白 94% */
    fun label(dark: Boolean): Color =
        if (dark) Color(1f, 1f, 1f, 0.94f) else Color(0f, 0f, 0f, 0.86f)

    /** 次要文字、副标题、未选中的标签：浅玻璃黑 50%，深玻璃白 58% */
    fun secondary(dark: Boolean): Color =
        if (dark) Color(1f, 1f, 1f, 0.58f) else Color(0f, 0f, 0f, 0.5f)

    /** 分隔线、关着的圆形底块、滑轨：浅玻璃黑 10%，深玻璃白 14% */
    fun separator(dark: Boolean): Color =
        if (dark) Color(1f, 1f, 1f, 0.14f) else Color(0f, 0f, 0f, 0.1f)

    /**
     * 玻璃上的强调色字和图标：浅玻璃上把强调色提亮（亮度 +0.12、饱和度拉满），
     * 原色在灰白的玻璃上发闷、不好认；深玻璃上原样。
     */
    fun accent(color: Color, dark: Boolean): Color {
        if (dark) return color
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(color.toArgb(), hsl)
        hsl[1] = 1f
        hsl[2] = (hsl[2] + AccentLift).coerceAtMost(0.72f)
        return Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl)).copy(alpha = color.alpha)
    }
}

private const val AccentLift = 0.12f

/**
 * 主题当前的深浅。
 *
 * 用**配色方案的底色亮度**判断，而不是另开一个开关：`LocalAppliedDark` 只在
 * `RainMusicApp` 里提供，预览与单测里读它会拿到默认的 false。
 */
@Composable
fun glassThemeDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** 玻璃外面那圈（投影、环形阴影）画到多远（dp）：与引擎的配方一致 */
fun GlassMaterial.outlineReach(dark: Boolean, shortSide: Float = 44f): Dp =
    com.xingsen.rainmusic.ui.glass.engine.liquidRecipe(style, dark, shortSide).reach.dp
