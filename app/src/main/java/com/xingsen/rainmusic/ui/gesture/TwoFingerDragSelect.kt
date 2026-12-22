package com.xingsen.rainmusic.ui.gesture

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * 双指拖选（列表页）：双指按住 → 从按下那一行开始，刷过的行按**它自己的状态**翻转
 * （没选的变选中、已选的变取消，与方向无关）→ 列表跟着手指滚 → 松手结束。
 *
 * 为什么单指不行：列表上单指滑动就是滚动。双指是这个页面唯一还空着的输入通道。
 *
 * 为什么阈值取 touchSlop、而不是原来那套 48dp"下滑多少才算数"：
 * 这条手势的语义已经从"一次性触发一个动作"变成"一段连续的手势"，
 * 起手点必须就是手指按下的位置——等滑够 48dp 才起手，起点行就已经偏了。
 * 所以只要两指同时按住、整体位移超过系统滑距，就立刻锁定起点并 consume，
 * 之后每一次位移都上报给宿主（宿主负责滚动与区间选择）。
 *
 * 只在 [PointerEventPass.Initial] **观察**：正常滚动、点击、长按拖拽都照旧；
 * 一旦确认起手就 consume，否则列表会先跟着滚一段，选出来的区间起点就不对了。
 *
 * 两根手指一落下就立刻 consume（不等滑距），并把这件事通过 [onMultiTouchChange] 告诉宿主。
 * 原因很具体：「自定义」排序下行本身挂着长按拖拽，还挂着 `combinedClickable` 的涟漪，
 * 两指按住的那几十毫秒里行会先亮一圈按压反馈，接着又被打断——看着像是自己误触了。
 * consume 只能挡住"之后"的事件，已经亮起来的那圈涟漪要靠宿主拿 [onMultiTouchChange]
 * 主动发 `PressInteraction.Cancel` 收掉（见 `SongRow(pressSuppressed = …)`）。
 *
 * 坐标说明：调用方应当挂到**列表自身**的 modifier 上，这样 [onStart]/[onDrag] 收到的 y
 * 就是列表内容坐标，和 `visibleItemsInfo` 的 `offset` 同一套基准，不用再换算窗口坐标。
 */
@Composable
fun Modifier.twoFingerDragSelect(
    enabled: Boolean,
    onStart: (y: Float) -> Unit,
    onDrag: (y: Float, dy: Float) -> Unit,
    onEnd: () -> Unit,
    onMultiTouchChange: (Boolean) -> Unit = {}
): Modifier {
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    val multiTouch by rememberUpdatedState(onMultiTouchChange)
    return this.pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val slop = viewConfiguration.touchSlop
        awaitPointerEventScope {
            // NaN = 还没锁定起点（手指数不足或刚开始按）
            var anchorY = Float.NaN
            var lastY = Float.NaN
            var active = false
            var multi = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size < 2) {
                    // 手指不够两根就结束：两指里先抬起一根也算松手，
                    // 否则会留下一个"以为还在拖"的状态，下一次单指滚动也被吃掉
                    if (active) {
                        active = false
                        end()
                    }
                    if (multi) {
                        multi = false
                        multiTouch(false)
                    }
                    anchorY = Float.NaN
                    lastY = Float.NaN
                    continue
                }
                if (!multi) {
                    multi = true
                    multiTouch(true)
                }
                // 两指齐了就吃掉事件：子级（行的点击/长按拖拽）不该再收到这一段
                pressed.forEach { it.consume() }
                val y = pressed.sumOf { it.position.y.toDouble() }.toFloat() / pressed.size
                if (anchorY.isNaN()) {
                    anchorY = y
                    lastY = y
                    continue
                }
                if (!active) {
                    if (kotlin.math.abs(y - anchorY) < slop) continue
                    active = true
                    // 用"按下那一刻"的 y 当锚点，不是滑够滑距之后的 y
                    start(anchorY)
                    lastY = y
                    continue
                }
                val dy = y - lastY
                lastY = y
                if (dy == 0f) continue
                drag(y, dy)
            }
        }
    }
}
