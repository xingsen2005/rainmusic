package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.common.agsl.AgslBrushPass
import com.xingsen.rainmusic.ui.common.agsl.AgslPrograms
import com.xingsen.rainmusic.ui.common.agsl.agslBrushPass
import com.xingsen.rainmusic.ui.theme.LocalEffectLevel
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Size
import kotlin.math.roundToInt

/**
 * **离散**滑块：只有 [count] 个落点，不允许无级调节。
 *
 * 为什么不用 [RnSlider] + 取整：
 * 1. 连续滑块的推子会跟着手指走到任意位置，"看起来是连续的、实际只落 5 档"，
 *    用户会以为没对准，反复拨；
 * 2. 这里必须让推子**自己吸到落点**，并在画面上明确"只有这几格"。
 *
 * 几何按原型（高级材质.png）1:1 量过（原型 2px = 1dp）：
 * - 轨道高 20dp 的全圆角胶囊，未填充 `onSurface` 12%（与 [RnSliderTrack] 同一档灰）；
 * - 已填充段是**圆帽停在推子中心 + 半个轨道高**处，不是停在推子边缘——
 *   原型里白色圆点左右两侧都还有一段蓝色（左侧明显、右侧约 10dp），量出来正好是半径；
 * - 推子是一颗 12dp 的白色圆点，**整个落在轨道内部**（不是压在外面的大圆），
 *   所以两端落点要内缩半个轨道高，否则首尾两格的点会被胶囊的圆角切掉。
 *
 * 拖动时推子不放大——原型的胶囊已经够厚，再放大就盖住档位标签的对位感。
 * 但拖动中轨道改成"跟游标"（用 [dragFraction] 而不是吸附值），松手才弹回落点：
 * 手指在 1、2 之间时推子停在那儿，不会一顿一顿地跳格。
 *
 * 触摸区是 48dp（`Size.seekTouchHeight`）：Canvas 铺满 48dp，轨道只画中间 20dp——
 * 原先触摸区只有 20dp，点在轨道上下缘会完全没反应。
 */
@Composable
fun StepSlider(
    index: Int,
    count: Int,
    onIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    require(count >= 2) { "StepSlider 至少要 2 档" }
    val safeIndex = index.coerceIn(0, count - 1)
    val steps = (count - 1).toFloat()

    // 只存"手指现在在哪一档"，吸附动画交给下面的 animateFloatAsState：
    // 直接写死 fraction 会让推子在档位间硬跳。
    var dragFraction by remember { mutableFloatStateOf(safeIndex / steps) }
    var dragging by remember { mutableStateOf(false) }
    var widthPx by remember { mutableIntStateOf(1) }
    // 旁听用的"最后一次指针 x"，含抬手那一帧（见下方 onDragEnd 的说明）
    var pointerX by remember { mutableFloatStateOf(0f) }
    // 推子当前展示的档位：上报后立刻生效，不等 DataStore 回灌，否则松手瞬间会先弹回旧档再跳新档
    var shownIndex by remember { mutableIntStateOf(safeIndex) }
    LaunchedEffect(safeIndex) { shownIndex = safeIndex }

    // **pointerInput 块只在 key 变化时重建，闭包会锁死创建那一刻的旧值**：
    // 曾经把 safeIndex 写进闭包做"同一档不重复上报"的去重，结果拖到第 4 档时
    // next == 旧值 4 被判成"没变化"跳过 → 松手停在「较多」。这里全部走 rememberUpdatedState。
    val currentIndex by rememberUpdatedState(safeIndex)
    val currentOnIndexChange by rememberUpdatedState(onIndexChange)

    val density = LocalDensity.current

    // 推子整颗在轨道内 → 首尾各内缩半个轨道高
    val insetPx = with(density) { StepTrackHeight.toPx() / 2f }
    val trackHeightPx = with(density) { StepTrackHeight.toPx() }
    fun fractionAt(x: Float): Float {
        val usable = (widthPx - insetPx * 2f).coerceAtLeast(1f)
        return ((x - insetPx) / usable).coerceIn(0f, 1f)
    }

    fun indexAt(x: Float): Int = (fractionAt(x) * steps).roundToInt().coerceIn(0, count - 1)

    val target = if (dragging) dragFraction else shownIndex / steps
    val animatedFraction by animateFloatAsState(
        targetValue = target,
        animationSpec = Motion.softSpring(),
        label = "stepSliderFraction"
    )
    // Canvas 的绘制 lambda 不是 @Composable 上下文，这两个颜色必须先取出来
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)

    // 已填充段的材质，与 [RnSliderTrack] 同一套：API 33+ 且装饰动效开着才挂，否则纯色
    val sheenPass = remember { agslBrushPass(AgslPrograms.SliderFill) }?.takeIf { pass ->
        enabled && pass.available && LocalEffectLevel.current.decorative
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            // 触摸区 = 48dp（轨道只画中间 20dp）：原先只有 20dp，点在轨道上下缘没反应
            .height(Size.seekTouchHeight)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            // 只旁听、不消费：给拖动判定补一份"抬手落在哪"。
            // detectHorizontalDragGestures 的 onDragEnd 不带坐标，最后那次 move 之后
            // 手指还能再走一百多像素，只靠 move 判定必然少一档。
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.pressed }
                            ?: event.changes.firstOrNull()
                        change?.let { pointerX = it.position.x }
                    }
                }
            }
            .pointerInput(enabled, count) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val next = indexAt(offset.x)
                    shownIndex = next
                    currentOnIndexChange(next)
                }
            }
            .pointerInput(enabled, count) {
                if (!enabled) return@pointerInput
                // 本次手势内已上报的档位（每次起手重置），不能用闭包里的 safeIndex
                var reported = currentIndex
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        pointerX = offset.x
                        reported = currentIndex
                        dragFraction = fractionAt(offset.x)
                        val next = indexAt(offset.x)
                        if (next != reported) {
                            reported = next
                            shownIndex = next
                            currentOnIndexChange(next)
                        }
                    },
                    onDragEnd = {
                        // 抬手位置说了算，再吸一次
                        val fraction = fractionAt(pointerX)
                        dragging = false
                        dragFraction = fraction
                        val next = (fraction * steps).roundToInt().coerceIn(0, count - 1)
                        shownIndex = next
                        if (next != reported) {
                            reported = next
                            currentOnIndexChange(next)
                        }
                    },
                    onDragCancel = { dragging = false },
                    onHorizontalDrag = { change, _ ->
                        // 按"最近落点"实时上报：只有真的换档才写一次设置，
                        // 否则一次拖动会写上百次 DataStore
                        pointerX = change.position.x
                        val fraction = fractionAt(change.position.x)
                        dragFraction = fraction
                        val next = (fraction * steps).roundToInt().coerceIn(0, count - 1)
                        if (next != reported) {
                            reported = next
                            shownIndex = next
                            currentOnIndexChange(next)
                        }
                    }
                )
            }
    ) {
        drawStepTrack(
            fraction = animatedFraction,
            activeColor = activeColor,
            inactiveColor = inactiveColor,
            trackHeight = trackHeightPx,
            sheenPass = sheenPass
        )
    }
}

/** 轨道高度：原型 40px / 2 = 20dp */
private val StepTrackHeight = 20.dp

/** 推子直径：原型 24px / 2 = 12dp */
private val StepKnobSize = 12.dp

/**
 * 画轨道 + 填充 + 推子。抽成 `DrawScope` 扩展是为了让 [StepSlider] 的 Canvas 里只剩一行调用，
 * 也方便让"演示卡片"之类的地方复用同一套几何。
 *
 * @param sheenPass 非空时已填充段改走 AGSL 画刷（纵向受光）；null 走原来的纯色。
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStepTrack(
    fraction: Float,
    activeColor: Color,
    inactiveColor: Color,
    trackHeight: Float,
    sheenPass: AgslBrushPass? = null
) {
    val r = trackHeight / 2f
    val knobRadius = (StepKnobSize.toPx() / 2f).coerceAtMost(r - 1f)
    val centerY = size.height / 2f
    // 首尾内缩一个半径：推子整颗留在胶囊里
    val startX = r
    val usable = (size.width - r * 2f).coerceAtLeast(1f)
    val clamped = fraction.coerceIn(0f, 1f)
    val knobX = startX + usable * clamped
    val radius = CornerRadius(r)

    // 未填充段（整条）
    drawRoundRect(
        color = inactiveColor,
        topLeft = Offset(0f, centerY - r),
        size = GeometrySize(size.width, trackHeight),
        cornerRadius = radius
    )
    // 已填充段：圆帽中心落在推子上，右端再伸出 r —— 与原型量出来的形状一致
    val fillWidth = (knobX + r).coerceAtMost(size.width)
    val fillTopLeft = Offset(0f, centerY - r)
    val fillSize = GeometrySize(fillWidth, trackHeight)
    val brush = sheenPass?.brush(fillSize.width, fillSize.height) { shader ->
        shader.setFloatUniform("uColor", activeColor.red, activeColor.green, activeColor.blue, activeColor.alpha)
        // 20dp 的胶囊比播放页那根 8dp 轨道厚，明暗可以给足一点，但不超过 1（正负相加会失真）
        shader.setFloatUniform("uSheen", 0.55f)
    }
    if (brush != null) {
        // 画在 (0,0)：shader 只认矩形局部坐标，见 AgslBrushPass 的坐标说明
        translate(fillTopLeft.x, fillTopLeft.y) {
            drawRoundRect(brush = brush, topLeft = Offset.Zero, size = fillSize, cornerRadius = radius)
        }
    } else {
        drawRoundRect(color = activeColor, topLeft = fillTopLeft, size = fillSize, cornerRadius = radius)
    }
    // 推子：白色实心，压在填充之上
    drawCircle(
        color = Color.White,
        radius = knobRadius,
        center = Offset(knobX, centerY)
    )
}

/**
 * 档位标签行：每个标签**中心对准自己的落点**，两端被夹在 [inset] 之内。
 *
 * 为什么不用 `Row(SpaceBetween)`：5 个标签宽度不同（"均衡"两个字、"较多"两个字、
 * 英文 "Balanced" 却很长），等分排布会让中间几个标签明显偏离落点，
 * 用户看着滑块停在"均衡"上、标签却在偏左，会以为选错了。
 */
@Composable
fun StepSliderLabels(
    labels: List<String>,
    inset: Dp = StepTrackHeight / 2,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val insetPx = with(density) { inset.toPx() }
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            labels.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    ) { measurables, constraints ->
        val placeables = measurables.map {
            // 标签不允许被拉伸，也不允许溢出：宽高都给松约束
            it.measure(constraints.copy(minWidth = 0, minHeight = 0))
        }
        val width = constraints.maxWidth
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            val usable = (width - insetPx * 2f).coerceAtLeast(1f)
            val count = placeables.size
            placeables.forEachIndexed { i, placeable ->
                val center = insetPx + usable * (i.toFloat() / (count - 1).toFloat())
                val x = (center - placeable.width / 2f).roundToInt()
                    .coerceIn(0, (width - placeable.width).coerceAtLeast(0))
                placeable.place(x, 0)
            }
        }
    }
}
