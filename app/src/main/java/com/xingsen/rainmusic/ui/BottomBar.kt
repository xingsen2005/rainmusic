package com.xingsen.rainmusic.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeomSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.isRuntimeShaderSupported
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.xingsen.rainmusic.data.NavTab
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.common.JellyMath
import com.xingsen.rainmusic.ui.common.LiquidGlassPhysics
import com.xingsen.rainmusic.ui.common.ScrollSignal
import com.xingsen.rainmusic.ui.glass.BackdropBandState
import com.xingsen.rainmusic.ui.glass.GlassContent
import com.xingsen.rainmusic.ui.glass.GlassMaterial
import com.xingsen.rainmusic.ui.glass.LensSampleMargin
import com.xingsen.rainmusic.ui.glass.LiquidGlass
import com.xingsen.rainmusic.ui.glass.glassPressInput
import com.xingsen.rainmusic.ui.glass.mochiLayerBackdrop
import com.xingsen.rainmusic.ui.glass.rememberGlassPressState
import com.xingsen.rainmusic.ui.glass.rememberMochiCombinedBackdrop
import com.xingsen.rainmusic.ui.glass.reportBackdropTop
import com.xingsen.rainmusic.ui.glass.sampleOutset
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import kotlin.math.abs
import kotlin.math.roundToInt

/** 胶囊内缩：选中块到胶囊边缘的距离。mochi 的 `BarInset = 4.dp` */
private val BarInset = 4.dp

/** 按下时玻璃泡四边各外扩多少（iOS：选中块 82×54 → 98×70） */
private val LensGrow = 8.dp

/** 玻璃泡完全按下时的透镜：折射带高度、折射量、内阴影半径（Kyant catalog 的 LiquidBottomTabs） */
private val LensRefractionHeight = 10.dp
private val LensRefractionAmount = 14.dp
private val LensInnerShadow = 8.dp

/** 按下时整条底栏放大多少；拖动时平移是拖动距离的多少、每 px 横向 / 纵向缩放变多少 */
private const val BarPressScale = 0.0355f
private const val BarDragShift = 0.0117f
private const val BarDragStretchX = 0.0000206f
private const val BarDragStretchY = 0.0000404f

/** 按下时图标放大多少（1 + 0.16p） */
private const val IconPressScale = 0.16f

/** 压缩到底时的高度收缩量：60dp → 52dp（规格稿 §23.4 ②） */
private val BarCompressHeight = 8.dp

/**
 * 容器比底栏高出的一截：给鼓起的玻璃泡（四边各外扩 8dp）和它的外阴影留空间。
 *
 * 底栏本体贴容器底部，所以这一截**只往上涨**：不影响底栏在屏幕上的位置，
 * 也不影响列表的 `contentPadding`（那是 `Size.bottomBarInset` 常量）。
 */
private val BarHeadroom = 12.dp

/**
 * 选配方的短边（dp）。mochi 的配方在短边 > 64dp 时才给渗色、投影、环形阴影和足量模糊；
 * 底栏实际只有 60dp，会落进"几乎没有光学件"的弱分支。
 */
private val FullRecipeSide = 88.dp

/** 底栏宽度还没测到时的默认槽宽（72dp ≈ 360dp 屏 / 5 项） */
private val DefaultSlotWidth = 72.dp

/**
 * 缓存一条平移过的胶囊路径：尺寸和位置都没变时复用，变了才重建。
 *
 * 选中色图标那一层每帧都要按"玻璃泡当前的轮廓"裁剪（拖动时轮廓一直在动），
 * 每帧重新 `createOutline` + `Path` 分配会明显掉帧。
 */
private class CapsuleClipCache {
    private val path = Path()
    private var key = floatArrayOf(Float.NaN, Float.NaN, Float.NaN, Float.NaN)

    fun get(w: Float, h: Float, x: Float, y: Float, scope: DrawScope): Path {
        if (key[0] != w || key[1] != h || key[2] != x || key[3] != y) {
            key = floatArrayOf(w, h, x, y)
            path.reset()
            path.addOutline(Capsule().createOutline(GeomSize(w, h), scope.layoutDirection, scope))
            path.translate(Offset(x, y))
        }
        return path
    }
}

/**
 * 底部导航：液态玻璃胶囊，项目数可变（1~9）。
 *
 * #### 这一版照抄「动效与界面标准」mochi-compose 的 `MochiGlassTabBar`
 *
 * 上一版自己发明的四层结构有四个硬伤（用户实测逐条命中）：
 * ① 透镜 `align(BottomCenter)` 且高度减了 12dp → 靠下；
 * ② 按住只把形状 `scale` 放大 6% → 读不出"鼓成泡"；
 * ③ 透镜只采页面背景 → 透出来的是最底下的内容，而不是被放大的底栏图标；
 * ④ 果冻用"速度乘系数" → 急停当帧归零，什么都看不到。
 *
 * 现在按官方实现重建。层序（顺序即层序，**透镜在图标下面**）：
 *
 * ```
 * ┌ 底栏（60dp，贴容器底部）────────────────────────────┐
 * │ ① 玻璃底栏  LiquidGlass      —— 录进 barGlass       │
 * │ ② Tab 行（未选中色图标）                             │
 * │ ③ 选中色图标层 alpha=0        —— 录进 accentLayer    │
 * │ ④ 选中块 / 玻璃泡  drawBackdrop(page+bar+accent)     │
 * │ ⑤ 静止态选中色图标（按 ④ 的轮廓裁剪）                │
 * └─────────────────────────────────────────────────────┘
 * ```
 *
 * ④ 采样的是**页面 + 底栏玻璃 + 选中色图标**叠在一起的画面，所以按住拖动时，
 * 透过玻璃泡看到的是**被放大、被折射的底栏图标**，不是底栏下面那层页面内容。
 */
@Composable
internal fun BottomBar(
    tabs: List<NavTab>,
    current: NavTab,
    onTabSelected: (NavTab) -> Unit,
    modifier: Modifier = Modifier,
    /** 真折射背景源（整页内容）；null 时底栏画纯色，透镜仍能采到栏内内容 */
    backdrop: LayerBackdrop? = null,
    /** 保留：底栏不再用它取色（选中块是中性色），只为兼容调用方 */
    @Suppress("UNUSED_PARAMETER") controller: PlaybackController? = null,
    /** 播放页语境：胶囊换暗面，图标与文字固定白色 */
    playerTheme: Boolean = false,
    /** T-RND-01：底栏玻璃的取样窗口（窄带）；null = 整页取景 */
    band: BackdropBandState? = null
) {
    val iconSize = when {
        tabs.size <= 5 -> Size.iconNormal
        tabs.size <= 7 -> 20.dp
        else -> 20.dp
    }
    val labelStyle = when {
        tabs.size <= 5 -> MaterialTheme.typography.labelSmall
        else -> MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
    }
    val alwaysShowLabel = tabs.size <= 5

    // ---- 滚动压缩：只压视觉，容器高度恒定 ----
    // 只留 State 本身，**不在组合期读值**：压缩进度逐帧在变，组合期读一次就等于
    // 滚动开始后 320ms 里整条底栏每帧重组（连带三份 TabItems、LiquidGlass 的三个 effect
    // lambda，还会让 LiquidElement.update() 反复 invalidateDraw 把整条离屏链重跑）。
    // 现在只在布局期（底栏高度）和绘制期（选中块高度）读，视觉结果逐像素不变。
    // 用 Animatable + snapshotFlow（F-09）：`ScrollSignal` 只在效果里读，
    // 滚动起停 / 切页不再让整条底栏（含 3× TabItems 与玻璃整条离屏链）重组。
    // 压缩曲线、时长、终点与原 animateFloatAsState 完全一致。
    val compressSpec = Motion.tweenAt<Float>(Motion.scaleFactor(), 320)
    val compressState = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { ScrollSignal.scrolling && ScrollSignal.direction > 0 }
            .distinctUntilChanged()
            // collectLatest：滚动方向/起停中途反转时立刻从当前进度改道，
            // 与 animateFloatAsState 的 target 重定向行为一致（collect 会等上一段跑完）
            .collectLatest { compressed ->
                compressState.animateTo(
                    targetValue = if (compressed) 1f else 0f,
                    animationSpec = compressSpec
                )
            }
    }

    // ---- 播放页语境：一个混合系数驱动面、图标、文字、选中块 ----
    // 同样只留 State：它的三个读点（选中块底色、暗面判定、图标色）全在绘制期
    val playerMixState = animateFloatAsState(
        targetValue = if (playerTheme) 1f else 0f,
        animationSpec = Motion.scaled<Float>(240, easing = LinearEasing),
        label = "playerMix"
    )

    // ---- 采样源：三份，和 mochi 一致 ----
    //
    //   page      整页内容（AppScaffold 录的那一份）
    //   barGlass  底栏玻璃本体（不含图标）
    //   accent    看不见的选中色图标层（只为了被玻璃泡折射）
    val page: Backdrop = backdrop ?: emptyBackdrop()
    val barGlass = rememberLayerBackdrop()
    // accentLayer 只在鼓起/按下时才会被 lens 采样（见 ④ 的 backdrop 选择）：平时
    // 不挂 mochiLayerBackdrop 就少一次录制 —— 选中色图标层每帧都在把整条底栏录进
    // 离屏层，而 alpha = pressProgress 平时为 0 根本看不见。
    val accentLayer = rememberLayerBackdrop()

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val physics = remember(tabs.size) {
        LiquidGlassPhysics(scope = scope, tabCount = tabs.size)
    }
    val barPress = rememberGlassPressState()
    val lensActive by remember {
        derivedStateOf { physics.pressProgress > 0.002f || physics.growProgress > 0.002f }
    }
    val glassBackdrop = rememberMochiCombinedBackdrop(page, barGlass, accentLayer)
    // 静止时选中块完全落在玻璃本体里，读合并源只会多做一遍离屏；
    // 只有鼓起 / 按下 / 松手时才换成合并源
    val barOnly = rememberMochiCombinedBackdrop(page, barGlass)

    // ---- 槽位几何：内容区左右各内缩 [BarInset]，宽度平分 ----
    //
    // 上一版用 `boundsInParent` 实测每个 Tab 的矩形，槽宽就是 `底栏宽 / n`——
    // 于是最左 / 最右那一项的选中块从底栏边缘起画，贴着胶囊边；而上下的缝隙是 4dp。
    // 现在照 mochi：`tabPx = (full - inset * 2) / n`、`center = inset + (i + .5) * tabPx`，
    // 静止时选中块四周的缝隙一样宽。
    var barWidth by remember { mutableFloatStateOf(0f) }
    val defaultSlotPx = with(density) { DefaultSlotWidth.toPx() }
    val insetPx = with(density) { BarInset.toPx() }
    val tabCount = tabs.size.coerceAtLeast(1)

    /** 一个槽的宽度（底栏坐标 px） */
    fun slotWidthPx(): Float {
        val w = barWidth - insetPx * 2f
        return if (w > 0f) w / tabCount else defaultSlotPx
    }

    /** 第 [index] 项（可以是小数）的中心 x（底栏坐标） */
    fun slotCenterPx(index: Float): Float = insetPx + (index + 0.5f) * slotWidthPx()

    /** 底栏里的 x 对应第几项（可以是小数）：mochi 的 `indexAt` 同一条换算式 */
    fun indexAt(x: Float, fallback: Float): Float {
        if (barWidth <= 0f) return fallback
        return ((x - insetPx) / slotWidthPx().coerceAtLeast(1f) - 0.5f)
            .coerceIn(0f, (tabCount - 1).toFloat())
    }

    val tabsNow by rememberUpdatedState(tabs)
    val currentTab by rememberUpdatedState(current)
    val selectTab by rememberUpdatedState(onTabSelected)
    val currentIndex = tabs.indexOf(current).coerceAtLeast(0)

    // 果冻要的是 dp/s：把一个槽位的宽度（dp）交给物理层
    physics.unitDp = with(density) { slotWidthPx().toDp().value }
    // 选中块高度：压缩进度在**布局期 / 绘制期**读（下面 ④ 的 layout 与 ⑤ 的 drawWithContent）
    fun indicatorHeightPx(): Float = with(density) {
        (Size.bottomBarHeight - BarInset * 2 - BarCompressHeight * compressState.value).toPx()
    }
    val lensGrowPx = with(density) { LensGrow.toPx() }
    val refractionHeightPx = with(density) { LensRefractionHeight.toPx() }
    val refractionAmountPx = with(density) { LensRefractionAmount.toPx() }
    val agsl = isRuntimeShaderSupported()

    // 绘制期读的量：底栏放大、平移、果冻（只在 graphicsLayer / layout / draw 里求值，零重组）
    val barScaleX: () -> Float = {
        1f + BarPressScale * physics.barProgress +
            BarDragStretchX * abs(physics.panValue) / density.density
    }
    val barScaleY: () -> Float = {
        1f + BarPressScale * physics.barProgress -
            BarDragStretchY * abs(physics.panValue) / density.density
    }
    val barShift: () -> Float = { BarDragShift * physics.panValue }

    // 选中项变化（切 Tab / 滑页）→ 选中块滑过去（首次不做动画）
    var lensInitialized by remember(tabs.size) { mutableStateOf(false) }
    LaunchedEffect(currentIndex, barWidth) {
        if (barWidth <= 0f) return@LaunchedEffect
        if (!lensInitialized) {
            physics.snapTo(currentIndex.toFloat())
            lensInitialized = true
        } else if (!physics.held) {
            physics.slideTo(currentIndex.toFloat())
        }
    }

    // 选中块底色：浅色底用很淡的黑，播放页（暗面）用更浓的黑——mochi 的 indicatorColor。
    // 在**绘制期**求值（drawBackdrop 的 onDrawSurface / 降级路径的 drawBehind）：
    // 原来是组合期算，播放页进场那 240ms 里会把整条底栏每帧重组一遍。
    fun indicatorColor(): Color = lerp(
        Color.Black.copy(alpha = 0.3f),
        Color.Black.copy(alpha = 0.1f),
        1f - playerMixState.value
    )

    val clipCache = remember { CapsuleClipCache() }
    val labelVisibleAlways = alwaysShowLabel

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            // 这一截高度**不含**底部间距：底栏自己把间距内缩，
            // 于是鼓起的玻璃泡可以往下溢进间距里，不会被父布局裁掉
            .height(Size.bottomBarHeight + BarHeadroom + Size.bottomBarMargin)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = Space.gutter,
                    end = Space.gutter,
                    bottom = Size.bottomBarMargin
                )
                // 滚动压缩变矮：高度在**测量期**读压缩进度。
                // 用 `Modifier.layout` 而不是 `Modifier.height(x)`：后者要在组合期给值，
                // 于是 320ms 的压缩动画里整条底栏（含三份 TabItems 和玻璃的整条离屏链）
                // 每帧重组一次。测量期读只触发 relayout，不动组合；高度曲线与终点完全一样。
                .layout { measurable, constraints ->
                    val h = (Size.bottomBarHeight - BarCompressHeight * compressState.value)
                        .roundToPx().coerceAtLeast(1)
                    val placeable = measurable.measure(
                        constraints.copy(minHeight = h, maxHeight = h)
                    )
                    layout(placeable.width, h) { placeable.place(0, 0) }
                }
                .onSizeChanged { barWidth = it.width.toFloat() }
                // 按下：底栏玻璃里亮起矩阵层 + 手指处的高斯光晕。
                // 挂在底栏（不是外层容器）上：外层那一截是纯装饰，不该抢内容的触摸
                .glassPressInput(barPress)
                // 玻璃泡：按底栏任意位置都能鼓起、跟手、松手落位
                .pointerInput(tabs.size, barWidth) {
                    if (barWidth <= 0f) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val lastIndex = (tabsNow.size - 1).coerceAtLeast(0)
                        physics.press(indexAt(down.position.x, currentIndex.toFloat()))
                        var tick = physics.target.roundToInt()
                        var dragging = false
                        var released = false
                        while (true) {
                            val change = awaitPointerEvent().changes
                                .firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                released = true
                                break
                            }
                            val dx = change.position.x - down.position.x
                            if (!dragging && abs(dx) > viewConfiguration.touchSlop) dragging = true
                            if (dragging) {
                                physics.drag(
                                    indexAt(change.position.x, currentIndex.toFloat()),
                                    dx
                                )
                                val t = physics.target.roundToInt()
                                if (t != tick) tick = t
                            }
                            // 消费移动：不让上层把手势当成滚动
                            change.consume()
                        }
                        val target = if (released) {
                            physics.target.roundToInt().coerceIn(0, lastIndex)
                        } else {
                            currentIndex
                        }
                        physics.release(target.toFloat())
                        if (released) {
                            val tab = tabsNow.getOrNull(target)
                            if (tab != null && tab != currentTab) selectTab(tab)
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // ---- ① 玻璃底栏：顺便录进 barGlass ----
            //
            // 录制范围比底栏大一圈（LensSampleMargin）：按下时底栏放大、玻璃泡外扩到两端外面，
            // 录制范围只有底栏那么大的话，放大出去的两头会被录制边界切掉，
            // 玻璃泡在两端折射到的就是一条直边。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .sampleOutset()
                    .then(if (band != null) Modifier.reportBackdropTop(band) else Modifier)
                    .mochiLayerBackdrop(barGlass)
            ) {
                val glassModifier = Modifier
                    .padding(LensSampleMargin)
                    .fillMaxSize()
                    .graphicsLayer { translationX = barShift() }
                if (band != null) {
                    LiquidGlass(
                        band = band,
                        modifier = glassModifier,
                        material = GlassMaterial(adaptive = false),
                        backdrop = backdrop,
                        cornerRadius = null,
                        recipeSide = FullRecipeSide,
                        press = barPress,
                        dark = { playerMixState.value > 0.5f },
                        scaleX = barScaleX,
                        scaleY = barScaleY
                    )
                } else {
                    LiquidGlass(
                        modifier = glassModifier,
                        material = GlassMaterial(adaptive = false),
                        backdrop = backdrop,
                        cornerRadius = null,
                        recipeSide = FullRecipeSide,
                        press = barPress,
                        dark = { playerMixState.value > 0.5f },
                        scaleX = barScaleX,
                        scaleY = barScaleY
                    )
                }
            }

            // ---- ② 未选中色图标 ----
            TabItems(
                tabs = tabs,
                iconSize = iconSize,
                labelStyle = labelStyle,
                labelAlways = labelVisibleAlways,
                tint = { tabColor(accent = false, mix = playerMixState) },
                iconFor = { tab -> tab.icon },
                iconScale = { 1f + IconPressScale * physics.pressProgress },
                onTabClick = selectTab,
                current = current,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = barShift()
                        scaleX = barScaleX()
                        scaleY = barScaleY()
                    }
            )

            // ---- ③ 供玻璃泡折射的选中色图标（本身不可见，只录进 accentLayer）----
            //
            // 这一层是"透镜里能看到放大图标"的唯一来源：玻璃泡采样
            // page + barGlass + 这一层，所以透过它看到的是底栏自己的图标，不是栏下的页面。
            // alpha(0) 只让它不被看见，`layerBackdrop` 照样把它录下来。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .sampleOutset()
                    .clearAndSetSemantics {}
                    .graphicsLayer { alpha = 0f }
                    .then(if (lensActive) Modifier.mochiLayerBackdrop(accentLayer) else Modifier)
            ) {
                Box(Modifier.padding(LensSampleMargin).fillMaxSize()) {
                    TabItems(
                        tabs = tabs,
                        iconSize = iconSize,
                        labelStyle = labelStyle,
                        labelAlways = true,
                        tint = { tabColor(accent = true, mix = playerMixState) },
                        iconFor = { tab -> tab.iconOn },
                        iconScale = { 1f + IconPressScale * physics.pressProgress },
                        onTabClick = selectTab,
                        current = current,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = barShift()
                                scaleX = barScaleX()
                                scaleY = barScaleY()
                                // 按下才淡入：平时这一层不该出现在玻璃泡的画面里
                                alpha = physics.pressProgress
                            }
                    )
                }
            }

            // ---- ④ 选中块 / 玻璃泡 ----
            //
            // 平时：一块半透明选中胶囊（press=0 时没有任何透镜效果，图标清晰）。
            // 按下：四边各外扩 LensGrow（改的是**尺寸**，折射带才会跟着边缘走），
            // 折射 / 色散 / 高光 / 外阴影 / 内阴影全部乘 press 进度；
            // 再按果冻的速度横向拉长、纵向压扁。
            //
            // 纵向由父 Box 的 CenterStart 居中——**这就是"居中"的来源**，不再贴底。
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val bp = barWidth
                        val w = slotWidthPx() + lensGrowPx * 2f * physics.growProgress
                        translationX = bp / 2f +
                            (slotCenterPx(physics.value) - bp / 2f) * barScaleX() + barShift() - w / 2f
                    }
                    .layout { measurable, _ ->
                        val g = lensGrowPx * physics.growProgress
                        val w = (slotWidthPx() + g * 2f).roundToInt().coerceAtLeast(1)
                        val h = (indicatorHeightPx() + g * 2f).roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(w, h))
                        layout(w, h) { placeable.place(0, 0) }
                    }
                    .then(
                        if (agsl) {
                            Modifier.drawBackdrop(
                                backdrop = if (lensActive) glassBackdrop else barOnly,
                                shape = { Capsule() },
                                effects = {
                                    val p = physics.pressProgress
                                    if (p > 0.002f) {
                                        lens(
                                            refractionHeight = refractionHeightPx * p,
                                            refractionAmount = refractionAmountPx * p,
                                            chromaticAberration = true
                                        )
                                    }
                                },
                                highlight = {
                                    Highlight.Default.copy(alpha = physics.pressProgress)
                                },
                                shadow = { Shadow(alpha = physics.pressProgress) },
                                innerShadow = {
                                    InnerShadow(
                                        radius = LensInnerShadow * physics.pressProgress,
                                        alpha = physics.pressProgress
                                    )
                                },
                                layerBlock = {
                                    val u = physics.stretch
                                    scaleX = barScaleX() * JellyMath.scaleX(u)
                                    scaleY = barScaleY() * JellyMath.scaleY(u)
                                },
                                onDrawSurface = {
                                    drawRect(indicatorColor(), alpha = 1f - physics.pressProgress)
                                    drawRect(
                                        Color.Black.copy(alpha = 0.03f * physics.pressProgress)
                                    )
                                }
                            )
                        } else {
                            // 没有 AGSL（API < 33）：只画选中胶囊——不崩，也不至于什么都没有。
                            // 底色在绘制期求值：播放页进场那 240ms 里不必为此重组
                            Modifier
                                .clip(Capsule())
                                .drawBehind { drawRect(indicatorColor()) }
                        }
                    )
            )

            // ---- ⑤ 静止态的选中色图标：按玻璃泡当前轮廓裁剪，按下时淡掉 ----
            //
            // iOS 的选中块模糊在图标后面，图标本身是清楚的；按下后图标改由玻璃泡里那份
            // （被折射、被放大）承担。不淡掉会看到"一个图标两个影"。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithContent {
                        if (physics.pressProgress >= 0.999f) return@drawWithContent
                        val bp = barWidth
                        val g = lensGrowPx * physics.growProgress
                        val u = physics.stretch
                        val w = (slotWidthPx() + g * 2f) * barScaleX() * JellyMath.scaleX(u)
                        val h = (indicatorHeightPx() + g * 2f) * barScaleY() * JellyMath.scaleY(u)
                        val cx = bp / 2f + (slotCenterPx(physics.value) - bp / 2f) * barScaleX() + barShift()
                        val clip = clipCache.get(
                            w, h,
                            cx - w / 2f,
                            size.height / 2f - h / 2f,
                            this
                        )
                        clipPath(clip) { this@drawWithContent.drawContent() }
                    }
                    .graphicsLayer { alpha = 1f - physics.pressProgress }
            ) {
                TabItems(
                    tabs = tabs,
                    iconSize = iconSize,
                    labelStyle = labelStyle,
                    labelAlways = true,
                    tint = { tabColor(accent = true, mix = playerMixState) },
                    iconFor = { tab -> tab.iconOn },
                    iconScale = { 1f + IconPressScale * physics.pressProgress },
                    onTabClick = selectTab,
                    current = current,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = barShift()
                            scaleX = barScaleX()
                            scaleY = barScaleY()
                        }
                )
            }
        }
    }
}

/**
 * 一项的颜色：未选中 / 选中色，按「玻璃的明暗」插值。
 *
 * 关键：底栏玻璃**只在播放页转深色**，其余时候恒为浅色玻璃（见 ① 的 `dark` 参数）。
 * 所以基色不能跟主题走——深色主题下玻璃仍是浅色，用 `onSurfaceVariant` 得到的是一片
 * 浅灰字压在奶白玻璃上，几乎看不见。基色取 [GlassContent]（浅玻璃上的黑），
 * 只有播放页那一路才是白。
 *
 * [mix] 收 `State` 而不是 `Float`：调用点在每个图标 / 文字自己的组合作用域里读，
 * 于是播放页淡变（240ms）只让这些叶子重组，不会牵连整条底栏与三份 TabItems。
 */
@Composable
private fun tabColor(accent: Boolean, mix: State<Float>): Color {
    val light = if (accent) {
        accentOnLightGlass(MaterialTheme.colorScheme.primary)
    } else {
        GlassContent.secondary(dark = false)
    }
    val player = if (accent) Color.White else Color.White.copy(alpha = 0.72f)
    return lerp(light, player, mix.value)
}

/**
 * 浅玻璃上的强调色：把主题的 primary 收到中明度。
 *
 * 浅色主题的 primary 本来就是深紫（L≈0.45），基本不变；深色主题的 primary 是浅紫
 * （L≈0.8），直接压到奶白玻璃上会发虚，这里收到 0.46 以下才读得出来。
 */
private fun accentOnLightGlass(color: Color): Color {
    val hsl = FloatArray(3)
    androidx.core.graphics.ColorUtils.colorToHSL(color.toArgb(), hsl)
    hsl[2] = hsl[2].coerceIn(0.2f, 0.46f)
    return Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl)).copy(alpha = color.alpha)
}

/**
 * 一行 Tab（图标 + 标签）。
 *
 * 同一份内容被画三次：未选中色的可见层、给玻璃泡采样的不可见层、按选中块轮廓裁剪的选中色层。
 * 三层必须**逐像素对齐**，所以布局、图标尺寸、按压缩放全部共用一个实现。
 *
 * 左右各留 [BarInset]：和选中块到胶囊上下的缝隙一样宽，槽宽也按这个内缩后的宽度平分
 * （见外面 `slotWidthPx` / `slotCenterPx`）。
 */
@Composable
private fun TabItems(
    tabs: List<NavTab>,
    iconSize: Dp,
    labelStyle: TextStyle,
    /** 标签是否一直显示（项目多于 5 个时才靠"只显示选中项"省位） */
    labelAlways: Boolean,
    tint: @Composable () -> Color,
    iconFor: (NavTab) -> ImageVector,
    iconScale: () -> Float,
    onTabClick: (NavTab) -> Unit,
    current: NavTab,
    modifier: Modifier = Modifier
) {
    val minSlotWidth = if (tabs.size <= 5) 48.dp else 0.dp
    Row(
        modifier = modifier.padding(horizontal = BarInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        tabs.forEach { tab ->
            TabItem(
                tab = tab,
                iconSize = iconSize,
                labelStyle = labelStyle,
                labelAlways = labelAlways,
                tint = tint,
                iconFor = iconFor,
                iconScale = iconScale,
                onTabClick = onTabClick,
                isSelected = tab == current,
                minSlotWidth = minSlotWidth
            )
        }
    }
}

/**
 * 一项 Tab（图标 + 标签）。
 *
 * 单独抽出来是为了让 [tint] 的读取发生在**这一项自己的组合作用域**里：
 * 颜色的逐帧变化（播放页淡变）只重组这几个叶子，不会把整行 / 整条底栏带着一起重组。
 */
@Composable
private fun RowScope.TabItem(
    tab: NavTab,
    iconSize: Dp,
    labelStyle: TextStyle,
    labelAlways: Boolean,
    tint: @Composable () -> Color,
    iconFor: (NavTab) -> ImageVector,
    iconScale: () -> Float,
    onTabClick: (NavTab) -> Unit,
    isSelected: Boolean,
    /** 项目 ≤ 5 时给每格一个最小宽度（原实现按 `tabs.size` 判定，抽出来由调用方传） */
    minSlotWidth: Dp
) {
    val label = stringResource(tab.labelRes)
    val color = tint()
    Column(
        modifier = Modifier
            .weight(1f)
            .then(if (minSlotWidth > 0.dp) Modifier.widthIn(min = minSlotWidth) else Modifier)
            .fillMaxHeight()
            .clearAndSetSemantics {
                role = Role.Tab
                contentDescription = label
                selected = isSelected
                onClick {
                    onTabClick(tab)
                    true
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = iconFor(tab),
                contentDescription = null,
                tint = color,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        val s = iconScale()
                        scaleX = s
                        scaleY = s
                    }
            )
            Spacer(Modifier.height(if (labelAlways) 3.dp else 2.dp))
            Text(
                text = label,
                // 未选中且项目多时用透明色而不是不渲染：保留行高，图标不会上下跳
                color = if (labelAlways || isSelected) color else Color.Transparent,
                style = labelStyle,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.wrapContentWidth(unbounded = true),
                overflow = TextOverflow.Visible
            )
        }
    }
}
