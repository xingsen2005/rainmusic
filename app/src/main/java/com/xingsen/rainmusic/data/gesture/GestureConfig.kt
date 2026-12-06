package com.xingsen.rainmusic.data.gesture

import androidx.annotation.StringRes
import com.xingsen.rainmusic.R

/**
 * 手势生效范围。
 *
 * 范围不是"实现细节"，而是产品约束：上滑/下滑这类手势在列表页会和滚动抢事件，
 * 长按上一曲只在播放页有对应控件。因此每个手势的动作可选项按范围裁剪，
 * 避免出现"双击顶部 → 显示歌词"这种绑得上却永远不触发的组合。
 */
enum class GestureScope {
    /** 仅播放页 */
    PLAYER,

    /** 仅歌曲 / 专辑 / 艺术家列表页 */
    LIST,

    /** 任意界面 */
    GLOBAL
}

/** 可绑定的手势（顺序即设置页展示顺序，与原型一致） */
enum class GestureId(
    val storageKey: String,
    @get:StringRes val labelRes: Int,
    val scope: GestureScope
) {
    SWIPE_UP("swipe_up", R.string.gesture_swipe_up, GestureScope.PLAYER),
    SWIPE_DOWN("swipe_down", R.string.gesture_swipe_down, GestureScope.PLAYER),
    SWIPE_LEFT("swipe_left", R.string.gesture_swipe_left, GestureScope.PLAYER),
    SWIPE_RIGHT("swipe_right", R.string.gesture_swipe_right, GestureScope.PLAYER),
    TAP_COVER("tap_cover", R.string.gesture_tap_cover, GestureScope.PLAYER),
    DOUBLE_TAP_TOP("double_tap_top", R.string.gesture_double_tap_top, GestureScope.LIST),
    LONG_PRESS_PROGRESS("long_press_progress", R.string.gesture_long_press_progress, GestureScope.PLAYER),
    LONG_PRESS_PREV("long_press_prev", R.string.gesture_long_press_prev, GestureScope.PLAYER),
    LONG_PRESS_PLAY("long_press_play", R.string.gesture_long_press_play, GestureScope.PLAYER),
    LONG_PRESS_NEXT("long_press_next", R.string.gesture_long_press_next, GestureScope.PLAYER),
    SHAKE("shake", R.string.gesture_shake, GestureScope.GLOBAL);

    /** 该手势允许绑定的动作 */
    fun availableActions(): List<GestureAction> = when (this) {
        // 进度条上只剩"精细调整"和"不响应"两种合理语义
        LONG_PRESS_PROGRESS -> listOf(GestureAction.FINE_SEEK, GestureAction.NONE)
        // 列表页没有播放上下文，只保留滚动相关
        DOUBLE_TAP_TOP -> listOf(GestureAction.SCROLL_TOP, GestureAction.NONE)
        SHAKE -> listOf(
            GestureAction.PREVIOUS,
            GestureAction.NEXT,
            GestureAction.RANDOM_NEXT,
            GestureAction.TOGGLE_PLAY,
            GestureAction.MUTE,
            GestureAction.NONE
        )
        else -> listOf(
            GestureAction.PREVIOUS,
            GestureAction.NEXT,
            GestureAction.TOGGLE_PLAY,
            GestureAction.MUTE,
            GestureAction.SHOW_LYRICS,
            GestureAction.FAST_SKIP,
            GestureAction.RANDOM_NEXT,
            GestureAction.NONE
        )
    }

    /** 是否允许绑定该动作（读盘数据校验用） */
    fun supports(action: GestureAction): Boolean = action in availableActions()

    companion object {
        fun fromKey(key: String): GestureId? = entries.firstOrNull { it.storageKey == key }

        /**
         * 原型「手势控制」页的默认绑定。
         *
         * 上滑 = 下一曲、下滑 = 上一曲：与列表的"内容向上滑 → 往后翻"同向，
         * 也与大多数播放器的封面切换方向一致（往上甩是"换下一张"）。
         */
        fun defaults(): Map<GestureId, GestureAction> = mapOf(
            SWIPE_UP to GestureAction.NEXT,
            SWIPE_DOWN to GestureAction.PREVIOUS,
            SWIPE_LEFT to GestureAction.NONE,
            SWIPE_RIGHT to GestureAction.NONE,
            TAP_COVER to GestureAction.SHOW_LYRICS,
            DOUBLE_TAP_TOP to GestureAction.SCROLL_TOP,
            LONG_PRESS_PROGRESS to GestureAction.FINE_SEEK,
            LONG_PRESS_PREV to GestureAction.FAST_SKIP,
            LONG_PRESS_PLAY to GestureAction.NONE,
            LONG_PRESS_NEXT to GestureAction.FAST_SKIP,
            SHAKE to GestureAction.RANDOM_NEXT
        )
    }
}

/** 手势可执行的动作 */
enum class GestureAction(@get:StringRes val labelRes: Int) {
    PREVIOUS(R.string.gesture_action_previous),
    NEXT(R.string.gesture_action_next),
    TOGGLE_PLAY(R.string.gesture_action_toggle_play),
    MUTE(R.string.gesture_action_mute),
    SHOW_LYRICS(R.string.gesture_action_show_lyrics),

    /**
     * 快速切歌：长按期间连续切歌，方向由触发手势决定
     * （长按上一曲 → 往前翻，长按下一曲 → 往后翻）。
     */
    FAST_SKIP(R.string.gesture_action_fast_skip),
    SCROLL_TOP(R.string.gesture_action_scroll_top),

    /** 毫秒级调整：长按进度条后进入相对拖动，50ms / dp */
    FINE_SEEK(R.string.gesture_action_fine_seek),
    RANDOM_NEXT(R.string.gesture_action_random_next),
    NONE(R.string.gesture_action_none);

    companion object {
        fun fromName(name: String?): GestureAction? = entries.firstOrNull { it.name == name }
    }
}
