package com.xingsen.rainmusic.playback

import com.xingsen.rainmusic.data.PlayMode
import com.xingsen.rainmusic.data.model.Song

/**
 * 播放队列状态快照（UI 只读）。
 *
 * 唯一事实源是 Media3 Player；本状态由 PlaybackController 监听 Player 事件后映射，
 * UI 不得自行修改。
 */
data class QueueState(
    val songs: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    /** 5 档播放模式。Media3 只有 3 档 repeatMode，映射关系见 [PlaybackController] */
    val playMode: PlayMode = PlayMode.LIST_LOOP,
    val isPlaying: Boolean = false,
    /** 静音状态：快捷按钮据此切换图标，避免 UI 另存一份再和播放器脱节 */
    val muted: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
) {
    fun currentSong(): Song? = songs.getOrNull(currentIndex)
}
