package com.xingsen.rainmusic.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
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
 * 主题入口。固定使用原型品牌色（不启用 dynamicColor，动态取色会覆盖 #0A59F7）。
 */
@Composable
fun RainMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}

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
