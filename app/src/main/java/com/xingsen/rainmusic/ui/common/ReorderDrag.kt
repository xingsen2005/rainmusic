package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 拖拽重排的运行时状态（配合 `LazyColumn` 使用）。
 *
 * 关键点：**顺序是真实换位的**，不是靠画一个悬浮幽灵。每次位移越过相邻项的中线就
 * 立刻在数据里把两项对调，于是其余行会走 `animateItem` 平滑让位；被拖的那一项自己不参与
 * 位移动画，而是用 [dragOffset] 抵消掉"槽位跳了一格"的位移，看起来手指一直按着同一行。
 *
 * 为什么不维护"目标下标"再在松手时一次性换位：那样拖动过程中用户看不到结果，
 * 松手前完全不知道会落到哪。实时换位 + 松手弹簧归位，才是要的手感。
 */
@Stable
class ReorderState(
    private val listState: LazyListState,
    private val onMove: (from: Int, to: Int) -> Unit
) {

    /** 正在拖的行在列表里的下标；-1 = 没在拖 */
    var draggingIndex by mutableStateOf(-1)
        private set

    /** 被拖行相对自己槽位的手工位移（像素） */
    var dragOffset by mutableFloatStateOf(0f)
        private set

    /** 松手后正在弹回原位：这段时间不再接受换位判定 */
    var settling by mutableStateOf(false)
        private set

    val dragging: Boolean get() = draggingIndex >= 0

    /** 正在拖或正在归位——列表项据此决定要不要挂悬浮样式 */
    val active: Boolean get() = draggingIndex >= 0

    fun start(index: Int) {
        if (index < 0) return
        draggingIndex = index
        dragOffset = 0f
        settling = false
    }

    fun dragBy(delta: Float) {
        if (draggingIndex < 0 || settling) return
        dragOffset += delta
        syncSlot()
    }

    /**
     * 自动滚动用：列表整体滚动了 [consumed] 像素，被拖行的槽位跟着一起移，
     * 所以手工位移要反向补回来，否则手指不动、行却在屏幕上跑。
     */
    fun onScrolled(consumed: Float) {
        if (draggingIndex < 0 || settling || consumed == 0f) return
        dragOffset += consumed
        syncSlot()
    }

    /** 按当前位移重新判定应该落在哪一格；越过相邻项中线就换位 */
    fun syncSlot() {
        val current = draggingIndex
        if (current < 0) return
        val visible = listState.layoutInfo.visibleItemsInfo
        val me = visible.firstOrNull { it.index == current } ?: return
        val center = me.offset + me.size / 2f + dragOffset
        // 命中哪一行的纵向区间就换到哪一行——用实测尺寸，行高不一致也不会算错
        val target = visible.firstOrNull { center >= it.offset && center < it.offset + it.size }
            ?: return
        if (target.index == current) return
        val slotShift = (target.offset - me.offset).toFloat()
        onMove(current, target.index)
        draggingIndex = target.index
        // 槽位整体移了 slotShift，手工位移要抵消掉，视觉上手指没松开过
        dragOffset -= slotShift
    }

    /**
     * 松手：剩下的一点位移用弹簧归零，然后解除悬浮态。
     *
     * `settling` 一置真，UI 那边"浮起程度"（lift）也会同帧开始往 0 走，
     * 用的是同一个 [settleSpring]——位移与缩放必须一起收尾。
     * 旧版只动位移、等落位后才切回普通行，于是缩放还要再单独缩 160ms：
     * 观感上就是"先落到位置、又缩了一下"，用户报的"卡了一下"就是这个。
     */
    fun release(scope: CoroutineScope) {
        if (draggingIndex < 0) return
        val from = dragOffset
        settling = true
        scope.launch {
            if (from != 0f) {
                animate(
                    initialValue = from,
                    targetValue = 0f,
                    animationSpec = settleSpring()
                ) { value, _ -> dragOffset = value }
            }
            draggingIndex = -1
            dragOffset = 0f
            settling = false
        }
    }

    fun cancel() {
        draggingIndex = -1
        dragOffset = 0f
        settling = false
    }
}

/** 就地移动一项（[from] 之后整段平移一格），越界时静默忽略 */
fun <T> MutableList<T>.moveItem(from: Int, to: Int) {
    if (from == to || from !in indices || to !in indices) return
    val item = removeAt(from)
    add(to, item)
}

/**
 * 落位弹簧：位移与"缩小回落"共用同一条 spec。
 *
 * 阻尼比 0.85（不是 0.7）：0.7 会过冲约 4%，拖到一半松手时那一下回甩看着像顿住；
 * 0.85 收得干净，但仍不是 tween 那种"到点即停"。
 */
fun settleSpring(): SpringSpec<Float> = SpringSpec(dampingRatio = 0.85f, stiffness = 360f)
