package com.xingsen.rainmusic.ui.player

import com.xingsen.rainmusic.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.data.LyricAppearance
import com.xingsen.rainmusic.data.LyricLine
import com.xingsen.rainmusic.ui.common.rememberLyricColors

/**
 * 歌词视图：逐行显示，当前行高亮并自动滚动到视图中央。
 *
 * 颜色与描边全部来自 [LyricAppearance]，不再写死 `colorScheme.primary`。
 * 描边用「同文本叠两层」实现：底层 `Stroke` 只画轮廓，上层正常填充。
 * Compose 的 TextStyle 没有原生描边属性，叠层比自绘 Canvas 更省事，
 * 且能自动继承字体、行高与文本对齐。
 */
@Composable
fun LyricsView(
    lines: List<LyricLine>,
    positionMs: Long,
    appearance: LyricAppearance = LyricAppearance.Default,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val currentIndex = lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)

    LaunchedEffect(currentIndex) {
        if (lines.isNotEmpty()) {
            listState.animateScrollToItem(
                index = currentIndex.coerceAtMost(lines.lastIndex),
                scrollOffset = -120
            )
        }
    }

    if (lines.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(R.string.no_lyrics),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val lyricColors = rememberLyricColors(appearance)
    val coveredColor = lyricColors.covered
    val uncoveredColor = lyricColors.uncovered
    val strokeOn = appearance.strokeEnabled && appearance.strokeAlpha > 0f
    val strokeColor = Color(appearance.strokeColor).copy(alpha = appearance.strokeAlpha)
    // 描边宽度按 px 给：TextStyle 的 drawStyle 不吃 dp
    val strokeWidthPx = with(LocalDensity.current) { 3.dp.toPx() }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 120.dp)
    ) {
        itemsIndexed(lines) { index, line ->
            val isCurrent = index == currentIndex
            val baseStyle = if (isCurrent) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.bodyLarge
            }
            val weight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
            val fillColor = if (isCurrent) coveredColor else uncoveredColor

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 2.dp)
            ) {
                if (strokeOn) {
                    Text(
                        text = line.text,
                        style = baseStyle.copy(
                            color = strokeColor,
                            fontWeight = weight,
                            drawStyle = Stroke(width = strokeWidthPx, join = StrokeJoin.Round)
                        )
                    )
                }
                Text(
                    text = line.text,
                    style = baseStyle.copy(color = fillColor, fontWeight = weight)
                )
            }
        }
    }
}
