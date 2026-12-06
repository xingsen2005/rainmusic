package com.xingsen.rainmusic.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.xingsen.rainmusic.data.ThemeMode

/**
 * Material3 配色映射。原则：
 *
 * - `surface` = 卡片白（列表卡片、底部胶囊、弹层的底色）；
 * - `background` = 页面底色 #F1F3F5，比卡片暗一档，卡片靠"更亮的白"浮起来；
 * - `surfaceContainer*` 供 BottomSheet / 菜单等自动取色，全部指向卡片白；
 * - 语义色只映射 error（M3 只认这一档），warning/confirm 由 [Warning]/[Confirm] 直接取用；
 * - 所有文字色取 `TextPrimary/Secondary/Tertiary`，即"黑色叠 90/60/38% 透明度"，
 *   这样换深色模式只需换基色，不必维护两套灰阶。
 */
private val LightColors = lightColorScheme(
    primary = Primary,
    onPrimary = CardBg,
    primaryContainer = Primary,
    onPrimaryContainer = CardBg,
    secondary = TextSecondary,
    onSecondary = CardBg,
    background = Bg,
    onBackground = TextPrimary,
    surface = CardBg,
    onSurface = TextPrimary,
    surfaceVariant = Bg,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = CardBg,
    surfaceContainerLow = CardBg,
    surfaceContainer = CardBg,
    surfaceContainerHigh = CardBg,
    surfaceContainerHighest = CardBg,
    outline = TextTertiary,
    outlineVariant = DividerColor,
    error = DangerText,
    onError = CardBg
)

private val DarkColors = darkColorScheme(
    primary = PrimaryDark,
    onPrimary = BgDark,
    primaryContainer = PrimaryDark,
    onPrimaryContainer = BgDark,
    secondary = TextSecondaryDark,
    onSecondary = BgDark,
    background = BgDark,
    onBackground = TextPrimaryDark,
    surface = CardBgDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = BgDark,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = CardBgDark,
    surfaceContainerLow = CardBgDark,
    surfaceContainer = CardBgDark,
    surfaceContainerHigh = CardBgDark,
    surfaceContainerHighest = CardBgDark,
    outline = TextTertiaryDark,
    outlineVariant = DividerColorDark,
    error = DangerTextDark,
    onError = BgDark
)

/**
 * 主题入口。
 *
 * [seedColor] 是用户在「用户界面 → 全局主题色」里选的颜色；为空时用原型品牌色。
 * 只覆盖 primary 一族（primary / onPrimary / primaryContainer），其余中性色仍用设计稿色板：
 * 换主题色是为了改强调色，不该把背景和文字灰阶一起带偏。
 */
@Composable
fun RainMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    seedColor: Color? = null,
    content: @Composable () -> Unit
) {
    val scheme = remember(darkTheme, seedColor) { buildScheme(darkTheme, seedColor) }
    val glass = if (darkTheme) DarkGlass else LightGlass
    // 玻璃 token 与配色同步切换：弹层、底栏、播放条都从这里取面色与亮线。
    //
    // LocalContentColor 必须在这里给：它的框架默认值是**黑色**，而 Material3 只在 `Surface`
    // 内部才会按背景色推导一次。本项目的容器是自绘的 Box / GlassSurface，不走 Surface，
    // 于是任何没显式写 color/tint 的文字与图标在深色主题下都会变成黑字黑图标
    //（真机复现：顶栏「默认列表」、搜索按钮、多选条的关闭 ×）。
    CompositionLocalProvider(
        LocalGlass provides glass,
        LocalContentColor provides scheme.onSurface
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

private fun buildScheme(dark: Boolean, seed: Color?): ColorScheme {
    val base = if (dark) DarkColors else LightColors
    if (seed == null) return base
    val primary = if (dark) seed.liftedForDark() else seed
    val onPrimary = primary.readableOn()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primary,
        onPrimaryContainer = onPrimary
    )
}

/**
 * 深色底上直接放深色种子会看不清（#0A59F7 对 #0E1013 只有 2.6:1）。
 * 把明度提到 0.78、饱和度收到 0.75 以内，既保证可读又不至于荧光刺眼。
 */
private fun Color.liftedForDark(): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    hsv[2] = hsv[2].coerceAtLeast(0.78f)
    hsv[1] = hsv[1].coerceAtMost(0.75f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** 主色上的文字取黑或白，按相对亮度判断哪边对比更高 */
private fun Color.readableOn(): Color =
    if (luminance() > 0.5f) Color(0xFF1A1A1A) else Color.White

/**
 * 设置里的三档外观偏好 → 实际是否深色。
 *
 * 抽成纯函数是因为有三处要用同一个判定：主题入口、状态栏图标明暗、
 * 播放页「暗黑模式」快捷按钮的图标方向。三处各写一遍 `when` 迟早会走岔。
 */
fun ThemeMode.resolveDark(systemInDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemInDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}
