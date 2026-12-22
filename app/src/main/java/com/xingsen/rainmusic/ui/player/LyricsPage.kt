package com.xingsen.rainmusic.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mocharealm.accompanist.lyrics.ui.composable.list.LyricsLazyListState
import com.xingsen.rainmusic.data.LyricAppearance
import com.xingsen.rainmusic.data.LyricsLoadState
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.PlayerPalette
import kotlin.math.abs

/**
 * 歌词页：整页覆盖在封面页之上，只做三件事——顶部曲名、中间歌词、右滑返回。
 *
 * 旧版在这里挂了「长按抓行 → 拖到右侧指示牌 → 再点确认」的两步状态机，
 * 以及一块只在拖动时出现的指示牌。那套东西要同时旁听页面指针、列表指针和
 * 点击判定，任何一处时序变化都会让"点行"和"关页面"互相抢；现在删掉，
 * 交互收敛成两条：**点某一行跳到那一行，点空白 / 右滑收起歌词页**。
 *
 * 手势旁听器挂在页面层、退出点击挂在歌词视口层：两者必须在不同节点上，
 * 否则 `Initial` 通道的旁听会和 `Main` 通道的 clickable 互相顶掉。
 */
@Composable
fun LyricsPageLayer(
    progress: Animatable<Float, AnimationVector1D>,
    titleHandoff: Animatable<Float, AnimationVector1D>,
    title: String,
    artist: String,
    lyricColor: Color,
    secondaryColor: Color,
    state: LyricsLoadState,
    listState: LyricsLazyListState,
    positionMs: Long,
    isPlaying: Boolean,
    appearance: LyricAppearance,
    palette: PlayerPalette.Colors,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val handoffRisePx = with(LocalDensity.current) { TitleHandoffRise.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress.value }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var dx = 0f
                    var dy = 0f
                    var dismissed = false
                    val threshold = 48.dp.toPx()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        // 列表会吃掉纵向位移，这里要的是真实轨迹，所以用忽略消费的增量
                        val delta = change.positionChangeIgnoreConsumed()
                        dx += delta.x
                        dy += delta.y
                        if (!dismissed && dx > threshold && abs(dx) > abs(dy)) {
                            dismissed = true
                            latestOnDismiss()
                        }
                    }
                }
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(Modifier.height(LyricsTopPadding))

            // 这一格只是封面浮层的落点占位，不能自己再画一张封面。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Space.gutterWide)
                    .graphicsLayer {
                        val alpha = headerTitleAlpha(titleHandoff.value)
                        this.alpha = alpha
                        translationY = -handoffRisePx * (1f - alpha)
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.size(LyricsCoverSide))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = lyricColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(LyricsHeaderGap))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(
                        start = Space.gutterWide,
                        end = Space.gutterWide,
                        bottom = LyricsViewportBottom
                    )
                    // 库的行点击会消费事件，所以这里只在点空白时触发收起。
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onDismiss() }
            ) {
                LyricsStage(
                    state = state,
                    positionMs = positionMs,
                    isPlaying = isPlaying,
                    appearance = appearance,
                    palette = palette,
                    listState = listState,
                    modifier = Modifier.fillMaxSize(),
                    onSeek = onSeek,
                    onRetry = onRetry
                )
            }
        }
    }
}
