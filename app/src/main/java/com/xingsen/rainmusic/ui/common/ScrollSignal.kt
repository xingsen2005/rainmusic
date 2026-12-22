package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.abs

/**
 * 全应用的滚动信号：**底栏读、列表写**，用来驱动「滚动压缩」与「高光随滚动增强」。
 *
 * 为什么是一个全局单例而不是 CompositionLocal：
 * 1. 写入方（列表页）与读取方（底栏）在 composable 树上**是兄弟关系**——底栏在
 *    `AppScaffold` 的 `AnimatedContent` 里，列表在它的 `content` 槽里，中间隔着页面转场，
 *    靠 Provider 下发就得把 Provider 提到 `AppScaffold` 之上，而那时还没有 `content`；
 * 2. 同一时刻只有一个主 Tab 可见，天然不存在"多列表同时写"的冲突；
 * 3. 它是**纯 UI 信号**（滚动方向与速度），不承载业务状态，不需要可测试性。
 *
 * 用 `mutableIntStateOf` / `mutableFloatStateOf` 而不是 `MutableStateFlow`：
 * 读方是 Compose，state 的失效通知比 Flow 收集少一层协程开销，且不会在重组之外触发。
 *
 * **写入必须节流**（见 [TrackScroll]）：底栏如果每帧收到一个新速度，就会每帧重组一次。
 */
object ScrollSignal {

    /** 内容移动方向：+1 = 内容上移（手指上滑、看后面的歌）／−1 = 内容下移／0 = 静止 */
    var direction by mutableIntStateOf(0)
        private set

    /** 滚动速度（dp/s，已取绝对值）。底栏把它映射到顶高光强度 */
    var speed by mutableFloatStateOf(0f)
        private set

    /** 是否正在滚动。滚动停止后底栏要等它变 false 才开始回落高光 */
    var scrolling by mutableStateOf(false)
        private set

    internal fun report(newDirection: Int, newSpeed: Float, isScrolling: Boolean) {
        // 速度量化到 100dp/s 一档：连续值会让底栏每帧重组，
        // 而"高光亮度"这种视觉量差 100dp/s 根本看不出来
        val quantized = (newSpeed / 100f).toInt() * 100f
        if (direction != newDirection) direction = newDirection
        if (speed != quantized) speed = quantized
        if (scrolling != isScrolling) scrolling = isScrolling
    }

    /** 切 Tab / 离开页面时清零，否则底栏会保留上一个页面的滚动方向 */
    fun reset() = report(0, 0f, false)
}

/**
 * 挂在列表页上，把 [LazyListState] 的滚动换算成 [ScrollSignal]。
 *
 * 为什么不用 `LazyListState.isScrollInProgress` + `lastScrolledForward`：
 * 后者是 `@ExperimentalFoundationApi`，而且**只给方向不给速度**——高光需要速度。
 * 这里用 `snapshotFlow` 观察「首个可见项索引 + 偏移」，两帧之差就是位移，
 * 再除以实测时间间隔得到 dp/s。时间用 `System.nanoTime()` 而不是假设 16ms：
 * 掉帧时按 16ms 算会把速度高估一倍，高光会突然爆亮。
 */
@Composable
fun TrackScroll(state: LazyListState) = TrackScrollSignal(
    state = state,
    positionOf = { it.firstVisibleItemIndex * 100_000 + it.firstVisibleItemScrollOffset },
    isScrollingOf = { it.isScrollInProgress },
    countOf = { it.layoutInfo.totalItemsCount }
)

/** 网格（专辑页）同款跟踪：位置口径换成首个可见项索引 + 偏移 */
@Composable
fun TrackScroll(state: LazyGridState) = TrackScrollSignal(
    state = state,
    positionOf = { it.firstVisibleItemIndex * 100_000 + it.firstVisibleItemScrollOffset },
    isScrollingOf = { it.isScrollInProgress },
    countOf = { it.layoutInfo.totalItemsCount }
)

/** 普通 verticalScroll 容器：位置就是 scrollState.value */
@Composable
fun TrackScroll(state: ScrollState) = TrackScrollSignal(
    state = state,
    positionOf = { it.value },
    isScrollingOf = { it.isScrollInProgress },
    countOf = { it.maxValue }
)

@Composable
private fun <T> TrackScrollSignal(
    state: T,
    positionOf: (T) -> Int,
    isScrollingOf: (T) -> Boolean,
    countOf: (T) -> Int
) {
    val density = LocalDensity.current
    LaunchedEffect(state, density) {
        var lastPos = positionOf(state)
        var lastAt = 0L
        snapshotFlow {
            Triple(
                positionOf(state),
                isScrollingOf(state),
                // 参与快照的第三个量：列表换内容（切 Tab、搜索过滤）时索引会跳变，
                // 用它把"内容变了"与"滚动"区分开
                countOf(state)
            )
        }.collect { (pos, isScrolling, _) ->
            val now = System.nanoTime()
            val deltaPx = (pos - lastPos).toFloat()
            val dt = if (lastAt == 0L) 0L else now - lastAt
            lastPos = pos
            lastAt = now
            if (!isScrolling) {
                ScrollSignal.report(0, 0f, false)
                return@collect
            }
            if (deltaPx == 0f || dt <= 0L) {
                // 手指按着但没动：保持"正在滚动"（压缩不回弹），速度归零
                ScrollSignal.report(ScrollSignal.direction, 0f, true)
                return@collect
            }
            val dpPerSec = with(density) { abs(deltaPx).toDp().value } / (dt / 1_000_000_000f)
            ScrollSignal.report(
                newDirection = if (deltaPx > 0) 1 else -1,
                newSpeed = dpPerSec.coerceAtMost(3000f),
                isScrolling = true
            )
        }
    }
}

/**
 * 自带 ScrollState 的 `verticalScroll` 修饰符：与 `rememberScrollState() + verticalScroll(state)`
 * 相同，同时把滚动状态上报给 [ScrollSignal]（底栏玻璃滚动降档）。
 *
 * 取代原先 `Modifier.verticalScroll(rememberScrollState())` 的简写：简写拿不到 state，
 * 就没法挂 [TrackScroll]。页面只需把 `verticalScroll(rememberScrollState())` 换成
 * `trackVerticalScroll()`。
 */
@Composable
fun Modifier.trackVerticalScroll(): Modifier {
    val state = rememberScrollState()
    TrackScroll(state)
    return this.then(Modifier.verticalScroll(state))
}
