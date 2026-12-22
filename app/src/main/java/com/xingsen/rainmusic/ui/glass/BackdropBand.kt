package com.xingsen.rainmusic.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * T-RND-01：底栏玻璃的「底端取样窗口」。
 *
 * ### 它到底做了什么（以及**没有**做什么）
 *
 * 这一轮核验纠正了上一版注释的三处不实描述，在此写明真实作用，避免后面再被当成"取样范围已被裁窄"：
 *
 * 1. **没有**把整页离屏录制变小。`AppScaffold` 上的 `mochiLayerBackdrop` 仍然把整个内容子树
 *    录进一张全屏层——真实折射必须能看到玻璃身后的内容，那一片像素本来就得画一遍。
 * 2. **没有**把每块玻璃的取样层从整屏缩成一条。取样层的高度由
 *    `LiquidNode.kt` 里的 `max(hy0 - margin, min(bounds.top, hy0))` 决定，
 *    也就是「形状外包框 ± `recipe.sampleReach()`」，再被 `bounds` 收紧：
 *    - 不给 band 时 `bounds` = 整窗，`originY = hy0 - margin`；
 *    - 给 band 时 `bounds.top` = 玻璃上沿 − [BackdropBandPad]（64dp），
 *      而 `margin`（取样半径）通常只有 20–40dp，于是 `max(hy0 - margin, bounds.top)` 仍取
 *      `hy0 - margin`——**band 在这里是空操作**（只有 pad 小于取样半径时才会收窄）。
 *
 * ### 那它为什么还有用
 *
 * 它提供的是**判据**而不是范围：`LiquidNode` 把 `band` 矩形 + 玻璃位置合成 `bandKey`，
 * 和上一帧比；key 没变且级数够用，就跳过 `l0.record`（不重放显示列表，只靠录好的
 * display list 对来源节点的引用跟着来源更新）。滚动时内容每帧都变、玻璃本身不动，
 * 这个 key 恒定，于是底栏玻璃在滚动中不再每帧重放一次取样录制。
 *
 * 之前没有这条判据时 `keepSampling` 只在 `LiquidFrame.hold`（开合扫过范围）非空时成立，
 * 底栏这种常驻玻璃就没有任何"不重录"的机会。
 *
 * 窗口由 `AppScaffold` 的内容节点量出（[trackBackdropBand]）：内容节点在**窗口坐标**里的
 * 矩形 + 底栏自报的上沿（[reportBackdropTop]）减去余量 [BackdropBandPad]。
 *
 * ### 坐标系
 *
 * 全部用**窗口坐标**（`positionInWindow`）：`LiquidNode` 的 `position` 也是窗口坐标，
 * 两边必须同源。上一版这里用 `positionInRoot`，靠 `enableEdgeToEdge()` 让 root 与 window
 * 原点重合才碰巧成立；换成窗口坐标后，即使将来关掉 edge-to-edge 也不会错位。
 */
@Stable
internal class BackdropBandState {

    /** 底栏玻璃自报的「采样上沿」（窗口坐标 y）；无穷大 = 还没有报过（按内容节点上沿取） */
    var topInWindow by mutableFloatStateOf(Float.POSITIVE_INFINITY)

    /** 量测后算出的取样窗口（窗口坐标）：横向整宽，纵向 = 玻璃顶 − 余量 .. 底边 */
    var band by mutableStateOf(Rect.Zero)

    /** 窗口是否可用（量到了且有效） */
    val narrow: Boolean get() = band.width >= 1f && band.height >= 1f

    private var padPx: Float = Float.NaN
    private var lastCoords: LayoutCoordinates? = null

    internal fun onPositioned(coords: LayoutCoordinates, pad: Float) {
        padPx = pad
        lastCoords = coords
        measure(coords)
    }

    /** 底栏上沿变了：用上次的坐标按新上沿重算 */
    internal fun refresh() {
        val c = lastCoords ?: return
        if (c.isAttached) measure(c)
    }

    private fun measure(coords: LayoutCoordinates) {
        if (!coords.isAttached || padPx.isNaN()) return
        val origin = coords.positionInWindow()
        val w = coords.size.width.toFloat()
        val h = coords.size.height.toFloat()
        if (w < 1f || h < 1f) return
        val bottom = origin.y + h
        val top = if (topInWindow == Float.POSITIVE_INFINITY) {
            origin.y
        } else {
            (topInWindow - padPx).coerceIn(origin.y, bottom - 1f)
        }
        val next = Rect(origin.x, top, w, bottom - top)
        if (band != next) band = next
    }
}

@Composable
internal fun rememberBackdropBandState(): BackdropBandState = remember { BackdropBandState() }

/** 取样窗口在底栏自报位置之上再多取的余量：胶囊按下外扩 + 放大 + 模糊金字塔 */
internal val BackdropBandPad: Dp = 64.dp

/**
 * 底端窗口取景开关。
 *
 * **仅供排查用**（release 恒为 `true`）：关掉等于退回"没有 band 判据"的老路径——
 * 观感不变，只是底栏玻璃在滚动中每帧都要重放一次取样录制。它不是用户可见设置，
 * 所以没有设置项入口；不要把它接成一个"效果开关"，那会变成"关掉真实感"的口子。
 */
internal object GlassRenderFlags {
    @Volatile
    var backdropBandEnabled: Boolean = true
}

/** 底栏玻璃把自己的「采样上沿」报给骨架里的窗口（窗口坐标 y） */
internal fun Modifier.reportBackdropTop(band: BackdropBandState): Modifier =
    onGloballyPositioned { coords ->
        if (!coords.isAttached) return@onGloballyPositioned
        val top = coords.positionInWindow().y
        if (top < band.topInWindow) {
            band.topInWindow = top
            band.refresh()
        }
    }

/**
 * `AppScaffold` 的内容录制节点上：在**每次全局定位**时量窗口（不只布局变时），
 * 底栏上沿变化 / 滚动带动位置变化都会重新定位。
 */
internal fun Modifier.trackBackdropBand(state: BackdropBandState, padPx: () -> Float): Modifier =
    this then TrackBackdropBandElement(state, padPx)

private data class TrackBackdropBandElement(
    val state: BackdropBandState,
    val pad: () -> Float
) : ModifierNodeElement<TrackBackdropBandNode>() {
    override fun create(): TrackBackdropBandNode = TrackBackdropBandNode(state, pad)
    override fun update(node: TrackBackdropBandNode) {
        if (node.state == state && node.pad == pad) return
        node.state = state
        node.pad = pad
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "trackBackdropBand"
    }
}

private class TrackBackdropBandNode(
    var state: BackdropBandState,
    var pad: () -> Float
) : Modifier.Node(), GlobalPositionAwareModifierNode {
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        state.onPositioned(coordinates, pad())
    }
}
