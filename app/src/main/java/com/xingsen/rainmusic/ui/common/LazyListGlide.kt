package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil

/**
 * 远距离跳转：先瞬时对齐到目标附近，再只跑**一段** `animateScrollToItem`。
 *
 * Compose 的 `animateScrollToItem` 针对几百行的距离是"多段滑动 + 中途 `snapToItem` 传送"
 * （常量见 foundation 的 `LazyLayoutScrollScopeKt`：每段最多 2500dp、滑到 1500dp 就换段，
 * `loops >= 2` 且距离超过 100 行时直接瞬移 100 行）。用户看到的就是"滑两下——画面跳一下——再滑几下"。
 *
 * 这里在动画开始前先把列表瞬时对齐到"距离目标一段以内"的位置，剩余距离 < 2500dp，
 * 因此只会有最后那一段连续滑动，不会触发中途传送。滑到终点的曲线、时长、速度感与原先
 * 最后一段完全一致；变化的只是瞬移从"动画中途"移到了"动画开始前"。
 *
 * @param target 目标行下标（越界会被夹到有效范围）
 * @param density 用来把 2500dp 换算成 px；从 `LocalDensity.current` 传入
 */
suspend fun LazyListState.glideToItem(target: Int, density: Density) {
    if (target < 0) return
    val total = layoutInfo.totalItemsCount
    if (total <= 0) {
        scrollToItem(target.coerceAtLeast(0))
        return
    }
    val dest = target.coerceIn(0, total - 1)
    val rowPx = layoutInfo.visibleItemsInfo.firstOrNull()?.size?.toFloat() ?: 0f
    if (rowPx <= 0f) {
        // 还没量过任何行（首帧/空列表）：交给原实现，至少能到位
        animateScrollToItem(dest)
        return
    }
    // 一段最多滑 2500dp；取整后再留一点余量，保证剩余距离确实在一段之内
    val rowsPerLeg = ceil(with(density) { 2500.dp.toPx() } / rowPx).toInt().coerceAtLeast(1)
    val delta = dest - firstVisibleItemIndex
    if (abs(delta) > 2 * rowsPerLeg) {
        val aligned = if (delta > 0) dest - rowsPerLeg else dest + rowsPerLeg
        scrollToItem(aligned.coerceIn(0, total - 1))
    }
    animateScrollToItem(dest)
}

/** 专辑网格同款：先对齐再单段滑动（网格一行两张，调用方传的是**行**下标） */
suspend fun LazyGridState.glideToItem(target: Int, density: Density) {
    if (target < 0) return
    val total = layoutInfo.totalItemsCount
    if (total <= 0) {
        scrollToItem(target.coerceAtLeast(0))
        return
    }
    val dest = target.coerceIn(0, total - 1)
    val rowPx = layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height?.toFloat() ?: 0f
    if (rowPx <= 0f) {
        animateScrollToItem(dest)
        return
    }
    val rowsPerLeg = ceil(with(density) { 2500.dp.toPx() } / rowPx).toInt().coerceAtLeast(1)
    val delta = dest - firstVisibleItemIndex
    if (abs(delta) > 2 * rowsPerLeg) {
        val aligned = if (delta > 0) dest - rowsPerLeg else dest + rowsPerLeg
        scrollToItem(aligned.coerceIn(0, total - 1))
    }
    animateScrollToItem(dest)
}
