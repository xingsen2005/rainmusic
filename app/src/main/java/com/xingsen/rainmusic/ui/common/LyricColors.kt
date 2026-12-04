package com.xingsen.rainmusic.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.xingsen.rainmusic.data.LyricAppearance

/** 解析后的歌词前景色 */
data class LyricColors(val covered: Color, val uncovered: Color)

/**
 * 把 [LyricAppearance] 的存储值解析成真正用于渲染的颜色。
 *
 * 存储值等于默认值时视为「未自定义」，跟随主题：
 * - 未覆盖行：浅色主题用 #1A1A1A，深色主题换成 [LyricAppearance.DarkUncoveredColor]；
 * - 已覆盖行：取 `colorScheme.primary`，改了「全局主题色」歌词高亮会同步变化。
 *
 * 存储值不等于默认值（用户显式选过色）时原样返回。
 * 设置页与歌词页共用本函数，保证「设置里显示的颜色 == 实际渲染的颜色」。
 */
@Composable
fun rememberLyricColors(appearance: LyricAppearance): LyricColors {
    val scheme = MaterialTheme.colorScheme
    val default = LyricAppearance.Default
    val darkSurface = scheme.surface.luminance() < 0.5f

    val uncovered = when {
        appearance.uncoveredColor != default.uncoveredColor -> Color(appearance.uncoveredColor)
        darkSurface -> Color(LyricAppearance.DarkUncoveredColor)
        else -> Color(default.uncoveredColor)
    }
    val covered = if (appearance.coveredColor == default.coveredColor) {
        scheme.primary
    } else {
        Color(appearance.coveredColor)
    }
    return LyricColors(covered = covered, uncovered = uncovered)
}
