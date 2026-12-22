package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.SortKeyUtil
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.Motion
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 字母索引条的标准尺寸。对齐「动效与界面标准」里的 `MochiIndexBar`。
 *
 * - [Width]：字母条宽度，**触摸区也是这么宽**。贴着屏幕右边放，字母中心离屏幕边 10dp，
 *   和 iOS 通讯录一样；旁边的列表内容右边让出这么多，不和字母叠在一起。
 * - [BubbleSize]：放大字母气泡的直径。
 * - [BubbleGap]：气泡右边缘与字母条左边缘的间隙。
 */
object AlphabetIndexDefaults {
    /** 字母条宽度（标准值） */
    val Width: Dp = 20.dp

    /** 放大字母气泡直径 */
    val BubbleSize: Dp = 56.dp

    /** 气泡右边缘与字母条左边缘的间隙 */
    val BubbleGap: Dp = 12.dp

    /** 字母条上下留白 */
    val BarPadding: Dp = 4.dp
}

/**
 * 字母条的几何：手指纵坐标 ↔ 字母下标。
 *
 * 字母是**紧凑堆叠**的（11sp 字、14sp 行高、上下各留 [AlphabetIndexDefaults.BarPadding]），
 * 不是等分铺满整列——所以下标必须按"实际行高"折算：
 * 手指落在第 i 个字母的**中心**时，选中的必须正好是 i，否则每格都会偏上一点。
 *
 * 纯函数，不依赖 Android，可直接单测。
 */
internal object AlphabetIndexGeometry {

    /**
     * 手指纵坐标 → 字母下标。
     *
     * @param y 手指相对字母条顶边的纵坐标（px）
     * @param height 字母条总高（px，含上下留白）
     * @param padding 上下留白（px）
     * @param count 字母个数
     */
    fun indexAt(y: Float, height: Float, padding: Float, count: Int): Int {
        if (count <= 0 || height <= 0f) return 0
        val item = itemHeight(height, padding, count)
        return floor((y - padding) / item).toInt().coerceIn(0, count - 1)
    }

    /** 第 [i] 个字母的中心纵坐标（相对字母条顶边，px） */
    fun centerOf(i: Int, height: Float, padding: Float, count: Int): Float {
        if (count <= 0) return 0f
        val item = itemHeight(height, padding, count)
        return padding + (i + 0.5f) * item
    }

    private fun itemHeight(height: Float, padding: Float, count: Int): Float =
        ((height - 2f * padding).coerceAtLeast(1f)) / count
}

/**
 * 右侧 A-Z 字母索引条（复刻「动效与界面标准」里的 `MochiIndexBar`）。
 *
 * **紧凑布局**：字母条只有 [AlphabetIndexDefaults.Width] 宽，字母用 11sp 紧凑堆叠成一条，
 * 整条竖直居中——不是把字母等分铺满整列。
 *
 * **滑动动画**：按住或滑动时每换一个字母轻震一下，左侧弹出一个放大的圆形气泡跟着手指走，
 * 气泡里的字随字母切换淡入淡出；松手气泡缩回。
 *
 * 气泡是这个控件的标配，不是装饰：字母条本身只有 11sp，手指盖上去之后那个字母就看不见了，
 * 用户拖动过程中完全不知道自己在哪一格——只能松手看列表跳到哪儿，跳错了再重来。
 *
 * 列表由调用方滚动（[onLetterSelected] 回调字母）。
 *
 * #### 布局约定
 *
 * 根 Box **吃满父容器**，字母条在内部 `align(CenterEnd)`。
 * 气泡要浮到字母条左边、又不能被任何一层裁掉，所以让它待在根 Box 之内。
 *
 * 气泡节点**不能带 pointerInput**：`graphicsLayer` 缩到 0 / alpha 为 0 只影响绘制，
 * 节点仍是 56dp 的布局矩形并持续参与命中测试；一个常驻的 pointerInput 会吞掉
 * 气泡原位置上的点击，表现为"气泡收起了但那块列表点不动"。
 * 拖动时手指始终按在字母条上（命中测试在 DOWN 时就已确定），列表不会收到那次手势，
 * 因此气泡不需要、也不应该吞触摸——和 `MochiIndexBar` 一样只负责画。
 */
@Composable
fun AlphabetIndex(
    onLetterSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** 外部指定的当前字母（例如由列表滚动位置推出来的）；null 表示用组件自己记住的 */
    activeLetter: String? = null,
    /** 列表降序时字母条也翻成 Z-A（`#` 仍在末尾）：两处反着看会让人点错方向 */
    descending: Boolean = false,
    /** 字母条宽度。标准是 20dp；歌曲页曾因"过于靠右"调宽到 28dp，保留那一处的调校 */
    barWidth: Dp = AlphabetIndexDefaults.Width
) {
    val letters = SortKeyUtil.orderedInitials(descending)
    val haptic = LocalHapticFeedback.current
    val indexBarLabel = stringResource(R.string.index_bar)
    val select by rememberUpdatedState(onLetterSelected)
    val scope = rememberCoroutineScope()

    /** 当前按着的字母下标；-1 表示没在按 */
    var currentIndex by remember { mutableIntStateOf(-1) }
    /** 手指是否还按在字母条上：气泡要不要跟着手指显示，看这个 */
    var touching by remember { mutableStateOf(false) }
    /** 最近一次选中的字母：气泡退出动画期间还要留着字，不能先清空 */
    var shownLetter by remember { mutableStateOf("") }
    /** 手指纵坐标（相对字母条顶边） */
    var fingerY by remember { mutableFloatStateOf(0f) }
    /** 字母条实际高度（px）：气泡要按它算自己在根 Box 里的纵向位置 */
    var barHeightPx by remember { mutableIntStateOf(0) }
    /** 根容器高度（px）：字母条在它里面竖直居中 */
    var rootHeightPx by remember { mutableIntStateOf(0) }
    /** 气泡的缩放：0 = 收起，1 = 完全展开 */
    val bubble = remember { Animatable(0f) }

    // 动画 spec 必须在组合期取好：pointerInput 的协程里不是 @Composable 上下文。
    // 走 Motion token 后，减动效时自动退化成瞬间完成。
    val popSpec = Motion.spring<Float>()
    val settleSpec = Motion.standard<Float>()
    val letterEnter = Motion.standard<Float>()
    val letterExit = Motion.exit<Float>()

    val density = LocalDensity.current
    val barWidthPx = with(density) { barWidth.roundToPx() }
    val gapPx = with(density) { AlphabetIndexDefaults.BubbleGap.roundToPx() }
    val bubbleSizePx = with(density) { AlphabetIndexDefaults.BubbleSize.toPx() }
    // 字母条在根 Box 里竖直居中 → 它的顶边 = (根高 - 条高) / 2
    val barTopPx = (rootHeightPx - barHeightPx) / 2f

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { rootHeightPx = it.height }
            // 读屏软件要能认出这一条是字母索引
            .semantics { contentDescription = indexBarLabel }
    ) {
        // 字母条：贴右边，竖直居中。
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(barWidth)
                .onSizeChanged { barHeightPx = it.height }
                // 一个 pointerInput 覆盖点按与拖动：按下即选中，往上/往下拖持续换字母。
                // 分成 tap + drag 两个手势反而会在抬手时重复触发。
                .pointerInput(letters) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()

                        fun track(y: Float) {
                            val h = size.height.toFloat()
                            fingerY = y.coerceIn(0f, h)
                            val i = AlphabetIndexGeometry.indexAt(
                                y = fingerY,
                                height = h,
                                padding = AlphabetIndexDefaults.BarPadding.toPx(),
                                count = letters.size
                            )
                            if (i != currentIndex) {
                                currentIndex = i
                                // 换一个字母震一下：手指在条上盲滑，没有这个反馈就只是在拖一条线
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                shownLetter = letters[i]
                                select(letters[i])
                            }
                        }

                        scope.launch { bubble.animateTo(1f, popSpec) }
                        touching = true
                        try {
                            track(down.position.y)

                            while (true) {
                                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!c.pressed) break
                                c.consume()
                                track(c.position.y)
                            }
                        } finally {
                            // 抬手、取消、协程被取消都要收尾：漏置回 false 气泡会一直显示。
                            currentIndex = -1
                            touching = false
                            scope.launch { bubble.animateTo(0f, settleSpec) }
                        }
                    }
                }
                .padding(vertical = AlphabetIndexDefaults.BarPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            letters.forEach { letter ->
                val isActive = (activeLetter ?: shownLetter) == letter
                Text(
                    text = letter,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    // 当前字母加粗：字母条上只有 11sp，粗细是唯一能分辨"选中哪一格"的线索
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }

        // 放大的字母气泡：贴着字母条左侧 [AlphabetIndexDefaults.BubbleGap]，纵向跟着手指。
        //
        // **位置用 offset（放置期）而不是 layout{}**：
        // layout{} 想把子节点摆到负坐标上，就得报 0×0 的尺寸；
        // 而 0×0 的父节点会让里面那层 graphicsLayer 没有有效尺寸可缩。
        // offset 只改摆放位置、不改尺寸，节点始终是 56dp 的正圆，动画才有东西可缩。
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                // 气泡右边缘贴在字母条左边缘往左 12dp 处；纵向跟着手指
                .offset {
                    IntOffset(
                        x = -(barWidthPx + gapPx),
                        // 纵向跟着手指；夹在容器内，拖到最上/最下时气泡不被屏幕边切掉
                        y = (barTopPx + fingerY - bubbleSizePx / 2f)
                            .coerceIn(0f, (rootHeightPx - bubbleSizePx).coerceAtLeast(0f))
                            .roundToInt()
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            IndexBubble(
                bubble = bubble,
                letter = shownLetter,
                letterEnter = letterEnter,
                letterExit = letterExit
            )
        }
    }
}

/**
 * 气泡本体：56dp 正圆玻璃面 + 放大的字母。
 *
 * **缩放值在组合期读**，不是在 `Modifier.graphicsLayer { }` 的块里读。
 *
 * 原因（查过 Compose 1.13 的字节码）：`graphicsLayer { }` 的块由
 * `BlockGraphicsLayerModifier` 执行，而它实现的是 **LayoutModifierNode**——
 * 块跑在**测量期**，不是绘制期。块里读到的状态要靠"测量失效"往回传才能刷新图层，
 * 这条链路在气泡这种"每帧都在动"的小节点上不可靠，结果就是弹出过程没画出来、
 * 气泡"啪一下就到位"。
 *
 * 组合期读则一定会触发重组，配合**参数式** `graphicsLayer(scaleX = …)`，
 * 每一帧的缩放都会落到图层上，弹出的过程完整可见。
 */
@Composable
private fun IndexBubble(
    bubble: Animatable<Float, AnimationVector1D>,
    letter: String,
    letterEnter: FiniteAnimationSpec<Float>,
    letterExit: FiniteAnimationSpec<Float>
) {
    val scale = bubble.value.coerceAtLeast(0f)
    Box(
        modifier = Modifier.graphicsLayer(
            scaleX = scale,
            scaleY = scale,
            alpha = scale.coerceIn(0f, 1f),
            // 以靠条那一侧（右边）为中心缩放：气泡像是从字母条上"长"出来的
            transformOrigin = TransformOrigin(1f, 0.5f)
        ),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            modifier = Modifier.size(AlphabetIndexDefaults.BubbleSize),
            shape = CircleShape,
            shadow = Elevation.floating
        ) {
            // **居中要靠外面这层 Box**：
            // GlassSurface 内部的 Box 是 TopStart 对齐；而 AnimatedContent 自己的
            // contentAlignment 只作用在转场宿主内部（宿主尺寸=文字本身，等于没居中），
            // 它外层的 Box 同样是 TopStart —— 只给 AnimatedContent 加 fillMaxSize 的话，
            // 撑大的是外框，文字还是贴在圆的左上角。
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                // 换字母时旧字淡出、新字淡入并轻微放大（标准的"模糊替换"在本项目用淡入放大近似）
                AnimatedContent(
                    targetState = letter,
                    // wrapContentSize：让转场容器就文字那么大，再由外层 Box 居中
                    modifier = Modifier.wrapContentSize(),
                    transitionSpec = {
                        (fadeIn(letterEnter) + scaleIn(letterEnter, initialScale = 0.86f))
                            .togetherWith(
                                fadeOut(letterExit) + scaleOut(letterExit, targetScale = 0.86f)
                            )
                    },
                    label = "indexBubbleLetter"
                ) { text ->
                    Text(
                        text = text,
                        fontSize = 28.sp,
                        // 行高 = 字号：行盒正好等于字号，字心与行盒中心基本重合，
                        // 在圆里才是"光学居中"（默认行高会把基线压低，字看着偏下）
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
