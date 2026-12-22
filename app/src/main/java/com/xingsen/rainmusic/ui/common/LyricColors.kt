package com.xingsen.rainmusic.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.xingsen.rainmusic.data.LyricAppearance
import com.xingsen.rainmusic.util.PlayerPalette

/** 解析后的歌词前景色（设置页预览用；歌词页只取 covered 一档） */
data class LyricColors(val covered: Color, val uncovered: Color)

/**
 * 把 [LyricAppearance] 的存储值解析成渲染色。
 *
 * 存储值等于默认值时视为「未自定义」：跟随主题；播放页传入 [palette] 时改为跟随播放页
 * （播放页是独立语境：模糊封面底 + 固定白字）。用户显式选过色则永远优先。
 */
@Composable
fun rememberLyricColors(
    appearance: LyricAppearance,
    palette: PlayerPalette.Colors? = null
): LyricColors {
    val scheme = MaterialTheme.colorScheme
    val default = LyricAppearance.Default
    val darkSurface = scheme.surface.luminance() < 0.5f

    val uncovered = when {
        appearance.uncoveredColor != default.uncoveredColor -> Color(appearance.uncoveredColor)
        palette != null -> palette.secondaryColor()
        darkSurface -> Color(LyricAppearance.DarkUncoveredColor)
        else -> Color(default.uncoveredColor)
    }
    val covered = if (appearance.coveredColor == default.coveredColor) {
        if (palette != null) palette.lyricColor() else scheme.primary
    } else {
        Color(appearance.coveredColor)
    }
    return LyricColors(covered = covered, uncovered = uncovered)
}
