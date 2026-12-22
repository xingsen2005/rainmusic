package com.xingsen.rainmusic.ui.gesture

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.xingsen.rainmusic.data.gesture.GestureAction
import com.xingsen.rainmusic.data.gesture.GestureId
import com.xingsen.rainmusic.playback.PlaybackController

/**
 * 全局手势绑定表。
 *
 * 用 CompositionLocal 而不是逐层传参：手势配置是应用级只读快照，播放页与三个列表页都要读，
 * 逐个加参数会把 `SongListScreen(…, gestures)` 这类噪音扩散到每个签名里。
 * 用 `staticCompositionLocalOf` 是因为它几乎不变（用户改了设置才会变），
 * 变更时整体重组一次即可，不必为读取追踪付出开销。
 */
val LocalGestureBindings = staticCompositionLocalOf { GestureId.defaults() }

/** 读取某手势当前绑定的动作；未配置时视为「什么都不做」 */
@Composable
fun gestureActionOf(id: GestureId): GestureAction =
    LocalGestureBindings.current[id] ?: GestureAction.NONE

/**
 * 执行手势动作。播放类动作由 [controller] 完成；
 * 「显示歌词」「返回列表顶部」依赖具体页面的能力，由调用方通过回调注入，缺省时自然不生效。
 *
 * [direction] 只对 [GestureAction.FAST_SKIP] 有意义：-1 往前翻，+1 往后翻。
 */
fun runGestureAction(
    action: GestureAction,
    controller: PlaybackController,
    direction: Int = 0,
    onShowLyrics: (() -> Unit)? = null,
    onScrollTop: (() -> Unit)? = null,
    onMuted: (Boolean) -> Unit = {}
) {
    when (action) {
        GestureAction.PREVIOUS -> controller.previous()
        GestureAction.NEXT -> controller.next()
        GestureAction.TOGGLE_PLAY -> controller.togglePlayPause()
        GestureAction.MUTE -> onMuted(controller.toggleMute())
        GestureAction.SHOW_LYRICS -> onShowLyrics?.invoke()
        GestureAction.FAST_SKIP -> skipOne(controller, direction)
        GestureAction.SCROLL_TOP -> onScrollTop?.invoke()
        // 精细拖动由进度条自身实现（需要按下点与相对位移），这里不重复处理
        GestureAction.FINE_SEEK -> Unit
        GestureAction.RANDOM_NEXT -> controller.playRandomNext()
        // 多选只有列表页有这个能力，由列表页自己监听手势并处理，这里不重复执行
        GestureAction.MULTI_SELECT -> Unit
        GestureAction.NONE -> Unit
    }
}

/** 单次切歌，方向由手势决定 */
fun skipOne(controller: PlaybackController, direction: Int) {
    if (direction < 0) controller.previous() else controller.next()
}
