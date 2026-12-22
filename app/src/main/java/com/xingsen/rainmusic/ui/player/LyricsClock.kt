package com.xingsen.rainmusic.ui.player

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.isActive
import kotlin.math.min

/**
 * 播放位置的**帧级时钟**。
 *
 * 播放控制器每 500ms 才发布一次位置，直接用它驱动卡拉OK会让扫光"一块一块蹦"。
 * 这里以每次发布为锚点，播放中按帧线性外推；暂停时锁在锚点上。
 *
 * 外推有上限，防止播放器在 seek / 缓冲 / 暂停时继续发布旧锚点，时钟冲到歌曲之外。
 * 计算是纯函数（[LyricsClockMath.at]），单独可测。
 */
internal object LyricsClockMath {

    /** 两次锚点之间最多外推 600ms，留 100ms 容差给 500ms 的发布周期 */
    const val MaxExtrapolationMs = 600L

    fun at(
        anchorMs: Long,
        anchorUptimeNanos: Long,
        nowUptimeNanos: Long,
        isPlaying: Boolean
    ): Long {
        if (!isPlaying) return anchorMs.coerceAtLeast(0L)
        val elapsed = (nowUptimeNanos - anchorUptimeNanos) / 1_000_000L
        val forward = min(elapsed.coerceAtLeast(0L), MaxExtrapolationMs)
        return anchorMs + forward
    }
}

private class ClockAnchor(var positionMs: Long, var uptimeNanos: Long)

/**
 * 返回一个读 Compose 快照状态的 `() -> Int`。
 *
 * `lyrics-ui` 用 `snapshotFlow { currentPosition() }` 观察时间轴：
 * 必须读快照状态，普通 getter 不会触发失效，画面会停住。
 * 帧循环只活在当前组合里——歌词页退出后整棵子树被摘掉，不会留下常驻 60fps 空转。
 */
@Composable
internal fun rememberLyricsClock(positionMs: Long, isPlaying: Boolean): () -> Int {
    val clock = remember { mutableLongStateOf(positionMs.coerceAtLeast(0L)) }
    val anchor = remember { ClockAnchor(positionMs, System.nanoTime()) }
    val playingRef = rememberUpdatedState(isPlaying)

    LaunchedEffect(positionMs) {
        anchor.positionMs = positionMs
        anchor.uptimeNanos = System.nanoTime()
        val snapped = positionMs.coerceAtLeast(0L)
        if (clock.longValue != snapped) clock.longValue = snapped
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            withInfiniteAnimationFrameNanos { }
            val next = LyricsClockMath.at(
                anchorMs = anchor.positionMs,
                anchorUptimeNanos = anchor.uptimeNanos,
                nowUptimeNanos = System.nanoTime(),
                isPlaying = playingRef.value
            )
            if (next != clock.longValue) clock.longValue = next
        }
    }

    return remember(clock) {
        {
            clock.longValue.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        }
    }
}
