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
    val durationMs: Long = 0L,
    /**
     * 这个队列是从哪个列表建起来的（默认列表 / 自建列表 id）；null = 与列表无关。
     *
     * 列表页要靠它判断"当前曲目是不是我这个列表里的"：队列来自别的列表时，
     * 本列表不该把别人的歌标成"正在播放"，只该显示自己记下的"上次播到哪首"。
     */
    val listId: String? = null,
    /**
     * A-B 循环的 A / B 点（毫秒，按**界面显示的时间轴**，倒放时已换算回原曲位置）。
     * A 单独存在时只有标记，不循环；A 与 B 都在且 [abLooping] 为真才是播放中循环。
     */
    val abA: Long? = null,
    val abB: Long? = null,
    val abLooping: Boolean = false,
    /** 倒放已生效：此刻放的是倒序 WAV，进度条按原曲时间倒着走 */
    val reversing: Boolean = false,
    /** 倒放文件正在生成（解码 + 倒写，通常 1–3 秒） */
    val reversePreparing: Boolean = false
) {
    fun currentSong(): Song? = songs.getOrNull(currentIndex)

    /** A-B 段落在进度条上的两个比例，缺一个点就是 null */
    val abRange: Pair<Float, Float>?
        get() {
            val a = abA ?: return null
            val b = abB ?: return null
            if (durationMs <= 0) return null
            val fa = (a.toFloat() / durationMs).coerceIn(0f, 1f)
            val fb = (b.toFloat() / durationMs).coerceIn(0f, 1f)
            return fa to fb.coerceAtLeast(fa)
        }
}
