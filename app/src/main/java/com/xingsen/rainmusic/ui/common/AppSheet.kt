package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateTo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.LocalGlass
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Radius
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 遮罩比本体**早 60ms 起、晚 60ms 撤**（规格稿 §23.7）：遮罩先到位，本体再压上来 */
private const val ScrimLeadMillis = 60L

/** 本体进场 320ms（规格稿 §23.7）；退场走 `Motion.Duration.fast`(160ms) */
private const val EnterMillis = 320

/** 拖过本体高度的 40% 就关（规格稿 §23.7） */
private const val DragCloseFraction = 0.40f

/** 或者甩过这个速度就关（dp/s） */
private const val DragCloseVelocityDp = 800f

/** 把手区高度：与 M3 `BottomSheetDefaults.DragHandle` 的 22dp 上下留白对齐，换掉后高度不跳 */
private val HandleHeight = 48.dp

/**
 * 自绘底部弹层的状态。
 *
 * 只做三件事：记住"露出多少"（[offset]，1 = 完全在屏幕下方）与"遮罩多浓"（[scrim]，0..1），
 * 以及提供 [show] / [hide] 两条**会等动画跑完**的挂起函数。
 *
 * 为什么不用 `Animatable`：拖动时要**每个事件直接改值**，而 `Animatable.snapTo` 是挂起函数；
 * 放在 `awaitPointerEventScope` / `draggable` 的回调里都会被"受限协程域"卡住（歌词页踩过同一个坑）。
 * 这里统一成"普通 Float 状态直接写 + 动画用 `AnimationState.animateTo` 驱动"，两条路径同一个数据源，
 * 不会出现"拖动值和动画值打架"。
 */
@Stable
class AppSheetState internal constructor(
    private val reduceMotion: Boolean,
    private val enterSpec: FiniteAnimationSpec<Float>,
    private val exitSpec: FiniteAnimationSpec<Float>,
    private val settleSpec: FiniteAnimationSpec<Float>
) {
    /** 0 = 完全到位，1 = 完全移出屏幕。读它的是 `graphicsLayer`，只在绘制阶段发生 */
    internal val offset = mutableFloatStateOf(1f)

    /** 0 = 无遮罩，1 = 满浓度（浓度本身由 `LocalGlass.scrim` 给，这里只是进度） */
    internal val scrim = mutableFloatStateOf(0f)

    /** 进场：遮罩先起，本体晚 60ms 跟上 */
    suspend fun show() {
        if (reduceMotion) {
            offset.floatValue = 0f
            scrim.floatValue = 1f
            return
        }
        coroutineScope {
            launch {
                AnimationState(scrim.floatValue, 0f).animateTo(1f, enterSpec) {
                    scrim.floatValue = value
                }
            }
            launch {
                delay(ScrimLeadMillis)
                AnimationState(offset.floatValue, 0f).animateTo(0f, enterSpec) {
                    offset.floatValue = value
                }
            }
        }
    }

    /** 退场：本体先走，遮罩晚 60ms 撤 */
    suspend fun hide() {
        if (reduceMotion) {
            offset.floatValue = 1f
            scrim.floatValue = 0f
            return
        }
        coroutineScope {
            launch {
                AnimationState(offset.floatValue, 0f).animateTo(1f, exitSpec) {
                    offset.floatValue = value
                }
            }
            launch {
                delay(ScrimLeadMillis)
                AnimationState(scrim.floatValue, 0f).animateTo(0f, exitSpec) {
                    scrim.floatValue = value
                }
            }
        }
    }

    /** 拖动中途松手但没到关闭阈值：弹回原位 */
    internal suspend fun settleOpen() {
        AnimationState(offset.floatValue, 0f).animateTo(0f, settleSpec) {
            offset.floatValue = value
        }
    }

    /**
     * 拖动：位移按 [travelPx] 换算成 0..1，向上拖不出界（负值一律夹到 0）。
     *
     * [travelPx] 是"本体要移动多远才算完全离场"，悬浮面板下它**不只是本体高度**——
     * 本体下方还压着悬浮边距和导航区，只用高度换算的话，最后那 8+24dp 会停在屏幕里
     * 然后被"啪"地摘掉。换算基准和位移距离必须用同一个值。
     */
    internal fun dragBy(deltaPx: Float, travelPx: Float) {
        if (travelPx <= 0f) return
        offset.floatValue = (offset.floatValue + deltaPx / travelPx).coerceIn(0f, 1f)
    }
}

/**
 * 记住一个 [AppSheetState]。
 *
 * 三条 spec 必须在这里（组合期）算好：`hide()` 是在 `scope.launch` 里跑的，
 * 那里不是 @Composable 上下文，调不到 `Motion.*`（歌词页已经踩过）。
 */
@Composable
fun rememberAppSheetState(): AppSheetState {
    val reduce = LocalReduceMotion.current
    val enter = Motion.scaled<Float>(EnterMillis, Motion.Curve.emphasized)
    val exit = Motion.scaled<Float>(Motion.Duration.fast, Motion.Curve.exit)
    val settle = Motion.springOrSnap(Motion.softSpring<Float>())
    return remember(reduce) { AppSheetState(reduce, enter, exit, settle) }
}

/**
 * 自绘底部弹层：`Dialog` + 自己的遮罩 + 自己的玻璃本体。
 *
 * ## 为什么不用 M3 `ModalBottomSheet`
 *
 * 它是**独立窗口**，遮罩是窗口 dim —— 瞬时出现、没有进度、也没有回调，
 * "遮罩 180ms 淡到 18% / 32%、比本体早 60ms"这件事在它上面做不到；
 * 本体还只能是纯色（`containerColor`），四层光学件画不上去。
 * 自绘之后遮罩、位移、拖拽都在一个坐标系里，与 `GlassDialog` 是同一套做法。
 *
 * ## 两种形态
 *
 * - `floating = false`（默认）：贴边弹层。满宽、只圆上面两角、正文一直铺到导航区后面。
 *   设置页的几组选择器用它。
 * - `floating = true`：**悬浮面板**，移植「动效与界面标准」MochiSheet 的半屏形态——
 *   左右和底部各留 8dp、四角圆角与屏幕物理圆角同心、把手浮在顶边下方 6dp 不占排版，
 *   顶栏按钮与正文按同一个"圆角 − 22dp"内缩（见 [AppSheetHeader] / [sheetContentInset]）。
 *   更多操作 / 歌曲信息 / 定时停止 / A-B 循环用这一种。
 *
 *   标准稿还有"上拉全屏"一档，这里**不移植**：这些面板的内容量是"一眼看完"级别，
 *   多一档势能只会让"往下甩关闭"多一层误触（拉到全屏的手势和关闭的手势是同一条）。
 *
 * ## 两条时序（规格稿 §23.7）
 *
 * - 进场：遮罩 0→1（180ms emphasized）先起；本体 `translationY` 100%→0（320ms）晚 60ms。
 * - 退场：本体 0→100%（160ms exit）先走；遮罩晚 60ms 才撤。
 *
 * ## 拖拽
 *
 * 本体整块可拖（`draggable`）。内部有列表时**列表先吃**纵向拖动（子节点优先），
 * 只有列表已经到顶还在往下拉时才会轮到本体 —— 这与 M3 的嵌套滚动是同一个观感，
 * 但实现简单得多：不需要 `NestedScrollConnection`。
 * 松手判定：位移 > 40% 高 **或** 速度 > 800dp/s 关闭，否则弹回。
 *
 * ## 关闭时序
 *
 * [onDismissRequest] 只在**退场动画跑完之后**才回调。调用方拿到的仍是"点了关闭"这一个信号，
 * 但屏幕上已经播完 160ms 的下滑 —— 这正是改造前"进弹层有动画、关弹层没有"那个 bug 的修法，
 * 现在由容器统一保证，调用方不用再写 `sheetState.hide()` 那一套。
 *
 * @param state 由 [rememberAppSheetState] 提供；`hide()` 供"程序化关闭"（点关闭圆钮、
 *   加歌单成功等）调用，会等动画跑完再让调用方摘掉弹层
 * @param floating 悬浮面板形态（见上）
 */
@Composable
fun AppSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    state: AppSheetState = rememberAppSheetState(),
    floating: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val scrimColor = LocalGlass.current.scrim
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var travelPx by remember { mutableFloatStateOf(0f) }

    // 统一出口：先播退场，再通知调用方。三条路径（点遮罩 / 返回键 / 程序化关闭）都走它
    val dismiss: () -> Unit = {
        scope.launch {
            state.hide()
            onDismissRequest()
        }
    }

    val dragState = rememberDraggableState { delta -> state.dragBy(delta, travelPx) }

    LaunchedEffect(state) { state.show() }

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // 系统 dim 是瞬时的：留着它遮罩会"啪"一下全黑，我们的淡入就白做了
        val view = LocalView.current
        LaunchedEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
        }

        // ---- 悬浮面板的几何（都在面板内部算：Dialog 的窗口 insets 与 Activity 不一定相同）----
        val cornerPx = if (!floating) {
            0f
        } else {
            val screen = rememberSheetScreenCornerPx()
            val inset = with(density) { SheetDefaults.floatInset.toPx() }
            val floor = with(density) { SheetDefaults.cornerFallback.toPx() }
            (maxOf(screen, floor) - inset)
                .coerceAtMost(with(density) { SheetDefaults.cornerMax.toPx() })
        }
        val insetPx = if (floating) sheetInsetPx(cornerPx, density) else 0f
        val grabberColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
        // 本体要移出屏幕时，除了自己那截高度，还要盖住下方的悬浮边距和导航区
        val bottomGapPx = if (floating) {
            with(density) { SheetDefaults.floatInset.toPx() } +
                WindowInsets.navigationBars.getBottom(density)
        } else {
            0f
        }
        val panelShape: Shape = if (floating) {
            RoundedCornerShape(with(density) { cornerPx.toDp() })
        } else {
            RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor.copy(alpha = scrimColor.alpha * state.scrim.floatValue))
                // 自绘之后遮罩盖满全屏，外面没有窗口能接点击，关闭只能挂在这一层
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = dismiss
                )
        ) {
            GlassSurface(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    // 悬浮：左右和底部留出 8dp，并让出状态栏 / 导航栏——
                    // 顶部让出状态栏是为了"内容很高的面板不会顶到信号栏"，长短面板都对齐底边
                    .then(
                        if (floating) {
                            Modifier
                                .padding(
                                    start = SheetDefaults.floatInset,
                                    top = SheetDefaults.insetMin,
                                    end = SheetDefaults.floatInset
                                )
                                .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                                .padding(bottom = SheetDefaults.floatInset)
                                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                        } else {
                            Modifier
                        }
                    )
                    .onSizeChanged {
                        // 位移基准 = 本体高度 + 下方那截悬浮边距/导航区
                        travelPx = it.height.toFloat() + bottomGapPx
                    }
                    // 顺序有讲究：底板必须在 graphicsLayer **之内**（写在它后面）。
                    // 写在前面的话底板不进图层，本体下滑时底板留在原地，屏幕上会露出一块灰板。
                    .graphicsLayer { translationY = state.offset.floatValue * travelPx }
                    // 玻璃面 alpha 是 97%：底下压一层页面底色，否则后面那张彩色封面会透上来
                    // （真机第一版就是这样：标题后面一片彩色雾）。弹层是"压在页面上的一块板"，
                    // 不是"能看见背后的玻璃"，所以底色必须实心。
                    .background(MaterialTheme.colorScheme.background, panelShape)
                    // 悬浮形态的把手浮在顶边下方 6dp，**不占排版高度**：
                    // 顶栏按钮才能按"圆角 − 22dp"贴在圆角里，而不是被一排 48dp 的把手挤下去
                    .then(
                        if (floating) {
                            Modifier.drawWithContent {
                                drawContent()
                                val w = SheetDefaults.grabberWidth.toPx()
                                val h = SheetDefaults.grabberHeight.toPx()
                                drawRoundRect(
                                    color = grabberColor,
                                    topLeft = Offset((size.width - w) / 2f, SheetDefaults.grabberTop.toPx()),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(h / 2f)
                                )
                            }
                        } else {
                            Modifier
                        }
                    )
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = dragState,
                        onDragStopped = { velocity ->
                            val close = state.offset.floatValue > DragCloseFraction ||
                                velocity > DragCloseVelocityDp * density.density
                            if (close) {
                                state.hide()
                                onDismissRequest()
                            } else {
                                state.settleOpen()
                            }
                        }
                    ),
                shape = panelShape,
                shadow = Elevation.floating
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 贴边形态保留原来那排把手：它同时承担"内容和顶边之间 48dp 的呼吸"
                    if (!floating) SheetGrabber()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (floating) {
                                    // 悬浮形态已经把导航区让在面板外面了，正文不必再让一次
                                    Modifier
                                } else {
                                    Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                }
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                // 12dp 兜底：无导航条的机型上仍需要一点呼吸，否则内容像被切断
                                .padding(
                                    bottom = if (floating) {
                                        with(density) { insetPx.toDp() }
                                    } else {
                                        12.dp
                                    }
                                )
                        ) {
                            CompositionLocalProvider(
                                LocalSheetMetrics provides SheetMetrics(cornerPx, insetPx)
                            ) {
                                content()
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 把手颜色：比 `onSurfaceVariant` 再淡一点，压在玻璃面上不抢戏，深浅两套主题都看得见 */
private const val GrabberAlpha = 0.40f

/**
 * 拖拽把手（贴边弹层用）。
 *
 * 尺寸与留白照 M3 `BottomSheetDefaults.DragHandle`（32×4dp、上下各 22dp），
 * 换掉容器后弹层高度与改造前一致，不会出现"打开时内容整体上移"。
 *
 * 颜色不照抄 M3：M3 用 `onSurfaceVariant` 的 40%，在玻璃面上偏淡；
 * 这里改成"面色与文字色之间取中"，深浅两套主题都看得见。
 */
@Composable
private fun SheetGrabber() {
    val pill = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = GrabberAlpha)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(HandleHeight),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 32.dp, height = 4.dp)
                .drawBehind {
                    drawRoundRect(
                        color = pill,
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = CornerRadius(size.height / 2f)
                    )
                }
        )
    }
}
