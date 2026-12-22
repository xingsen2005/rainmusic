package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Motion

/**
 * 开关（M3 外观，自绘）+ 滑块横向拉伸。
 *
 * 为什么不用 M3 `Switch`：滑块的宽度是它内部 `Canvas` 里的常量，
 * 没有 shape/size 插槽可以接"移动过程中拉长 1.35 倍"这条动画。
 * 换自绘只丢了 M3 的按下状态层（state layer）与拇指上的图标槽——这两样本项目都没用到。
 *
 * 拉伸的节奏是两段的：
 * 1. 起点 → 终点这一段跟随滑块位移，**边跑边拉长**（90ms 到 1.35 倍）。
 *    位移本身是弹簧（刚度 200 / 阻尼 14 → 阻尼比 ≈ 0.495，会轻微过冲），
 *    过冲期间看着就是"甩过去再被拽回来"。
 * 2. 位移落定后，拉伸量用同一条弹簧收回到 0。收的时候带着过冲，
 *    滑块会先略窄一点再回正——这一下是"弹性"的来源，用 tween 收就没有了。
 *
 * 尺寸取 M3 规范：轨道 52×32、滑块 未选 16 / 已选 24，中心 16dp ↔ 36dp。
 * 拉伸用 `drawRoundRect(corner = 高/2)` 而不是画椭圆：椭圆拉伸会变成"鸭蛋"，
 * 只有两端保持半圆才是胶囊。
 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: AppSwitchColors = AppSwitchDefaults.colors()
) {
    val reduce = LocalReduceMotion.current
    val position = remember { Animatable(if (checked) 1f else 0f) }
    var moving by remember { mutableStateOf(false) }

    LaunchedEffect(checked) {
        if (reduce) {
            position.snapTo(if (checked) 1f else 0f)
            moving = false
        } else {
            moving = true
            position.animateTo(
                targetValue = if (checked) 1f else 0f,
                animationSpec = thumbSpring()
            )
            moving = false
        }
    }

    // 拉伸量单独一条：move 期间快速拉起来，落定后弹簧收回
    val stretch by animateFloatAsState(
        targetValue = if (moving) 1f else 0f,
        animationSpec = if (moving || reduce) {
            // 走 token：拉伸起步的 90ms 也要按「高级视觉动效」的档位缩放
            Motion.scaled<Float>(durationMillis = 90)
        } else {
            retractSpring()
        },
        label = "switchStretch"
    )

    val trackColor = lerpColor(colors.uncheckedTrack, colors.checkedTrack, position.value)
    val thumbColor = lerpColor(colors.uncheckedThumb, colors.checkedThumb, position.value)

    Canvas(
        modifier = modifier
            .size(width = TrackWidth, height = TrackHeight)
            .then(
                if (enabled && onCheckedChange != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onCheckedChange(!checked) }
                    )
                } else {
                    Modifier
                }
            )
    ) {
        val h = size.height
        val radius = h / 2f

        drawRoundRect(
            color = trackColor,
            size = Size(size.width, h),
            cornerRadius = CornerRadius(radius, radius)
        )
        // 未选中态：本项目 surfaceContainerHighest 与 surface 同为卡片白，
        // 纯填充的轨道在白底卡片上完全看不见，得靠这圈描边立起来
        if (position.value < 1f) {
            drawRoundRect(
                color = colors.uncheckedTrackBorder.copy(alpha = colors.uncheckedTrackBorder.alpha * (1f - position.value)),
                size = Size(size.width, h),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = 2.dp.toPx())
            )
        }

        val thumbSize = lerp(UncheckedThumb, CheckedThumb, position.value)
        val centerX = lerp(UncheckedCenterX, CheckedCenterX, position.value).toPx()
        val thumbH = thumbSize.toPx()
        // 拉伸以滑块中心为基准，横向放大：1 + 0.35 * stretch
        val thumbW = thumbH * (1f + 0.35f * stretch)
        val r = thumbH / 2f
        drawRoundRect(
            color = thumbColor,
            topLeft = Offset(centerX - thumbW / 2f, (h - thumbH) / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(r, r)
        )
    }
}

/**
 * 滑块位移与拉伸回收共用的弹簧。
 * 需求给的是"刚度 200 / 阻尼 14"，Compose 要的是**阻尼比**：
 * ζ = c / (2√(k·m)) = 14 / (2√200) ≈ 0.495，m = 1。
 */
private fun thumbSpring(): SpringSpec<Float> =
    SpringSpec(dampingRatio = 0.495f, stiffness = 200f)

/**
 * 拉伸收回专用弹簧：比位移那条**紧得多**。
 *
 * 位移那条（200 / ζ≈0.5）按 1% 判据要 ~650ms 才收尾，位移走完再让拉伸用同一条收，
 * 总时长接近 0.8 秒——平时看不明显，连着点两下就显得"卡在收尾"。
 * 收回本来就是"把多出来的那点宽度还回去"，不需要跟位移同频：
 * 刚度 1200 / 阻尼比 0.8（ω≈34.6，ζω≈27.7）→ ~170ms 收完，仍留一点点回弹。
 */
private fun retractSpring(): SpringSpec<Float> =
    SpringSpec(dampingRatio = 0.8f, stiffness = 1200f)

private fun lerpColor(start: Color, stop: Color, fraction: Float): Color =
    androidx.compose.ui.graphics.lerp(start, stop, fraction)

data class AppSwitchColors(
    val checkedThumb: Color,
    val checkedTrack: Color,
    val uncheckedThumb: Color,
    val uncheckedTrack: Color,
    val uncheckedTrackBorder: Color
)

object AppSwitchDefaults {
    @Composable
    fun colors(): AppSwitchColors = AppSwitchColors(
        checkedThumb = MaterialTheme.colorScheme.onPrimary,
        checkedTrack = MaterialTheme.colorScheme.primary,
        uncheckedThumb = MaterialTheme.colorScheme.outline,
        uncheckedTrack = MaterialTheme.colorScheme.surfaceContainerHighest,
        uncheckedTrackBorder = MaterialTheme.colorScheme.outline
    )

    /** 置灰态：与原来 `SwitchDefaults.colors(disabled* = outline / outlineVariant)` 一致 */
    @Composable
    fun disabledColors(): AppSwitchColors = AppSwitchColors(
        checkedThumb = MaterialTheme.colorScheme.outline,
        checkedTrack = MaterialTheme.colorScheme.outlineVariant,
        uncheckedThumb = MaterialTheme.colorScheme.outline,
        uncheckedTrack = MaterialTheme.colorScheme.outlineVariant,
        uncheckedTrackBorder = MaterialTheme.colorScheme.outlineVariant
    )
}

private val TrackWidth = 52.dp
private val TrackHeight = 32.dp
private val UncheckedThumb = 16.dp
private val CheckedThumb = 24.dp
private val UncheckedCenterX: Dp = 16.dp
private val CheckedCenterX: Dp = 36.dp
