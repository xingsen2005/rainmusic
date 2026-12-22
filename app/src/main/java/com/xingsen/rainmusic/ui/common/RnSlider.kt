package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.common.agsl.AgslPrograms
import com.xingsen.rainmusic.ui.common.agsl.agslBrushPass
import com.xingsen.rainmusic.ui.theme.LocalEffectLevel
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Size

/**
 * 统一的滑块视觉：8dp 全圆角轨道 + 白心推子 + 主色描边。
 *
 * 为什么不直接用 M3 `Slider`：它的推子是 **4dp 宽 × 44dp 高的竖条**，
 * 配 16dp 高轨道，在设置卡片的圆角语言里像"一把刀插在进度条上"。
 * 播放页则一直用的是自绘三层 Box，推子 10dp、轨道只有 4dp、`fraction = 0` 时
 * 推子还有一半被裁在轨道外——两处各丑各的，索性统一成一套。
 *
 * 轨道两端各内缩半个推子直径：这样 `fraction = 0` / `1` 时推子完整落在控件内，
 * 而不是被父布局切掉一半（旧播放页的典型首帧缺陷）。
 *
 * [dragging] 只影响视觉（轨道变粗、推子放大），手势由调用方决定：
 * 播放页需要"长按精细拖动"，设置页只要普通拖动，两者共用这套皮。
 */
@Composable
fun RnSliderTrack(
    fraction: Float,
    modifier: Modifier = Modifier,
    dragging: Boolean = false,
    enabled: Boolean = true,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    thumbFill: Color = MaterialTheme.colorScheme.surface,
    trackHeight: Dp = if (dragging) Size.seekTrackActive else Size.seekTrack,
    thumbSize: Dp = if (dragging) Size.seekThumbActive else Size.seekThumb,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    // 统一走 Motion：推子用带过冲的弹簧（按下放大要有回弹感），轨道用软弹簧（跟手、不抢戏）
    val animatedThumb by animateDpAsState(
        targetValue = thumbSize,
        animationSpec = Motion.spring(),
        label = "sliderThumb"
    )
    val animatedTrack by animateDpAsState(
        targetValue = trackHeight,
        animationSpec = Motion.softSpring(),
        label = "sliderTrack"
    )
    val density = LocalDensity.current
    val thumbPx = with(density) { animatedThumb.toPx() }
    val trackPx = with(density) { animatedTrack.toPx() }
    val strokePx = with(density) { 2.dp.toPx() }
    val shadowPx = with(density) { 1.5.dp.toPx() }

    val active = if (enabled) activeColor else inactiveColor
    val inactive = if (enabled) inactiveColor else inactiveColor.copy(alpha = 0.06f)

    // 已填充段的材质：API 33+ 且装饰动效开着时走 shader（一点纵向明暗，让 8dp 的轨道
    // 像一根有厚度的玻璃棒）；低版本 / 关档位 / 禁用态一律走原来的纯色。
    // 画刷每次绘制新建一个：`ShaderBrush` 按**创建时的尺寸**缓存 shader，复用同一个实例
    // 在尺寸不变时会跳过 `createShader`，颜色和明暗就改不动了。
    val sheenPass = remember { agslBrushPass(AgslPrograms.SliderFill) }?.takeIf { pass ->
        enabled && pass.available && LocalEffectLevel.current.decorative
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(Size.seekTouchHeight)
    ) {
        val centerY = size.height / 2f
        val startX = thumbPx / 2f
        val endX = size.width - thumbPx / 2f
        val usable = (endX - startX).coerceAtLeast(1f)
        val radius = CornerRadius(trackPx / 2f)

        // 未填充段
        drawRoundRect(
            color = inactive,
            topLeft = Offset(startX, centerY - trackPx / 2f),
            size = GeometrySize(usable, trackPx),
            cornerRadius = radius
        )
        // 已填充段
        if (clamped > 0f) {
            val fillSize = GeometrySize(usable * clamped, trackPx)
            val fillTopLeft = Offset(startX, centerY - trackPx / 2f)
            val brush = if (sheenPass != null) {
                // 尺寸显式给：createShader 收到的是画布尺寸，不是这个 8dp 的矩形
                sheenPass.brush(fillSize.width, fillSize.height) { shader ->
                    shader.setFloatUniform("uColor", active.red, active.green, active.blue, active.alpha)
                    // 拖动时轨道变粗、明暗跟着变强，读起来像被手指压亮了一块
                    shader.setFloatUniform("uSheen", if (dragging) 1f else 0.7f)
                }
            } else {
                null
            }
            if (brush != null) {
                // 画在 (0,0)：shader 只认矩形局部坐标，见 AgslBrushPass 的坐标说明
                translate(fillTopLeft.x, fillTopLeft.y) {
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset.Zero,
                        size = fillSize,
                        cornerRadius = radius
                    )
                }
            } else {
                drawRoundRect(
                    color = active,
                    topLeft = fillTopLeft,
                    size = fillSize,
                    cornerRadius = radius
                )
            }
        }
        val thumbX = startX + usable * clamped
        // 推子投影：白心在浅色底上会糊掉，靠这一圈非常淡的暗色把它托起来
        drawCircle(
            color = Color(0x1A000000),
            radius = thumbPx / 2f + shadowPx,
            center = Offset(thumbX, centerY + shadowPx * 0.5f)
        )
        drawCircle(
            color = thumbFill,
            radius = thumbPx / 2f,
            center = Offset(thumbX, centerY)
        )
        drawCircle(
            color = active,
            radius = thumbPx / 2f - strokePx / 2f,
            center = Offset(thumbX, centerY),
            style = Stroke(width = strokePx)
        )
    }
}

/**
 * 通用滑块：轨道视觉同 [RnSliderTrack]，外加拖动 / 点按手势。
 * 播放页不用它——那里要"长按精细拖动"，手势自己管，只借用轨道。
 */
@Composable
fun RnSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true
) {
    var dragging by remember { mutableStateOf(false) }
    var widthPx by remember { mutableIntStateOf(1) }
    val density = LocalDensity.current
    // 推子会随拖动放大，用放大后的半径做内缩，避免拖到最右时视觉与取值错位
    val thumbPx = with(density) { Size.seekThumbActive.toPx() }

    fun fractionAt(x: Float): Float {
        val start = thumbPx / 2f
        val usable = (widthPx - thumbPx).coerceAtLeast(1f)
        return ((x - start) / usable).coerceIn(0f, 1f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(Size.seekTouchHeight)
    ) {
        RnSliderTrack(
            fraction = value,
            dragging = dragging,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        onValueChange(fractionAt(offset.x))
                        onValueChangeFinished?.invoke()
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            dragging = false
                            onValueChangeFinished?.invoke()
                        },
                        onDragCancel = { dragging = false },
                        onHorizontalDrag = { change, _ ->
                            onValueChange(fractionAt(change.position.x))
                        }
                    )
                }
        )
    }
}
