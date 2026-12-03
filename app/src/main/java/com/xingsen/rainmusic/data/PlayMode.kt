package com.xingsen.rainmusic.data

import androidx.annotation.StringRes
import com.xingsen.rainmusic.R

/**
 * 播放模式（5 档，顺序即点击循环顺序）。
 *
 * 为什么不直接用 Media3 的 `repeatMode`：它只有 OFF / ONE / ALL 三档，回答不了两件事——
 * 「随机」和「循环」是正交的，而「列表播放（播完暂停）」与「单曲播放」在 repeatMode 上
 * 都是 OFF。所以这里用产品语义定义 5 档，再由 [com.xingsen.rainmusic.playback.PlaybackController]
 * 翻译成 repeatMode + shuffleModeEnabled 的组合（单曲播放额外靠"循环回到自身时暂停"实现）。
 */
enum class PlayMode(@get:StringRes val labelRes: Int) {
    /** 列表循环：整表循环，播到最后回到第一首 */
    LIST_LOOP(R.string.play_mode_list_loop),

    /** 随机播放：打乱顺序循环 */
    SHUFFLE(R.string.play_mode_shuffle),

    /** 单曲循环：当前曲反复播放 */
    SINGLE_LOOP(R.string.play_mode_single_loop),

    /** 列表播放（播完暂停）：顺序播完整表后停在最后一首 */
    LIST_ONCE(R.string.play_mode_list_once),

    /** 单曲播放：当前曲播完即停 */
    SINGLE_ONCE(R.string.play_mode_single_once);

    /** 是否处于"会继续播下去"的状态，用于图标着色（循环=主色，不循环=中性） */
    val isLooping: Boolean
        get() = this == LIST_LOOP || this == SHUFFLE || this == SINGLE_LOOP

    /** 点一下切到下一档，5 档转一圈 */
    fun next(): PlayMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String?): PlayMode? = entries.firstOrNull { it.name == name }
    }
}
