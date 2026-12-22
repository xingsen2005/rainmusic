package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.xingsen.rainmusic.ui.theme.Motion

/**
 * 当前页面是不是栈顶（= 已经站稳 / 正在进入的那一页）。
 *
 * 由 `RainMusicApp` 在页面转场的 `AnimatedContent` 内容里下发。**只有返回键读它**，
 * 所以用 `staticCompositionLocalOf`：值变了只会让读它的几个圆钮重组，
 * 不会波及整页（换 `compositionLocalOf` 的话页面每一帧都会重组）。
 */
val LocalPageSettled = staticCompositionLocalOf { true }

/**
 * 页面转场时返回键的"锚点"进度（0..1）。
 *
 * 进入的页面 0 → 1，退出 1 → 0，240ms emphasized。
 *
 * 为什么返回键要跟着页面一起动：页面本身在横向滑动 + 缩放，返回键如果钉死在原地，
 * 会像是"贴"在屏幕上的另一个控件，而不是这一页的一部分。
 *
 * 进度从 0 起手而不是从目标值起手：新进入的页面是重新组合的，
 * `animateFloatAsState` 首帧会直接落在目标值上，动画就没了。
 *
 * **为什么是函数而不是 Modifier**：返回键的视觉被搬到了内容采集节点之外
 * （见 [TopGlassHost]），"缩放 + 淡入"这件事必须由页面内的占位盒算出来、
 * 再报给宿主，宿主不能自己读 `LocalPageSettled`（它在 AnimatedContent 内部，读不到）。
 */
@Composable
fun rememberPageAnchorProgress(): Float {
    val settled = LocalPageSettled.current
    // spec 必须在组合期算好：LaunchedEffect 的块不是 @Composable 上下文
    val spec = Motion.standard<Float>()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(settled) {
        progress.animateTo(if (settled) 1f else 0f, spec)
    }
    return progress.value
}

/**
 * 页面转场时返回键的"锚点"动画（规格稿 §23.1）的 Modifier 版本。
 *
 * 只有**就地绘制**的返回键用得上（AppScaffold 之外的页面，例如首次启动的声明页）；
 * 被宿主托管的返回键走 [rememberPageAnchorProgress] 自己算。
 */
@Composable
fun Modifier.backButtonAnchor(): Modifier {
    val value = rememberPageAnchorProgress()
    return this.graphicsLayer {
        val s = 0.8f + 0.2f * value
        scaleX = s
        scaleY = s
        alpha = value
    }
}
