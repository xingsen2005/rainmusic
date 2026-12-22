package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.Motion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * 「文字模糊替换」（blur replace）：内容换掉时，旧内容一边变糊、一边缩小淡出，
 * 新内容从糊、小、透明里清晰起来，**两者叠在原位交叉进行**。
 *
 * 复刻「动效与界面标准」mochi-compose 0.3.0 的
 * ui/feice/mochi/effect/content/MochiBlurTransition.kt（MochiBlurCrossfade / MochiBlurText），
 * 改成 Material3 + 本项目动效 token 版。
 *
 * 照搬的部分（"换内容"的手感全在这里，缺一条就散了）：
 * - 新旧两份内容叠在**原位**交叉：旧的糊着退场，新的从糊里长出来，不做位移；
 * - 糊的程度和显出程度**成正比**（p = 0.5 时正好一半的模糊），整段都看得出在糊开 / 聚拢；
 * - 透明度走 smoothstep：淡到一半时已经糊开了，看不到两份清楚的字叠在一起；
 * - 缩放：旧内容缩到 [BlurReplaceSpec.exitScale] 退到后面，新内容从 [BlurReplaceSpec.scale] 长到原大；
 * - 占位大小按各份内容的显出程度加权平均：文字变长变短时，后面的人被平滑推开，不跳；
 * - 途中又换回来时，那份内容**从当前的样子接着变清晰**，不重新开始；
 * - 减弱动态效果（应用内「动画效果 = 关闭」/ 系统「移除动画」）时直接换。
 *
 * 改掉的部分：
 * - 弹簧 → 本项目的动效 token（进场 Motion.standard 240ms、退场 Motion.exit 160ms，
 *   自动乘「高级视觉动效」的档位系数）；退场永远比进场快，与全项目的退出手感一致；
 * - 模糊走本项目自己的 motionBlur（API 31+ 才有真模糊，低版本只剩"越小越淡"）；
 * - MochiTheme / MochiDefaults → 字阶与颜色由调用方给。
 */

/**
 * 模糊替换的参数。
 *
 * @param blur 完全隐去时的模糊半径。模糊要 Android 12（API 31）以上，更低的系统只有淡入淡出和缩放
 * @param scale 完全隐去时的缩放（新内容从这个大小长到原大）
 * @param exitScale 旧内容消失时缩到多大，默认和 [scale] 一样。
 *   分开设就是"景深切换"：新内容从略大缩回原大，旧内容缩小退到后面
 */
@Immutable
data class BlurReplaceSpec(
    val blur: Dp = 8.dp,
    val scale: Float = 0.9f,
    val exitScale: Float = scale,
)

/** 内置的几档模糊替换 */
object BlurReplaceSpecs {

    /** 文字、图标换成别的：原位交叉，轻微缩放 */
    val Replace: BlurReplaceSpec = BlurReplaceSpec()

    /**
     * 换得勤的地方（搜索联想、筛选结果、频繁刷新的小标签）：只糊一点点、几乎不缩放。
     * 同时在飞的模糊图层也少。
     */
    val Subtle: BlurReplaceSpec = BlurReplaceSpec(blur = 3.dp, scale = 0.97f)
}

/**
 * 模糊替换的参数里，**留白**（模糊的软边要画到内容外面去）按最大模糊半径算。
 *
 * 模糊的外溢会被模糊图层的边界切掉：不留白的话，文字糊开时上下边缘会被切成直角，
 * 读起来像"被裁了一刀"。留白取最大半径的 3σ（σ ≈ 0.577·r + 0.5px），
 * 软边在留白里就摊完了。
 */
@Composable
private fun blurOverflow(spec: BlurReplaceSpec): Dp {
    val density = LocalDensity.current
    return with(density) {
        val r = spec.blur.toPx()
        if (r <= 0f) 0.dp else (3f * (0.57735f * r + 0.5f)).toDp()
    }
}

/** 叠在原位的一份内容：p = 1 完全显出，0 完全隐去 */
private class BlurSlot<T>(val key: T, initial: Float) {
    val p = Animatable(initial)

    /** 正在退场（缩放按 [BlurReplaceSpec.exitScale] 算） */
    var leaving by mutableStateOf(false)
    var job: Job? = null
}

/**
 * 内容换掉时做模糊替换：[targetState] 一变，旧内容变糊淡出、新内容从糊里清晰起来，
 * 叠在原位交叉进行；途中又换回来时，那份内容从当前的样子接着变清晰，不重新开始。
 *
 * 减弱动态效果（[com.xingsen.rainmusic.ui.theme.LocalReduceMotion]，或系统关了动画）时直接换。
 *
 * 占的大小在新旧内容之间按进度平滑过渡（文字变长变短时，后面的东西被平滑推开，不跳）。
 *
 * @param contentAlignment 新旧内容大小不同时，各自在占位里怎么对齐
 */
@Composable
fun <T> BlurReplaceCrossfade(
    targetState: T,
    modifier: Modifier = Modifier,
    spec: BlurReplaceSpec = BlurReplaceSpec(),
    enterMillis: Int = Motion.Duration.normal,
    exitMillis: Int = Motion.Duration.fast,
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable (T) -> Unit,
) {
    // 时长从动效 token 出：进场 240ms emphasized、退场 160ms exit（退出永远比进入快），
    // 自动乘「高级视觉动效」的档位系数；减动效时退化成瞬间完成
    val enter = Motion.scaled<Float>(enterMillis)
    val exit = Motion.scaled<Float>(exitMillis, easing = Motion.Curve.exit)

    val slots = remember { mutableStateListOf(BlurSlot(targetState, 1f)) }
    val scope = rememberCoroutineScope()
    val specState by rememberUpdatedState(spec)
    val enterSpec by rememberUpdatedState(enter)
    val exitSpec by rememberUpdatedState(exit)

    LaunchedEffect(targetState) {
        // 旧内容：糊着退场
        for (s in slots.toList()) {
            if (s.key == targetState) continue
            s.leaving = true
            s.job?.cancel()
            s.job = scope.launch {
                // 淡到看不见就拿掉：少一个图层、少一次离屏模糊
                s.p.animateTo(0f, exitSpec) { if (value < 0.01f) slots.remove(s) }
                slots.remove(s)
            }
        }
        // 新内容：从糊里长出来（换回来的话接着当前的样子继续）
        val s = slots.firstOrNull { it.key == targetState } ?: BlurSlot(targetState, 0f).also {
            slots.add(it)
        }
        s.leaving = false
        s.job?.cancel()
        s.job = scope.launch { s.p.animateTo(1f, enterSpec) }
    }

    val overflow = blurOverflow(spec)

    Layout(
        content = {
            for (s in slots) {
                key(s) {
                    BlurReplaceLayer(s, specState, overflow) { content(s.key) }
                }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val w: Int
        val h: Int
        if (placeables.size > 1 &&
            placeables.all { it.width == placeables[0].width && it.height == placeables[0].height }
        ) {
            // 新旧一样大（同一首歌的两行、计数器换数字）：不读进度，
            // 过渡期间不会每帧重新排版（连带外面一层层的父布局）
            w = placeables.first().width
            h = placeables.first().height
        } else {
            // 占位大小 = 各份内容的大小按显出程度加权平均
            var sw = 0f
            var sh = 0f
            var sp = 0f
            placeables.forEachIndexed { i, pl ->
                val p = slots.getOrNull(i)?.p?.value?.coerceIn(0f, 1f) ?: 0f
                sw += pl.width * p
                sh += pl.height * p
                sp += p
            }
            w = if (sp > 0.001f) (sw / sp).roundToInt() else 0
            h = if (sp > 0.001f) (sh / sp).roundToInt() else 0
        }
        val lw = w.coerceIn(constraints.minWidth, constraints.maxWidth)
        val lh = h.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(lw, lh) {
            placeables.forEach { pl ->
                val o = contentAlignment.align(IntSize(pl.width, pl.height), IntSize(lw, lh), layoutDirection)
                pl.place(o)
            }
        }
    }
}

/**
 * 一份内容在模糊替换里的样子：透明度、缩放、模糊都跟着显出程度 p 走。
 *
 * 顺序很重要：模糊在**里层**（先糊内容），缩放和透明度在**外层**（对糊好的那张图做），
 * 这样"越糊越小越淡"才是一起变化的，不会出现"糊的是原大小、淡的是缩小后"这种错位。
 */
@Composable
private fun <T> BlurReplaceLayer(
    slot: BlurSlot<T>,
    spec: BlurReplaceSpec,
    overflow: Dp,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = Modifier
            .graphicsLayer {
                val p = slot.p.value.coerceIn(0f, 1f)
                // 透明度走 smoothstep：淡到一半时已经糊开了，不会看到两份清楚的字叠在一起
                val a = smoothstep(0f, 1f, p)
                alpha = a
                // 缩放：显出程度越高越接近原大（旧的退场时按 exitScale 缩到后面）
                val hiddenScale = if (slot.leaving) spec.exitScale else spec.scale
                val k = hiddenScale + (1f - hiddenScale) * p
                scaleX = k
                scaleY = k
            }
            // 模糊半径和显出程度成正比：过渡到一半时正好一半的模糊
            .motionBlur(overflow = overflow, stepped = true) {
                spec.blur * (1f - slot.p.value.coerceIn(0f, 1f))
            },
    ) { measurables, constraints ->
        val pls = measurables.map { it.measure(constraints) }
        val w = pls.maxOfOrNull { it.width } ?: 0
        val h = pls.maxOfOrNull { it.height } ?: 0
        layout(w, h) { pls.forEach { it.place(0, 0) } }
    }
}

/**
 * 文字换掉时做模糊替换（[BlurReplaceCrossfade] 包了一层 `Text`）。同样的文字不会重新播放。
 *
 * @param text 要显示的文字
 * @param style 字阶
 * @param color 文字颜色
 * @param maxLines 最多几行
 * @param overflow 放不下时怎么截断
 */
@Composable
fun BlurReplaceText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    spec: BlurReplaceSpec = BlurReplaceSpec(),
    enterMillis: Int = Motion.Duration.normal,
    exitMillis: Int = Motion.Duration.fast,
    contentAlignment: Alignment = Alignment.CenterStart,
) {
    BlurReplaceCrossfade(
        targetState = text,
        modifier = modifier,
        spec = spec,
        enterMillis = enterMillis,
        exitMillis = exitMillis,
        contentAlignment = contentAlignment,
    ) {
        Text(it, style = style, color = color, maxLines = maxLines, overflow = overflow)
    }
}
