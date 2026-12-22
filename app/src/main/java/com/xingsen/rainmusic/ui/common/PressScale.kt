package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.xingsen.rainmusic.ui.theme.Motion

/**
 * 按下轻微收缩（默认 0.98），松开弹回。
 *
 * 为什么不用 `interactionSource.collectIsPressedAsState()`：
 * 那要求调用方的 `clickable` 与这里共用同一个 `MutableInteractionSource`，
 * 而项目里绝大多数调用点是 `clickable { ... }` 的简写形式（内部自建源，外部拿不到）。
 * 改成自己用 `pointerInput` 观察按下/抬起，不消费事件，就能叠在任意 `clickable` 之上。
 *
 * 缩放的锚点在元素中心（`graphicsLayer` 默认 `TransformOrigin.Center`）——
 * 这条在阶段 0 的"感知变换原点"里已经定过：贴边元素缩放要换锚点，否则会往一侧缩。
 * 目前应用点都在行/卡/按钮内部，中心锚点即正确锚点。
 */
@Composable
fun Modifier.pressScale(
    pressedScale: Float = 0.98f,
    enabled: Boolean = true,
    /**
     * 用哪条弹簧。默认 [Motion.spring]（刚度 700 / ζ0.55，按钮手感）；
     * 液态玻璃的三处（底栏 Tab / 迷你条 / 返回键）传 [Motion.liquidSpring]（256 / 0.60）——
     * 大块面用 700 会"抖一下"，读不出"被按软了"。
     */
    spec: FiniteAnimationSpec<Float> = Motion.spring()
): Modifier {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spec,
        label = "pressScale"
    )

    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                // requireUnconsumed = false：外层 clickable 已经消费了 down，
                // 这里只是"旁听"，不改事件流向
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                // 抬手或被父级滚动取消都要复位，否则会卡在缩小状态
                waitForUpOrCancellation()
                pressed = false
            }
        }
}
