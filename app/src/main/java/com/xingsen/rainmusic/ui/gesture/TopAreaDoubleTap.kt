package com.xingsen.rainmusic.ui.gesture

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import com.xingsen.rainmusic.data.gesture.GestureAction
import com.xingsen.rainmusic.data.gesture.GestureId

/**
 * 列表页顶部区域的双击手势，按用户绑定执行。
 *
 * 这里只处理「返回列表顶部」和「什么都不做」两种取值（[GestureId.availableActions] 已裁剪），
 * 所以不需要播放控制器参与。
 */
@Composable
fun Modifier.topAreaDoubleTap(onScrollTop: () -> Unit): Modifier {
    val action = LocalGestureBindings.current[GestureId.DOUBLE_TAP_TOP] ?: GestureAction.NONE
    return this.onDoubleTapTopArea {
        if (action == GestureAction.SCROLL_TOP) onScrollTop()
    }
}

/**
 * 顶部区域的「双击」识别。
 *
 * 为什么不用 `detectTapGestures(onDoubleTap = …)`：那个检测器会 consume 抬起事件，
 * 挂到列表顶部会连带吃掉搜索框、「默认列表」选择器、排序图标的点击（真机上表现为"点不动了"）。
 * 这里在 [PointerEventPass.Initial] 阶段只**观察**抬起事件、全程不消费，
 * 子节点照常收到点击，双击才额外触发一次滚动。
 *
 * 判定：两次抬起间隔 < 系统双击超时，且位移在 2 倍 touchSlop 内。
 */
fun Modifier.onDoubleTapTopArea(onDoubleTap: () -> Unit): Modifier = this.pointerInput(onDoubleTap) {
    val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
    val maxTravel = viewConfiguration.touchSlop * 2
    awaitPointerEventScope {
        var lastUpTime = 0L
        var lastUpPosition = Offset.Zero
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val up = event.changes.firstOrNull { it.changedToUpIgnoreConsumed() } ?: continue
            val gap = up.uptimeMillis - lastUpTime
            val moved = (up.position - lastUpPosition).getDistance()
            if (gap in 1..doubleTapTimeout && moved <= maxTravel) {
                lastUpTime = 0L
                onDoubleTap()
            } else {
                lastUpTime = up.uptimeMillis
                lastUpPosition = up.position
            }
        }
    }
}
