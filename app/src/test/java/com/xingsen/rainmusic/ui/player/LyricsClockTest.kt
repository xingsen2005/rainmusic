package com.xingsen.rainmusic.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** 帧级时钟的外推：暂停冻结、播放按帧推进、上限防跑飞 */
class LyricsClockTest {

    @Test
    fun `暂停时锁在锚点`() {
        assertEquals(
            1200L,
            LyricsClockMath.at(
                anchorMs = 1200L,
                anchorUptimeNanos = 0L,
                nowUptimeNanos = 500_000_000L,
                isPlaying = false
            )
        )
    }

    @Test
    fun `播放时按经过时间推进`() {
        assertEquals(
            1700L,
            LyricsClockMath.at(
                anchorMs = 1200L,
                anchorUptimeNanos = 0L,
                nowUptimeNanos = 500_000_000L,
                isPlaying = true
            )
        )
    }

    @Test
    fun `外推有上限`() {
        assertEquals(
            1200L + LyricsClockMath.MaxExtrapolationMs,
            LyricsClockMath.at(
                anchorMs = 1200L,
                anchorUptimeNanos = 0L,
                nowUptimeNanos = 10_000_000_000L,
                isPlaying = true
            )
        )
    }

    @Test
    fun `时钟回跳不会把位置带到负数`() {
        assertEquals(
            0L,
            LyricsClockMath.at(
                anchorMs = -300L,
                anchorUptimeNanos = 0L,
                nowUptimeNanos = 1_000_000L,
                isPlaying = false
            )
        )
    }
}
