package com.xingsen.rainmusic.ui.common

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * 滚筒选择器：复刻「动效与界面标准」里的 MochiWheelPicker（mochi-compose 0.3.0，
 * ui/feice/mochi/picker/MochiWheelPicker.kt + WheelGeometry.kt），改成 Material3 版。
 *
 * 照搬的部分（这是「像 iOS」的关键，缺一条手感就散了）：
 * - 每项摆在半径 R 的圆柱上：θ = delta / R，屏幕位置 y = R·sinθ，越靠上下越扁越淡，
 *   转到背面（|θ| ≥ 90°）的不画；
 * - 拖动 1:1 跟手，松手按惯性衰减算落点，再吸附到最近一格（临界阻尼，不过冲）；
 * - 首末项外拉有橡皮筋，cyclic = true 时无限循环；
 * - 每滚过一格轻震一下；点上下的项直接滚过去；
 * - 停稳后才回调 onSelectedIndexChange，外部改 selectedIndex 用动画滚过去而不瞬跳。
 *
 * 改掉的部分：
 * - MochiTheme / MochiDefaults → 本项目的 Material3 配色与字阶；
 * - ImmutableList → List（本项目没引 kotlinx-collections-immutable）；
 * - MochiHaptics 的振动原语 → LocalHapticFeedback（系统触摸反馈，跟随系统的触感强度设置，
 *   也不需要 VIBRATE 权限）。
 */

/** 滚筒的颜色 */
@Immutable
data class WheelPickerColors(
    /** 文字 */
    val content: Color,
    /** 不可选的项（比如 2 月的 30、31 日） */
    val disabledContent: Color,
    /** 中间那条选中胶囊 */
    val selection: Color,
)

/** 滚筒的默认值 */
object WheelPickerDefaults {
    /** 每一格的高度 */
    val ItemHeight: Dp = 36.dp

    /** 可见的格数（奇数，中间一格是选中项） */
    const val VisibleCount: Int = 5

    /** 选中胶囊左右离滚筒边的距离 */
    val SelectionInset: Dp = 0.dp

    /** 数字与单位之间的间距 */
    val LabelGap: Dp = 8.dp

    /** 多列滚筒里列与列之间的间距 */
    val GroupGap: Dp = 56.dp

    /**
     * 默认颜色：文字取 onSurface，胶囊取 onSurface 的 12% 透明。
     *
     * 胶囊**不能**取 surfaceContainerHigh / surfaceVariant：本项目把它们映射成卡片白与页面底色，
     * 而弹层本体是玻璃（浅色主题下约 #F1F3F5），胶囊画上去和底色同色，整条带子直接隐形——
     * 真机上就是这样，选中行完全看不出来。
     * 用 onSurface 的低透明度做中性灰，明暗两套主题都能压住底色，又不抢蓝色主色的戏。
     */
    @Composable
    fun colors(
        content: Color = MaterialTheme.colorScheme.onSurface,
        disabledContent: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
        selection: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    ): WheelPickerColors = remember(content, disabledContent, selection) {
        WheelPickerColors(content, disabledContent, selection)
    }

    /** 滚筒文字：比标题小一号但字重相同（iOS 的 UIPickerView 用 21pt 左右） */
    @Composable
    fun textStyle(): TextStyle = MaterialTheme.typography.titleLarge.copy(
        fontSize = 21.sp,
        lineHeight = 26.sp,
        // 等宽数字：滚动时数字宽度不变，不会左右跳
        fontFeatureSettings = "tnum"
    )
}

/** 放在 [WheelPickerGroup] 里的滚筒不画自己的胶囊，由组统一画一条 */
private val LocalWheelGrouped = staticCompositionLocalOf { false }

/**
 * 通用滚筒选择器（iOS 的 UIPickerView 单列）：
 * - 每一项摆在圆柱上，越往上下越扁、越淡；中间一条胶囊标出选中项
 * - 拖动 1:1 跟手，松手按惯性滚动并吸附到最近一格；首末项外拉有橡皮筋（[cyclic] 时无限循环）
 * - 每滚过一格轻震一下（iOS 的 selection feedback）；点上下的项直接滚过去
 * - 停稳后才回调 [onSelectedIndexChange]；外部改了 [selectedIndex] 用动画滚过去，不瞬跳
 *
 * @param disabled 返回 true 的项变灰，仍可滚到（调用方在回调里把值改回合法项，滚筒会自己滚回去）
 * @param label 固定在选中行右边的单位（比如「小时」），不跟着滚。带 label 的列宽按内容自适应，
 *   不跟同组其它列等分——等分会把数字顶到列的右边，整组看着是偏的。
 * @param alignment 文字在列里的对齐
 */
@Composable
fun WheelPicker(
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cyclic: Boolean = false,
    visibleCount: Int = WheelPickerDefaults.VisibleCount,
    itemHeight: Dp = WheelPickerDefaults.ItemHeight,
    alignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    label: String? = null,
    disabled: (Int) -> Boolean = { false },
    colors: WheelPickerColors = WheelPickerDefaults.colors(),
    textStyle: TextStyle = WheelPickerDefaults.textStyle(),
) {
    val grouped = LocalWheelGrouped.current
    val contentSized = label != null
    val wheel: @Composable (Modifier, Alignment.Horizontal) -> Unit = { m, a ->
        WheelColumn(items, selectedIndex, onSelectedIndexChange, cyclic, visibleCount, itemHeight, a, disabled, colors, textStyle, m, contentSized)
    }
    val height = itemHeight * visibleCount
    Box(
        modifier
            .height(height)
            .then(if (grouped) Modifier else Modifier.drawSelection(colors.selection, itemHeight)),
    ) {
        if (label == null) {
            wheel(Modifier.fillMaxWidth(), alignment)
        } else {
            // 单位跟在数字右边，所以这一行按内容自适应宽度：数字占多少、单位占多少，整列就多宽。
            // 数字在滚筒里居中，单位紧贴数字——「00 时」是一个整体，不会被拉到列边。
            Row(verticalAlignment = Alignment.CenterVertically) {
                wheel(Modifier, Alignment.CenterHorizontally)
                Spacer(Modifier.width(WheelPickerDefaults.LabelGap))
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.content,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * 多列滚筒（iOS 的 UIPickerView 多列，时间 / 日期选择器就是这样拼的）：里面的 [WheelPicker] 共用一条选中胶囊。
 *
 * **各列按内容自适应宽度，整组在 [modifier] 给的范围内居中**，胶囊也只包住内容。
 * 所以组里的列**不要**再写 `Modifier.weight(1f)`——等分会让每列的数字都靠右，
 * 三列一组看上去就是往右偏的（真机上就是这样：左边空一大块，右边贴着边）。
 */
@Composable
fun WheelPickerGroup(
    modifier: Modifier = Modifier,
    itemHeight: Dp = WheelPickerDefaults.ItemHeight,
    colors: WheelPickerColors = WheelPickerDefaults.colors(),
    content: @Composable RowScope.() -> Unit,
) {
    // 外层占满给定宽度负责居中，中层按内容收紧并画胶囊，内层排三列
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.drawSelection(colors.selection, itemHeight), contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalWheelGrouped provides true) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(WheelPickerDefaults.GroupGap),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content
                )
            }
        }
    }
}

private fun Modifier.drawSelection(color: Color, itemHeight: Dp): Modifier = drawWithCache {
    val h = itemHeight.toPx()
    val inset = WheelPickerDefaults.SelectionInset.toPx()
    val rect = Rect(inset, (size.height - h) / 2f, size.width - inset, (size.height + h) / 2f)
    onDrawBehind {
        // 选中胶囊：整条圆角矩形，圆角取半高（= 胶囊）
        drawRoundRect(color, topLeft = Offset(rect.left, rect.top), size = Size(rect.width, rect.height), cornerRadius = CornerRadius(h / 2f, h / 2f))
    }
}

@Composable
private fun WheelColumn(
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    cyclic: Boolean,
    visibleCount: Int,
    itemHeight: Dp,
    alignment: Alignment.Horizontal,
    disabled: (Int) -> Boolean,
    colors: WheelPickerColors,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    contentSized: Boolean = false,
) {
    val density = LocalDensity.current
    val itemPx = with(density) { itemHeight.toPx() }
    val count = items.size
    val heightPx = itemPx * visibleCount
    val radius = WheelGeometry.radius(heightPx)
    val offset = remember { Animatable(WheelGeometry.offsetFor(selectedIndex.coerceAtLeast(0), 0f, itemPx, count, cyclic)) }
    var dragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = rememberWheelTick()
    val onChange by rememberUpdatedState(onSelectedIndexChange)
    val currentSelected by rememberUpdatedState(selectedIndex)
    val reduceMotion = LocalReduceMotion.current

    fun settledIndex(): Int {
        val c = WheelGeometry.centerIndex(offset.value, itemPx)
        return if (cyclic) WheelGeometry.wrap(c, count) else c.coerceIn(0, (count - 1).coerceAtLeast(0))
    }

    suspend fun settle(velocity: Float) {
        val decay = splineBasedDecay<Float>(density)
        val target = decay.calculateTargetValue(offset.value, velocity)
        val snapped = WheelGeometry.snap(target, itemPx, count, cyclic)
        // 吸附弹簧：临界阻尼，不过冲（iOS 滚筒停下时不回弹）。减动效档直接落位。
        val spec: FiniteAnimationSpec<Float> = if (reduceMotion) snap() else spring(dampingRatio = 1f, stiffness = SettleStiffness)
        offset.animateTo(snapped, spec, initialVelocity = velocity)
        val i = settledIndex()
        if (i != currentSelected) onChange(i)
    }

    // 每滚过一格轻震
    LaunchedEffect(itemPx) {
        snapshotFlow { WheelGeometry.centerIndex(offset.value, itemPx) }.drop(1).collect { haptics.tick() }
    }
    // 外部改了选中项：滚过去
    LaunchedEffect(selectedIndex, count, cyclic, itemPx) {
        if (dragging || count == 0) return@LaunchedEffect
        if (settledIndex() == selectedIndex && !offset.isRunning) return@LaunchedEffect
        val target = WheelGeometry.offsetFor(selectedIndex.coerceIn(0, count - 1), offset.value, itemPx, count, cyclic)
        val spec: FiniteAnimationSpec<Float> = if (reduceMotion) snap() else spring(dampingRatio = 1f, stiffness = SettleStiffness)
        offset.animateTo(target, spec)
    }

    val center by remember(itemPx) { derivedStateOf { WheelGeometry.centerIndex(offset.value, itemPx) } }
    val span = visibleCount / 2 + 2
    Box(
        modifier
            .height(itemHeight * visibleCount)
            .clipToBounds()
            .semantics { contentDescription = items.getOrNull(selectedIndex) ?: "" }
            .pointerInput(count, cyclic, itemPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val wasMoving = offset.isRunning
                    scope.launch { offset.stop() }
                    dragging = true
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var raw = offset.value
                    val max = WheelGeometry.maxOffset(count, itemPx)
                    fun apply(dy: Float) {
                        raw -= dy
                        val v = if (cyclic) raw else WheelGeometry.rubberBand(raw, 0f, max, heightPx / 2f)
                        scope.launch { offset.snapTo(v) }
                    }
                    val start = awaitVerticalTouchSlopOrCancellation(down.id) { ch, over ->
                        ch.consume()
                        apply(over)
                    }
                    if (start == null) {
                        dragging = false
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        val tapped = up != null && up.changedToUpIgnoreConsumed() && !up.isConsumed && !wasMoving
                        if (tapped) {
                            // 消费这次点按。弹层（AppSheet）的遮罩是**全屏 clickable**（点空白关闭），
                            // 点按不消费的话会被遮罩当成"点了空白"，滚筒一点整个弹层就关了——
                            // 拖动分支里有 consume() 所以拖动没事，只有点按会中招。
                            up?.consume()
                        }
                        scope.launch {
                            if (tapped) {
                                val d = WheelGeometry.tapDelta(down.position.y - size.height / 2f, radius, itemPx)
                                val c = WheelGeometry.centerIndex(offset.value, itemPx)
                                val target = c + d
                                val ok = cyclic || target in 0 until count
                                if (d != 0 && ok) {
                                    val spec: FiniteAnimationSpec<Float> = if (reduceMotion) snap() else spring(dampingRatio = 1f, stiffness = SettleStiffness)
                                    offset.animateTo(target * itemPx, spec)
                                }
                            }
                            settle(0f)
                        }
                        return@awaitEachGesture
                    }
                    verticalDrag(start.id) { ch ->
                        tracker.addPosition(ch.uptimeMillis, ch.position)
                        apply(ch.positionChange().y)
                        ch.consume()
                    }
                    dragging = false
                    val v = -tracker.calculateVelocity().y
                    scope.launch { settle(v) }
                }
            },
    ) {
        for (idx in center - span..center + span) {
            if (!cyclic && idx !in 0 until count) continue
            if (count == 0) break
            val item = WheelGeometry.wrap(idx, count)
            key(idx) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        // 带单位时这一列按内容收紧：数字居中、单位紧贴数字。
                        // 单列（label == null）时整列铺满，项也铺满，文字才可能靠左 / 靠右对齐。
                        .then(if (contentSized) Modifier else Modifier.fillMaxWidth())
                        .height(itemHeight)
                        .graphicsLayer {
                            val t = WheelGeometry.transform(idx * itemPx - offset.value, radius)
                            if (!t.visible) {
                                alpha = 0f
                            } else {
                                translationY = t.y
                                rotationX = t.rotationX
                                scaleX = t.scale
                                scaleY = t.scale
                                alpha = t.alpha
                                cameraDistance = 6f * density.density * 72f
                            }
                        }
                        .padding(horizontal = 2.dp),
                    contentAlignment = when (alignment) {
                        Alignment.Start -> Alignment.CenterStart
                        Alignment.End -> Alignment.CenterEnd
                        else -> Alignment.Center
                    },
                ) {
                    Text(
                        items[item],
                        style = textStyle,
                        color = if (disabled(item)) colors.disabledContent else colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }
}

/**
 * 滚过一格时的轻震。
 *
 * 用 Compose 的 [LocalHapticFeedback] 而不是直接调振动器：走系统触摸反馈通道，
 * 跟随系统的触感强度设置，也不需要 VIBRATE 权限。
 * 24ms 内只震一次——快划时不会连成一串嗡嗡。
 */
@Composable
private fun rememberWheelTick(): WheelTick {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) { WheelTick(haptic) }
}

private class WheelTick(private val haptic: androidx.compose.ui.hapticfeedback.HapticFeedback) {
    private var lastTickAt = 0L

    fun tick() {
        val now = SystemClock.uptimeMillis()
        if (now - lastTickAt < TickGapMillis) return
        lastTickAt = now
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

/** 吸附弹簧：临界阻尼，不过冲（iOS 滚筒停下时不回弹） */
private const val SettleStiffness = 180f

/** 连震的最小间隔 */
private const val TickGapMillis = 24L

/**
 * 滚筒的几何：滚动位置 `offset` 是「中间那格的序号 × 格高」（px），往上滚 offset 变大。
 * 每一项按离中心的弧长 delta 摆到半径为 R 的圆柱上：θ = delta / R，屏幕上的位置 y = R·sinθ，
 * 往外转得越多越扁、越淡。|θ| ≥ 90° 的项在圆柱背面，不画。
 */
private object WheelGeometry {
    /** offset 下居中的那一格（不取模） */
    fun centerIndex(offset: Float, itemPx: Float): Int = (offset / itemPx).roundToInt()

    /** 循环滚筒的序号取模到 0 until count */
    fun wrap(index: Int, count: Int): Int = if (count <= 0) 0 else ((index % count) + count) % count

    /** 非循环时可滚的范围 */
    fun maxOffset(count: Int, itemPx: Float): Float = ((count - 1).coerceAtLeast(0)) * itemPx

    /** 惯性落点吸附到最近一格；非循环时夹在首末项之间 */
    fun snap(target: Float, itemPx: Float, count: Int, cyclic: Boolean): Float {
        val i = (target / itemPx).roundToInt()
        val clamped = if (cyclic) i else i.coerceIn(0, (count - 1).coerceAtLeast(0))
        return clamped * itemPx
    }

    /**
     * 要选中 [index] 时滚到哪：非循环就是 index × 格高；循环时在等价位置里挑离 [current] 最近的，
     * 所以从 59 分到 0 分是往下滚一格，不是倒着转一圈。
     */
    fun offsetFor(index: Int, current: Float, itemPx: Float, count: Int, cyclic: Boolean): Float {
        if (!cyclic || count <= 0) return index * itemPx
        val c = centerIndex(current, itemPx)
        val base = c - wrap(c, count)
        var best = base + index
        for (k in -1..1) {
            val cand = base + k * count + index
            if (abs(cand - c) < abs(best - c)) best = cand
        }
        return best * itemPx
    }

    /** 拉过首末项时的橡皮筋：越界部分按 0.55 跟手并逐渐变硬 */
    fun rubberBand(raw: Float, min: Float, max: Float, extentPx: Float): Float = when {
        raw < min -> min - band(min - raw, extentPx)
        raw > max -> max + band(raw - max, extentPx)
        else -> raw
    }

    private fun band(over: Float, extent: Float): Float {
        if (extent <= 0f) return 0f
        val c = 0.55f
        return (1f - 1f / (over * c / extent + 1f)) * extent
    }

    /** 圆柱半径：让 ±90° 正好落在可见区上下边 */
    fun radius(visibleHeightPx: Float): Float = visibleHeightPx / 2f

    /** 一项的投影。[visible] 为 false 时在圆柱背面 */
    fun transform(deltaPx: Float, radiusPx: Float): WheelItemTransform {
        if (radiusPx <= 0f) return WheelItemTransform(0f, 0f, 0f, 0f, false)
        val theta = deltaPx / radiusPx
        if (abs(theta) >= HalfPi) return WheelItemTransform(0f, 0f, 0f, 0f, false)
        val c = cos(theta)
        return WheelItemTransform(
            y = radiusPx * sin(theta),
            rotationX = -(theta * 180.0 / PI).toFloat(),
            scale = 0.9f + 0.1f * c,
            alpha = (0.25f + 0.75f * c * c).coerceIn(0f, 1f),
            visible = true,
        )
    }

    /** 点在离中心 [yFromCenter] 处：往上 / 往下差几格（按投影反算回弧长） */
    fun tapDelta(yFromCenter: Float, radiusPx: Float, itemPx: Float): Int {
        if (radiusPx <= 0f || itemPx <= 0f) return 0
        val s = (yFromCenter / radiusPx).coerceIn(-0.999f, 0.999f)
        val arc = asin(s) * radiusPx
        return (arc / itemPx).roundToInt()
    }
}

private data class WheelItemTransform(val y: Float, val rotationX: Float, val scale: Float, val alpha: Float, val visible: Boolean)

/** 90° */
private const val HalfPi = (PI / 2.0).toFloat()
