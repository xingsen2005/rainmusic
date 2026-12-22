package com.xingsen.rainmusic.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.data.NavTab
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.common.GlassSnackbarHost
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.LocalLayerBackdrop
import com.xingsen.rainmusic.ui.common.LocalTopGlassHost
import com.xingsen.rainmusic.ui.common.GlassBackButtonVisual
import com.xingsen.rainmusic.ui.common.MiniPlayer
import com.xingsen.rainmusic.ui.common.ScrollSignal
import com.xingsen.rainmusic.ui.common.TopGlassHost
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.xingsen.rainmusic.ui.glass.BackdropBandPad
import com.xingsen.rainmusic.ui.glass.BackdropBandState
import com.xingsen.rainmusic.ui.glass.GlassScrollWhile
import com.xingsen.rainmusic.ui.glass.mochiLayerBackdrop
import com.xingsen.rainmusic.ui.glass.rememberBackdropBandState
import com.xingsen.rainmusic.ui.glass.trackBackdropBand
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.util.PlayerPalette
import androidx.compose.animation.core.LinearEasing

/**
 * 应用骨架：内容区 + 底部导航（主 Tab）/ 迷你播放器（库详情页）/ 无底栏（设置子页）。
 *
 * 布局要点（与原型对齐）：
 * - 内容铺满全屏并在底部**不做** padding，而是通过 [LocalBottomInset] 把"该让出多少"
 *   告诉列表页，由列表页自己作为 LazyColumn 的 contentPadding。这样滚动中的内容会钻到
 *   胶囊背后，被采集成模糊层；若在此处直接加 padding，胶囊背后永远只有纯色背景，
 *   模糊就失去意义了。
 * - 底部胶囊与迷你播放器是浮在内容之上的，用 align(BottomCenter) 定位。
 * - [overlay] 画在最上层，连底栏一起盖住。用于主题切换的圆形扩散遮罩：它必须与整屏
 *   快照一一对齐，所以挂在**没有套 WindowInsets** 的外层 Box 上，否则遮罩会比快照
 *   矮一条状态栏，顶部那一条永远切不过去。
 */
@Composable
fun AppScaffold(
    tabs: List<NavTab>,
    currentTab: NavTab,
    onTabSelected: (NavTab) -> Unit,
    modifier: Modifier = Modifier,
    showMiniPlayer: Boolean = false,
    showBottomBar: Boolean = true,
    controller: PlaybackController? = null,
    onOpenPlayer: () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    /** 挂在内容区上的修饰符（整页左右滑切 Tab 的手势从这里进） */
    contentModifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    // 真折射背景源：整页内容录进一张 GraphicsLayer，底栏的 lens() 从它采样折射（§23.15）。
    // 只在这里建一份；迷你条 / 返回键也采这一份，不必各自再录。
    val bottomBackdrop = rememberLayerBackdrop()
    // T-RND-01：底栏玻璃的底端取样窗口（见 BackdropBand.kt）
    val band = rememberBackdropBandState()
    // 顶层玻璃宿主：返回键的视觉要画在**内容采集节点之外**（见 TopGlassHost），
    // 否则它采样自己所在的子树 → 渲染树成环 → hwui prepareTree 无限递归 → native crash。
    val topGlassHost = remember { TopGlassHost() }
    val hasBottomPanel = showMiniPlayer || showBottomBar
    // 页面里挂了顶层玻璃件（返回键）时才有第二个消费者
    val hasTopGlass = topGlassHost.any
    // 整页折射采集源只有"有人要采"时才需要录：底栏 / 迷你条 / 顶层玻璃件。
    // 三者都没有的页面（例如顶栏不带返回键的设置子页）不挂 mochiLayerBackdrop ——
    // 那一层是把整棵内容子树每帧录进一张 GraphicsLayer，内容一变就重录一次，
    // 没人消费的时候等于白跑一次全屏离屏绘制。
    val needsBackdrop = hasBottomPanel || hasTopGlass
    // 播放页是**独立语境**：底色是模糊封面 + 压暗遮罩，整体是暗的，文字固定白色。
    // 底栏在播放页跟着换成暗面 + 白图标（§23.19 B11）。
    val playerTab = currentTab == NavTab.PLAYING

    // 切 Tab / 进出详情页时把滚动信号清零：否则底栏会保留上一个页面的滚动方向，
    // 新页面明明在顶部却已经"压扁"着。放在脚手架里而不是各列表页，是因为
    // "页面换了"这件事只有这里知道。
    LaunchedEffect(currentTab, showBottomBar, showMiniPlayer) {
        ScrollSignal.reset()
    }

    // 列表在滚时，玻璃背后的内容每帧都变：整条离屏链（取样 → 金字塔 → 面色 → 收尾）
    // 每帧都要重跑。按引擎的"滚动档"降一档取样分辨率（离屏像素约降到 1/4），
    // 停下 150ms 后再按全分辨率重画——和 mochi 的做法一样。
    GlassScrollWhile(key = "app") { ScrollSignal.scrolling }

    // T-RND-01：底栏玻璃的取样只覆盖「底端一条」——窗口随底栏上沿与屏高变化重算
    val bandPadPx = with(LocalDensity.current) { BackdropBandPad.toPx() }
    val padProvider: () -> Float = remember(bandPadPx) { { bandPadPx } }

    Box(modifier = modifier.fillMaxSize()) {
        // local 提到最外层：底部面板（迷你条 / 底栏）与顶层玻璃宿主也在这个范围里——
        // 迷你条经 LocalLayerBackdrop 拿真折射源，写在内容 Box 内层它就读不到
        CompositionLocalProvider(
            LocalBottomInset provides if (hasBottomPanel) Size.bottomBarInset else 0.dp,
            LocalLayerBackdrop provides bottomBackdrop,
            LocalTopGlassHost provides topGlassHost
        ) {
        // 底色层：整屏，**状态栏那条也在里面**。
        // 单独一个节点是为了让它的颜色动画只重组自己，不牵动整页内容。
        ScaffoldBackground(playerTab = playerTab)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 真折射采集源：画完内容后把这一帧录进 GraphicsLayer。
                    // 用 mochiLayerBackdrop（而不是 layerBackdrop）：它多记一份来源的坐标，
                    // 液态玻璃引擎靠它判断"玻璃和背景是不是在同一个刚体运动里"
                    // ——是就不用重录取样（转场时省一大截离屏开销）。
                    // 没有消费者时整层不挂（见 [needsBackdrop]）。
                    .then(
                        if (needsBackdrop) Modifier.mochiLayerBackdrop(bottomBackdrop) else Modifier
                    )
                    .then(
                        if (needsBackdrop) Modifier.trackBackdropBand(band, padProvider) else Modifier
                    )
                    .then(contentModifier)
            ) {
                content()
            }

            // 底部面板跟着页面转场一起换：详情页 push 时底栏要让位给迷你播放条，
            // 直接 when 切换会在页面还在滑的时候"啪"地一下换掉，两种节奏对不上。
            val panelKey = when {
                showMiniPlayer && controller != null -> 1
                showBottomBar -> 2
                else -> 0
            }
            val panelEnter = Motion.standard<IntOffset>()
            val panelEnterFade = Motion.standard<Float>()
            val panelExitFade = Motion.exit<Float>()
            AnimatedContent(
                targetState = panelKey,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                transitionSpec = {
                    // 进：自下而上顶一点 + 淡入；出：原地淡出（不往下滑，否则会露出下面的内容）
                    ContentTransform(
                        targetContentEnter = slideInVertically(panelEnter) { it / 6 } +
                            fadeIn(panelEnterFade),
                        initialContentExit = fadeOut(panelExitFade),
                        // 两块面板高度不同（迷你条多一截），插值高度会让内容上下抖
                        sizeTransform = null
                    )
                },
                label = "bottomPanel"
            ) { key ->
                when (key) {
                    // panelKey 只在 controller 非空时才是 1，但 when 分支里编译器推不出来，
                    // 只能在这里再收一次
                    1 -> controller?.let {
                        MiniPlayer(
                            controller = it,
                            onOpenPlayer = onOpenPlayer
                        )
                    }

                    2 -> BottomBar(
                        tabs = tabs,
                        current = currentTab,
                        onTabSelected = onTabSelected,
                        // 真折射背景源（§23.15）：底栏的边缘光要从这里采样
                        backdrop = bottomBackdrop,
                        // 底栏「随内容变色」要读当前播放的封面主色（§23.4 ④）
                        controller = controller,
                        // 播放页：暗面 + 白色图标/文字（§23.19 B11）
                        playerTheme = playerTab,
                        // T-RND-01：底栏玻璃的取样窗口（窄带）
                        band = band
                    )

                    else -> Unit
                }
            }
        }

        // 顶层玻璃宿主：**画在内容采集节点之外**，所以它采 bottomBackdrop 是安全的。
        // 返回键在这里画，才能真的吃到真折射（内容里采样自己 = 渲染树成环 = native crash）。
        TopGlassLayer(host = topGlassHost)

        // 玻璃 Snackbar：画在底栏 / 迷你播放条之上、主题扩散遮罩之下
        GlassSnackbarHost(
            bottomInset = if (hasBottomPanel) Size.bottomBarInset else 0.dp,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        overlay()
        }
    }
}

/**
 * 顶层玻璃层：把宿主托管的玻璃件画在**内容采集节点之外**。
 *
 * 位置是**实测**的：页面里的占位盒把自己的根坐标报上来，这里减去自己的原点。
 * 用实测而不是写死偏移，是因为资料库 4 页（左侧 16dp）与设置 15 页（左侧 12dp）
 * 的位置本来就不同，各页顶栏还有自己的 padding——写死一个值必然对不齐。
 *
 * 坐标在**布局期**读（`offset`）、缩放与透明度在**绘制期**读（`graphicsLayer`）：
 * 滚动时只重排不重组，锚点动画时只重绘不重组。
 */
@Composable
private fun TopGlassLayer(host: TopGlassHost, modifier: Modifier = Modifier) {
    var originX by remember { mutableIntStateOf(0) }
    var originY by remember { mutableIntStateOf(0) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                originX = p.x.toInt()
                originY = p.y.toInt()
            }
    ) {
        host.ids.forEach { id ->
            val slot = host.slot(id) ?: return@forEach
            Box(
                modifier = Modifier
                    .offset { IntOffset(slot.x - originX, slot.y - originY) }
                    .graphicsLayer {
                        scaleX = slot.scale
                        scaleY = slot.scale
                        alpha = slot.alpha
                    }
            ) {
                GlassBackButtonVisual(
                    onClick = slot.onClick ?: {},
                    contentDescription = slot.contentDescription,
                    // 采样源是脚手架这一层录的内容：宿主在采集节点之外，采样安全
                    backdrop = LocalLayerBackdrop.current
                )
            }
        }
    }
}

/**
 * 骨架的底色层。
 *
 * **为什么单独抽一个节点**：它要跟着 Tab 切换做淡入淡出（播放页是暗的），
 * 颜色动画放在这一层就只会重组这个小盒子，页面内容一点不受影响。
 *
 * **为什么播放页要换成近黑**：播放页的底色是"模糊封面 + 压暗遮罩"，
 * 整页是暗的；状态栏那条如果还留在浅色主题的底色上，就是一条白边压在深色页面顶上，
 * 看着像页面没铺满。换成与播放页同一个底色（[PlayerPalette.Base]）之后，
 * 顶部与页面顶边是同一个颜色，看不出接缝。
 */
@Composable
private fun ScaffoldBackground(playerTab: Boolean, modifier: Modifier = Modifier) {
    val target = if (playerTab) {
        Color(PlayerPalette.Base)
    } else {
        MaterialTheme.colorScheme.background
    }
    val color by animateColorAsState(
        targetValue = target,
        // 线性 240ms：与底栏图标/文字的变色同一档、同一曲线，两处一起淡。
        // 曲线与方向无关——进场和退场都是同一条淡入淡出，不会一边软一边硬。
        animationSpec = Motion.scaled<Color>(240, easing = LinearEasing),
        label = "scaffoldBg"
    )
    Box(modifier = modifier.fillMaxSize().background(color))
}
