package com.xingsen.rainmusic.ui.player

import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mocharealm.accompanist.lyrics.ui.composable.list.LyricsLazyListState
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.FavoritesRepository
import com.xingsen.rainmusic.data.LyricsFailure
import com.xingsen.rainmusic.data.LyricsLoadState
import com.xingsen.rainmusic.data.LyricsRepository
import com.xingsen.rainmusic.data.PlayMode
import com.xingsen.rainmusic.data.QuickAction
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.data.gesture.GestureAction
import com.xingsen.rainmusic.data.gesture.GestureId
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.playback.QueueState
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AppSnackbar
import com.xingsen.rainmusic.ui.common.BlurReplaceCrossfade
import com.xingsen.rainmusic.ui.common.CoverBackdrop
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.MorphIcon
import com.xingsen.rainmusic.ui.common.PlayPauseIcon
import com.xingsen.rainmusic.ui.common.RnSliderTrack
import com.xingsen.rainmusic.ui.common.pressScale
import com.xingsen.rainmusic.ui.common.rememberAllFilesAccess
import com.xingsen.rainmusic.ui.common.songCoverUri
import com.xingsen.rainmusic.ui.gesture.LocalGestureBindings
import com.xingsen.rainmusic.ui.gesture.runGestureAction
import com.xingsen.rainmusic.ui.gesture.skipOne
import com.xingsen.rainmusic.ui.theme.AppType
import com.xingsen.rainmusic.ui.theme.Danger
import com.xingsen.rainmusic.ui.theme.LocalEffectLevel
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.util.CrossfadeCoverImage
import com.xingsen.rainmusic.util.PlayerPalette
import com.xingsen.rainmusic.util.TimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 播放页：封面/歌词切换、红心、进度、控制、更多操作。
 *
 * ## 封面模式（默认）
 *
 * 1. 封面仍居中，但「封面 + 曲名」被视为**一个整体**垂直居中，
 *    留白只出现在整体上下两端，而不再在封面与曲名之间裂开一道空洞；
 * 2. 封面尺寸取「宽度可用值」与「高度 58%」的较小者 —— 411dp 宽的真机上约 363dp，
 *    用大封面吃掉多余高度，这是消费级音乐 App 的通用解法；
 * 3. 曲名 / 艺术家 / 红心、进度条三者共用 `Space.gutterWide` 栅格，左缘与封面左缘对齐；
 * 4. 曲名用 [AppType.accent]（28sp），比列表标题高一档，配 bodyLarge 的艺术家名。
 *
 * ## 歌词模式（§23.21）
 *
 * 歌词页是**整页覆盖**：它盖在封面模式那一页之上，进度条、上一曲/下一曲、快捷按钮、
 * 收藏红心在歌词页**完全不出现**，只留四样东西：
 *
 * | 位置 | 内容 |
 * |---|---|
 * | 左上 | 小封面 + 曲名 + 艺术家 |
 * | 中间 | 歌词 |
 * | 右侧中部 | 固定的时间指示牌（§23.21②） |
 * | 右下 | 播放/暂停键（从封面模式那一排飞过来，缩到 75%） |
 *
 * **封面是同一张图在飞**，不是两张图交叉淡入：封面浮层从"大图位"缩到"左上小图位"，
 * 位置与缩放都在 `graphicsLayer` 里插值，零重组。
 *
 * ## 配色（§23.19 · B11）
 *
 * 底色是**模糊封面 + 压暗遮罩**（见 [CoverBackdrop]），文字**固定白色**（两档）。
 * 播放页是**独立语境**：底色 / 文字色 / 强调色一律用调色板显式传下去，
 * **不读** `MaterialTheme.colorScheme`，所以浅色主题下这一页也是暗的 —— 切主题时它不闪。
 *
 * 手势（2026-12-03 接入）：四向滑动、点击封面、三个长按，全部按设置页的绑定执行；
 * 「显示歌词」这类依赖页面自身状态的动作通过 [runGestureAction] 的回调注入。
 */
@Composable
fun PlayerScreen(
    controller: PlaybackController,
    timer: SleepTimerController,
    favorites: FavoritesRepository,
    settings: SettingsRepository,
    onSongMore: (Song) -> Unit,
    onOpenEqualizer: () -> Unit,
    onArtistClick: (Song) -> Unit,
    onAlbumClick: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lyricsRepo = remember(context) { LyricsRepository(context) }
    val queueState = controller.queue.collectAsStateWithLifecycle()
    // 播放位置每 500ms 更新一次（`PlaybackController.startProgressPolling`）。直接读整份快照的话，
    // 播放中整页每 500ms 重组一遍 —— 封面（全屏模糊 + AsyncImage）、控制区、歌词层全在里面。
    // 所以这里只投影出**低频**字段，位置交给真正用它的两个小节点（进度区 / 歌词层，见 [QueueSnapshot]）。
    val songState = remember { derivedStateOf { queueState.value.currentSong() } }
    val song: Song? = songState.value
    val playingState = remember { derivedStateOf { queueState.value.isPlaying } }
    val playing = playingState.value
    val playModeState = remember { derivedStateOf { queueState.value.playMode } }
    val playMode = playModeState.value
    val mutedState = remember { derivedStateOf { queueState.value.muted } }
    val muted = mutedState.value
    val scope = rememberCoroutineScope()
    val bindings = LocalGestureBindings.current

    // 迷你条 → 播放页的容器形变（§5 / §23.12）。running 在组合里读一次，
    // 形变开始/结束各触发一次重组；逐帧的进度一律在 graphicsLayer / offset 里读，不重组。
    val morph = LocalPlayerMorph.current
    val morphing = morph.running

    // 两侧快捷按钮的配置（是否启用 + 分别是什么动作）
    val settingsState by settings.state.collectAsStateWithLifecycle(SettingsUiState())
    val quickButtons = settingsState.quickButtons

    var showLyrics by remember { mutableStateOf(false) }

    // ── 播放页配色（§23.19 · B11）────────────────────────────────────
    // 底色 = **模糊封面 + 压暗遮罩**（见 `CoverBackdrop`），颜色由封面自己带进来；
    // 文字**固定白色**（两档）：正文主白、次要文字白 72%。
    //
    // 为什么不再按封面色相算字色：底色已经是封面本身了，再套一层"取色算出的浓版字色"
    // 是重复建设，而且那个颜色落在模糊背景上并不比纯白更好看。
    //
    // 唯一还跟封面走的是**遮罩浓度**：一张接近纯白的封面，白字压不住，
    // 遮罩要跟着它的亮度加厚（`PlayerPalette` 按采样算）。
    //
    // 播放页是**独立语境**：底色 / 文字色都不读 `MaterialTheme.colorScheme`，
    // 所以浅色主题下这一页也是暗的 —— 切主题时它不闪（§23.19 判据 2）。
    val coverUri = song?.let { songCoverUri(it) }
    var palette by remember { mutableStateOf(PlayerPalette.fixed()) }
    LaunchedEffect(coverUri) {
        palette = PlayerPalette.load(context, coverUri as? Uri) ?: PlayerPalette.fixed()
    }
    val pageColor = palette.backgroundColor()
    val lyricColor = palette.lyricColor()
    val secondaryColor = palette.secondaryColor()
    // 墨色：白底上的镂空（播放键图标、进度推子、A-B 字母、时间气泡文字）。
    // 以前这一格是"页面底色"（暗底反白），现在底是模糊图、没有单一底色可反，
    // 改成固定的墨色。
    val inkColor = palette.inkColor()

    // ── 歌词面板进入/退出进度（§10.1 · §23.14③ · §23.19）─────────────────
    // 封面与歌词**共用同一个 progress**（规格稿 §21 红线 09）：
    // 两条各走各的时间轴会让"封面缩完、面板还没起来"中间露出一段空档。
    // 用 `Animatable` 而不是 `animateFloatAsState`：进入 240ms emphasized、
    // 退出 160ms exit，方向不同 spec 不同，`animateFloatAsState` 只能给一个。
    val lyricsProgress = remember { Animatable(0f, 0.01f) }
    // 退出动画跑完之前不能把它从组合树摘掉，否则"淡出"一帧都播不到
    var lyricsComposed by remember { mutableStateOf(false) }
    var lyricsJob by remember { mutableStateOf<Job?>(null) }
    val lyricsEnterSpec = Motion.standard<Float>()
    val lyricsExitSpec = Motion.exit<Float>()

    // ── 标题接力进度（§23.21⑤）─────────────────────────────────────────
    // 1 = 封面模式那份曲名/艺名在位，0 = 歌词页头部那份在位。
    //
    // 单独一条**匀速**曲线，不复用上面的面板进度：面板那条是 emphasized
    // （`cubic-bezier(.2,.8,.2,1)`），**前段极快**——240ms 的进入动画里
    // 进度只用约 28ms 就走完 0→0.45。拿它驱动标题交接，
    // 封面模式的曲名会在两三帧内被抹掉，读起来就是"突然消失"（§23.21⑤）。
    val titleHandoff = remember { Animatable(1f, 0.01f) }
    var titleJob by remember { mutableStateOf<Job?>(null) }
    // 接力时的漂移距离（像素）
    val handoffRisePx = with(LocalDensity.current) { TitleHandoffRise.toPx() }
    // 线性：接力要看得见整段动画，曲线前段极快会把交接重新压成硬切
    val titleEnterSpec = Motion.scaled<Float>(240, easing = LinearEasing)
    val titleExitSpec = Motion.scaled<Float>(160, easing = LinearEasing)

    fun setLyrics(show: Boolean) {
        if (show == showLyrics) return
        showLyrics = show
        // 面板进度：进入先挂上组合树再跑 0→1；退出跑完 1→0 才摘掉
        lyricsJob?.cancel()
        if (show) lyricsComposed = true
        lyricsJob = scope.launch {
            lyricsProgress.animateTo(
                targetValue = if (show) 1f else 0f,
                animationSpec = if (show) lyricsEnterSpec else lyricsExitSpec
            )
            if (!show) lyricsComposed = false
        }
        // 标题接力：封面模式那份先退场，歌词页头部那份再落位（两条进度各跑各的）
        titleJob?.cancel()
        titleJob = scope.launch {
            titleHandoff.animateTo(
                targetValue = if (show) 0f else 1f,
                animationSpec = if (show) titleEnterSpec else titleExitSpec
            )
        }
    }

    // 列表状态跟着歌曲走、放在歌词页之外：进出歌词页不会重置滚动位置。
    val lyricsListState = remember(song?.id) { LyricsLazyListState() }

    // 「访问所有文件」从系统设置里打开再回来要重新读一次歌词
    val allFilesAccess = rememberAllFilesAccess()
    var lyricsState by remember { mutableStateOf<LyricsLoadState>(LyricsLoadState.Loading) }
    var lyricsRetryToken by remember { mutableIntStateOf(0) }
    var isFavorite by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(-1f) }
    var fastSkipJob by remember { mutableStateOf<Job?>(null) }

    /**
     * 页面进入进度 0→1。
     *
     * 播放页原本是被 tab 切换进来的，没有"从迷你条展开"的共享元素过渡——导航结构是
     * 五个 tab 平铺（`detailStack` 之外没有压栈），做跨 tab 共享元素会把底栏高亮、
     * 详情栈的进出一起卷进同一段 transition，任何一处状态不同步就会闪。
     * 所以改成"封面在 overlay 里飞过来 + 页面内部元素各自就位"（§5 / §23.12 固定时长版）。
     *
     * [entered] 的初值直接取 `morphing`：`animateFloatAsState` 在**首次组合**时以
     * targetValue 为初值（不会播 0→1），所以形变进场时 `enter` 当场就是 1，
     * 形变结束那一刻封面在 1.00 缩放、alpha 1 上显形，不会再多播一段"淡入 + 放大"。
     */
    var entered by remember { mutableStateOf(morphing) }
    LaunchedEffect(Unit) { entered = true }
    val enter by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = Motion.emphasized(),
        label = "playerEnter"
    )

    LaunchedEffect(song?.id, allFilesAccess, lyricsRetryToken) {
        lyricsState = LyricsLoadState.Loading
        lyricsState = runCatching { lyricsRepo.load(song) }
            .getOrDefault(LyricsLoadState.Failed(LyricsFailure.ReadError))
        isFavorite = song?.let { favorites.isFavorite(it.id) } ?: false
    }

    // 页面被销毁时别把循环切歌的任务留在后台
    DisposableEffect(Unit) {
        onDispose { fastSkipJob?.cancel() }
    }

    /** 按绑定执行手势；页面自身能力（歌词开关、静音提示）在这里注入 */
    fun perform(id: GestureId, direction: Int = 0) {
        runGestureAction(
            action = bindings[id] ?: GestureAction.NONE,
            controller = controller,
            direction = direction,
            onShowLyrics = {
                // 没有歌就没有歌词，切进空歌词页只会让人以为加载失败
                if (song != null) setLyrics(!showLyrics)
            },
            onMuted = { muted ->
                AppSnackbar.show(context, if (muted) R.string.gesture_mute_enabled else R.string.gesture_mute_disabled)
            }
        )
    }

    /**
     * 快速切歌：先立即切一首（长按不能"按了没反应"），之后每 320ms 再切一首，
     * 手指抬起时由 [ControlButton] 的释放事件取消。320ms 是试出来的：
     * 再快会跳过量曲目（每次 seek 都要准备新音源），再慢就不像"快速"。
     */
    fun startFastSkip(direction: Int) {
        fastSkipJob?.cancel()
        fastSkipJob = scope.launch {
            skipOne(controller, direction)
            while (isActive) {
                delay(320)
                skipOne(controller, direction)
            }
        }
    }

    fun stopFastSkip() {
        fastSkipJob?.cancel()
        fastSkipJob = null
    }

    fun handleLongPress(id: GestureId, direction: Int) {
        val action = bindings[id] ?: GestureAction.NONE
        if (action == GestureAction.FAST_SKIP) startFastSkip(direction) else perform(id, direction)
    }

    /**
     * 侧边快捷按钮的动作分发。
     *
     * 循环模式与静音都会弹提示：5 档模式只靠图标区分太吃力（列表循环 / 列表播放
     * 是同一个图标、只有着色不同），把档位名念出来才不至于"点了不知道切到哪一档"。
     */
    fun runQuickAction(action: QuickAction) {
        when (action) {
            QuickAction.REPEAT -> {
                val mode = controller.cyclePlayMode()
                AppSnackbar.show(context, context.getString(mode.labelRes))
            }

            QuickAction.EQUALIZER -> onOpenEqualizer()

            QuickAction.MUTE -> {
                val muted = controller.toggleMute()
                AppSnackbar.show(context, if (muted) R.string.gesture_mute_enabled else R.string.gesture_mute_disabled)
            }

            // 「暗黑模式」已迁到**设置页右上角**（规格稿 §23.20）：它是一个设置项入口，
            // 不是"随手点一下的快捷动作"，放在播放页侧边既占位置又与设置页重复。
            // 这里留着分支只是为了 `when` 的穷尽性——实际走不到：
            // 候选列表不再提供它（QuickAction.selectableInQuickButton），
            // 存量配置读进来时也已经被 sanitized() 换成了安全值。
            QuickAction.DARK_MODE -> Unit

            QuickAction.MORE -> song?.let(onSongMore)
        }
    }

    // 空队列时**不换一套布局**，而是把同一套布局喂占位内容：
    // 曲名「暂无歌曲」、封面用单曲占位图、艺术家「艺术家」。
    // 理由：空态另做一套居中提示时，页面会从"有封面"突然塌成一行灰字，
    // 冷启动那一下的落差比"封面位置空着"更明显。
    val placeholderTitle = stringResource(R.string.no_playing_song)
    val placeholderArtist = stringResource(R.string.no_artist_name)

    // ── 播放键的两个落点（§23.21③）────────────────────────────────────
    // 封面模式：控制区那一排里的主键槽位；歌词模式：页面右下角。
    // 两个落点都记**窗口根坐标**（`boundsInRoot`），再减去页面自身的原点，
    // 换算成页面内坐标 —— 页面在窗口里不是从 (0,0) 开始的（状态栏内边距）。
    var pageOrigin by remember { mutableStateOf(Offset.Zero) }
    var coverPlayAnchor by remember { mutableStateOf<Offset?>(null) }
    var lyricsPlayAnchor by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { pageOrigin = it.boundsInRoot().topLeft }
    ) {
        // ── 背景层：模糊封面 + 压暗遮罩（§23.19 B11）───────────────────
        // 独立的兄弟节点，不挂在 Column 上：Column 还要负责控制区的排版，
        // 而这一层要铺满整页（包括 Column 让给底栏的那一段）。
        //
        // 底栏玻璃的真折射采样的是**整页内容**（`AppScaffold` 的 `layerBackdrop`），
        // 这一层在内容树里，所以胶囊底下透出来的是这张模糊图而不是一片死色。
        CoverBackdrop(
            uri = coverUri,
            kind = CoverKind.SONG_PLAYER,
            baseColor = pageColor,
            scrim = palette.scrim,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                // 控制区原来贴着底栏胶囊，手指按主播放键时手掌压到系统手势条。
                // 16dp 是量出来的折中：再往上封面区就开始被压缩，再往下又贴回去了
                .padding(bottom = LocalBottomInset.current + 16.dp)
        ) {
            // ── 主区：封面 / 歌词 ──────────────────────────────────────────
            // 滑动识别挂在**主区最外层**：封面与歌词都改成了浮层（见下），
            // 浮层是兄弟节点，挂在 Column 上就收不到落在封面上的手势了。
            // 歌词模式下不挂：那里要留给歌词自己的拖动浏览，抢走纵向拖动歌词就滚不动。
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(
                        if (showLyrics) Modifier
                        else Modifier.playerSwipeGestures(
                            bindings = bindings,
                            onSwipe = { id -> perform(id) },
                            // 左滑进歌词页（固定语义，不在手势设置里）
                            onOpenLyrics = { if (song != null) setLyrics(true) }
                        )
                    )
            ) {
                val d = LocalDensity.current
                // 预留给曲名区块的高度（accent 36 + 2 + bodyLarge 26 + 呼吸）
                val titleBlock = 96.dp
                val coverSide = (maxWidth - Space.gutterWide * 2)
                    .coerceAtMost((maxHeight - titleBlock) * 0.92f)

                // ── 浮层定位用的几何量 ──────────────────────────────────────
                // 封面模式：内容高 = 封面 + 28 + 标题块 + 16，整体垂直居中
                //           → 封面顶 = (H − 封面 − 28 − 标题块 − 16) / 2
                //           **末尾那个 16 必须算**：Column 在标题块后面还有一个 16dp 间距，
                //           漏掉它封面会整体下移 8dp（16dp/2），实测差 21px。
                val coverTopPx = with(d) {
                    ((maxHeight - coverSide - 28.dp - titleBlock - 16.dp) / 2f)
                        .coerceAtLeast(0.dp).toPx()
                }
                val coverLeftPx = with(d) { ((maxWidth - coverSide) / 2f).toPx() }

                // ── 骨架：封面模式那一页 ────────────────────────────────────
                // 只负责把标题块摆到封面下方。封面本身是浮层（见下），
                // 所以这里用等尺寸占位撑出同样的高度。
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.size(coverSide))
                    Spacer(Modifier.height(28.dp))

                    // 曲名 / 艺术家 / 红心：文本左对齐到封面左缘，与进度条同一栅格。
                    // 歌词页里这一整块**换成了顶部那一行**，所以进歌词时它先退场。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                // 标题接力（§23.21⑤）：封面模式这份先退场，歌词页头部那份再落位。
                                //
                                // 原来这里是 `1 - lyricsProgress/0.45`：面板进度走 emphasized，
                                // 240ms 里只用约 28ms 就走完 0.45 —— 这份标题等于**两帧内**被抹掉，
                                // 读起来就是"突然消失"。现在改走独立的匀速接力进度：
                                // 退场铺满整段动画，并且朝页面顶部漂（与歌词页头部那份同向）。
                                val a = coverTitleAlpha(titleHandoff.value)
                                alpha = a
                                translationY = -handoffRisePx * (1f - a)
                            }
                            .padding(start = Space.gutterWide, end = Space.gutterWide - 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            // 曲名与艺名**整块**替换（复刻「动效与界面标准」的 MochiBlurCrossfade）：
                            // 原来两行各是一个 AnimatedContent，各自换、各自错峰 60ms →
                            // 整块有约 160ms 处在"新曲名 + 旧艺名"的半新半旧状态。
                            // 现在整块走**模糊替换**：旧块一边变糊一边缩小淡出、
                            // 新块从糊里清晰起来，叠在原位交叉，不做位移。
                            // 模糊同时是遮罩：淡到一半时已经糊开了，
                            // 看不见两份清楚的字同时在场。
                            SongTextBlock(
                                title = song?.title ?: placeholderTitle,
                                artist = song?.displayArtist ?: placeholderArtist,
                                // 占位标题压一档颜色：同字号但不再抢视觉重心，避免
                                // 「暂无歌曲」看起来像一首真歌的名字
                                titleColor = if (song == null) secondaryColor else lyricColor,
                                artistColor = secondaryColor
                            )
                        }
                        // 没有歌就没有可收藏的对象，红心整个隐去而不是禁用——
                        // 禁用态的红心会让人以为"这首歌被取消了收藏"
                        if (song != null) {
                            FavoriteButton(
                                favorited = isFavorite,
                                inactiveTint = secondaryColor,
                                onToggle = {
                                    isFavorite = !isFavorite
                                    scope.launch { favorites.toggle(song.id) }
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // ── 歌词页（整页覆盖，§23.21）──────────────────────────────
                // 放在主区里而不是页面根：主区之外那部分（进度条、控制区）
                // 在歌词页**淡出**即可，不需要用一层不透明背景去盖。
                if (lyricsComposed) {
                    // 位置与出声状态在**这一层自己的作用域**里读：歌词页打开时，
                    // 500ms 一跳的位置只让这一块重组，封面浮层与整页骨架不动
                    QueueSnapshot(queueState) { q ->
                        LyricsPageLayer(
                            progress = lyricsProgress,
                            titleHandoff = titleHandoff,
                            title = song?.title ?: placeholderTitle,
                            artist = song?.displayArtist ?: placeholderArtist,
                            lyricColor = lyricColor,
                            secondaryColor = secondaryColor,
                            state = lyricsState,
                            listState = lyricsListState,
                            positionMs = q.positionMs,
                            isPlaying = q.isPlaying && !q.reversing,
                            appearance = settingsState.appearance,
                            palette = palette,
                            onSeek = { controller.seekTo(it) },
                            onDismiss = { setLyrics(false) },
                            onRetry = { lyricsRetryToken++ }
                        )
                    }
                }

                // ── 封面浮层 ────────────────────────────────────────────────
                // **不离开组合树**：进歌词时它缩到左上角的小图位，而不是被 `if` 摘掉
                // （摘掉就没有退场，读起来是硬切）。与歌词面板共用 `lyricsProgress`。
                //
                // 它排在歌词页**之后**：这样它盖在歌词页上面，飞到左上角时不会被盖住。
                CrossfadeCoverImage(
                    // song 为 null 时 CoverImage 走 placeholder_song_player（**深色版**单曲占位图）：
                    // 播放页底色是暗的模糊封面，浅色占位图贴在上面会挖出一个亮方块，
                    // 歌词页那套白色 UI 也会被它顶得突兀。其它页面仍用浅色版。
                    uri = song?.let { songCoverUri(it) },
                    kind = CoverKind.SONG_PLAYER,
                    contentDescription = stringResource(R.string.action_album_art),
                    modifier = Modifier
                        // 位置用**封面模式**的坐标固定住：布局骨架在歌词模式下已经换了形状，
                        // 若让它跟着流式布局走，退场时封面会从错误的位置淡回来
                        .offset { IntOffset(coverLeftPx.roundToInt(), coverTopPx.roundToInt()) }
                        .size(coverSide)
                        // 把**布局矩形**（不含 graphicsLayer 缩放）报给形变层当终点：
                        // 收尾时 overlay 撤下、这张图在同一位置显形，像素级对齐
                        .onGloballyPositioned { if (morph.running) morph.reportTarget(it.boundsInRoot()) }
                        .graphicsLayer {
                            val p = lyricsProgress.value
                            // 形变期间这张图必须隐形：overlay 里飞的是**同一张图**，
                            // 两张同时在场会看到"一大一小两个封面"
                            alpha = if (morphing) 0f else enter
                            // 缩放：封面模式 1.0 → 歌词页左上角的小图位（64dp / 大图边长）
                            val smallScale = with(d) { LyricsCoverSide.toPx() / coverSide.toPx() }
                            val s = if (morphing) 1f else (0.92f + 0.08f * enter) * (1f - (1f - smallScale) * p)
                            scaleX = s
                            scaleY = s
                            // 位移：把**视觉中心**从大图位挪到小图位。
                            // 缩放绕自身中心发生，所以中心就是布局中心 + translation。
                            val layoutCenterX = coverLeftPx + with(d) { coverSide.toPx() } / 2f
                            val layoutCenterY = coverTopPx + with(d) { coverSide.toPx() } / 2f
                            val targetCenterX = with(d) { Space.gutterWide.toPx() + LyricsCoverSide.toPx() / 2f }
                            val targetCenterY = with(d) { LyricsTopPadding.toPx() + LyricsCoverSide.toPx() / 2f }
                            translationX = (targetCenterX - layoutCenterX) * p
                            translationY = (targetCenterY - layoutCenterY) * p
                        }
                        .clip(RoundedCornerShape(Radius.card))
                        // 占位图是**深色版**（黑底浅灰音符）：它和页面底色几乎同色，
                        // 不描边的话封面边界读不出来，看着像页面上少了一块。
                        // 描边用「白 @14%」而不是 `onSurface`：这一页不跟主题走，
                        // 深浅主题都得是浅色描边才看得出边界。
                        .then(
                            if (song == null) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(Radius.card)
                                )
                            } else {
                                Modifier
                            }
                        )
                        // 歌词态下封面已经飞到左上角，让它继续抢点击会挡住歌词
                        .clickable(enabled = !showLyrics) { perform(GestureId.TAP_COVER) }
                )
            }

            // ── 进度 ─────────────────────────────────────────────────────────
            // 显隐只按"当前有没有歌"判断，**不能按 durationMs > 0**：
            // 切上/下一首的瞬间 Media3 会先回到 C.TIME_UNSET（duration = 0），
            // 用 duration 作条件会让整块进度条被摘掉再插回来，表现就是"闪一下"。
            // 时长未知时按 0 显示，高度不变，视觉上只是推子在起点。
            if (song != null) {
                QueueSnapshot(queueState) { q ->
                    val duration = q.durationMs.coerceAtLeast(0L)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            // 歌词页里进度条**完全不出现**（§23.21④）：跟着面板进度淡出
                            .graphicsLayer { alpha = (1f - lyricsProgress.value).coerceIn(0f, 1f) }
                            // 形变期间从下方 16dp 上滑 + 淡入（0.45 → 0.90），与封面错开：
                            // 封面先到位，控制区随后就位
                            .morphReveal(
                                morph = morph,
                                active = morphing,
                                startAt = MorphControlsStart,
                                endAt = MorphControlsEnd,
                                lift = 16.dp
                            )
                            .padding(horizontal = Space.gutterWide)
                    ) {
                        val fraction = if (duration > 0) {
                            q.positionMs.toFloat() / duration
                        } else {
                            0f
                        }
                        SeekBar(
                            fraction = if (seekFraction >= 0f) seekFraction else fraction.coerceIn(0f, 1f),
                            durationMs = duration,
                            abA = q.abA,
                            abB = q.abB,
                            // 只有长按进度条绑定了「毫秒级调整」时才启用精细拖动
                            fineSeekEnabled = bindings[GestureId.LONG_PRESS_PROGRESS] == GestureAction.FINE_SEEK,
                            lyricColor = lyricColor,
                            inkColor = inkColor,
                            onSeek = { seekFraction = it },
                            onSeekFinished = {
                                if (duration > 0) {
                                    controller.seekTo((seekFraction * duration).roundToLong())
                                }
                                seekFraction = -1f
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // 等宽数字（tnum）：走秒时不会被 1/8 的字宽差推得左右乱跳
                            val timeStyle = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                            Text(
                                text = TimeFormatter.duration(q.positionMs),
                                style = timeStyle,
                                color = secondaryColor
                            )
                            Text(
                                text = TimeFormatter.duration(duration),
                                style = timeStyle,
                                color = secondaryColor
                            )
                        }
                    }
                }
            } else {
                // 空态补同等高度：不补的话进度条整块消失，控制区会往上跳 48+24dp，
                // 与"歌已换成占位"这个稳定状态不符
                Spacer(Modifier.height(72.dp))
            }

            Spacer(Modifier.height(4.dp))

            // ── 控制区 ───────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 从下方 12dp 上滑 + 淡入：和封面的缩放错开一点，看起来是"封面先浮起、
                    // 控制随后就位"，而不是整页一起淡入
                    .graphicsLayer {
                        translationY = 12.dp.toPx() * (1f - enter)
                        // 歌词页里这一排**完全不出现**（§23.21④）
                        alpha = enter * (1f - lyricsProgress.value).coerceIn(0f, 1f)
                    }
                    // 与进度条同一区间（0.45 → 0.90）：两者是一块东西，分开走会"分家"
                    .morphReveal(
                        morph = morph,
                        active = morphing,
                        startAt = MorphControlsStart,
                        endAt = MorphControlsEnd,
                        lift = 16.dp
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 左侧快捷按钮（默认「循环模式」，可在 设置 → 用户界面 → 快捷功能按钮 改）
                if (quickButtons.enabled) {
                    QuickButton(
                        action = quickButtons.left,
                        playMode = playMode,
                        muted = muted,
                        lyricColor = lyricColor,
                        secondaryColor = secondaryColor,
                        onClick = ::runQuickAction
                    )
                }

                LongPressControlButton(
                    onClick = { controller.previous() },
                    onLongClick = { handleLongPress(GestureId.LONG_PRESS_PREV, -1) },
                    onPressEnd = ::stopFastSkip
                ) {
                    Icon(
                        imageVector = AppIcons.previous,
                        contentDescription = stringResource(R.string.action_previous),
                        tint = lyricColor,
                        modifier = Modifier.size(Size.iconLarge)
                    )
                }

                // 主按钮在歌词页会**飞走**（§23.21③），所以这一排里只留一个等大的空位：
                // 空位把这一排的排布撑住，主键自己作为页面级实体飞到右下角。
                Box(
                    modifier = Modifier
                        .size(Size.playButton)
                        .onGloballyPositioned { coverPlayAnchor = it.boundsInRoot().center }
                )

                LongPressControlButton(
                    onClick = { controller.next() },
                    onLongClick = { handleLongPress(GestureId.LONG_PRESS_NEXT, 1) },
                    onPressEnd = ::stopFastSkip
                ) {
                    Icon(
                        imageVector = AppIcons.next,
                        contentDescription = stringResource(R.string.action_next),
                        tint = lyricColor,
                        modifier = Modifier.size(Size.iconLarge)
                    )
                }

                // 右侧快捷按钮（默认「更多操作」）
                if (quickButtons.enabled) {
                    QuickButton(
                        action = quickButtons.right,
                        playMode = playMode,
                        muted = muted,
                        lyricColor = lyricColor,
                        secondaryColor = secondaryColor,
                        onClick = ::runQuickAction
                    )
                }
            }
        }

        // ── 播放/暂停键：页面级单一实体（§23.21③）───────────────────────
        // 它是**同一个按钮**，在"封面模式的控制区主键槽位"与"歌词页右下角"之间
        // 位移 + 缩放（64dp → 48dp）。用两个按钮交叉淡出的话，
        // "移到右下方且略微缩小"读起来是切换而不是动作。
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopStart
        ) {
            BigPlayButton(
                isPlaying = playing,
                onClick = { controller.togglePlayPause() },
                onLongClick = { handleLongPress(GestureId.LONG_PRESS_PLAY, 0) },
                onPressEnd = ::stopFastSkip,
                fillColor = lyricColor,
                iconColor = inkColor,
                modifier = Modifier.graphicsLayer {
                    val p = lyricsProgress.value
                    val from = coverPlayAnchor
                    val to = lyricsPlayAnchor
                    // 锚点要等第一次布局量出来。在那之前按钮藏在透明里：
                    // 否则它会以"页面左上角"这个假位置闪一帧。
                    alpha = if (from == null) 0f else 1f
                    val target = if (from == null) {
                        Offset.Zero
                    } else {
                        val dest = to ?: from
                        // 锚点是窗口根坐标，换算成页面内坐标
                        Offset(
                            x = from.x + (dest.x - from.x) * p - pageOrigin.x,
                            y = from.y + (dest.y - from.y) * p - pageOrigin.y
                        )
                    }
                    translationX = target.x - size.width / 2f
                    translationY = target.y - size.height / 2f
                    // 64dp → 48dp（略微缩小）
                    val s = 1f - 0.25f * p
                    scaleX = s
                    scaleY = s
                }
            )
        }

        // ── 歌词页右下角的落点锚点（不可见，只用来量坐标）──────────────────
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = Space.gutterWide, bottom = LocalBottomInset.current + 24.dp)
                .size(LyricsPlaySide)
                .onGloballyPositioned { lyricsPlayAnchor = it.boundsInRoot().center }
        )
    }
}

/** 歌词页顶部小封面的边长 */
internal val LyricsCoverSide = 64.dp

/**
 * 歌词页顶部留白。
 *
 * 从 14dp 加到 28dp：原来那一行（小封面 + 曲名 + 艺名）几乎贴着屏幕上沿，
 * 读起来像"顶上去的一块"，不像页面的一部分。
 * 28dp 之后它与下面歌词区之间的呼吸感也够了。
 *
 * 封面浮层飞进歌词页时的落点用的是同一个常量，所以这里一改，
 * 封面与顶部那一行仍然像素级对齐。
 */
internal val LyricsTopPadding = 28.dp

/** 歌词页顶部行与歌词区之间的间距 */
internal val LyricsHeaderGap = 16.dp

/** 歌词视口底部留白（视口高度 = 页面高 − 顶部留白 − 头部 − 视口底部留白） */
internal val LyricsViewportBottom = 20.dp

/** 歌词页右下角播放键的边长（封面模式是 64dp，这里是 48dp） */
private val LyricsPlaySide = 48.dp

/**
 * 收藏红心的弹簧参数。
 *
 * 需求给的是"刚度 300 / 阻尼 10"，那是按**阻尼系数**给的说法（React Native 那套）；
 * Compose 的 [spring] 收的是**阻尼比** ζ，换算 `ζ = c / (2·√(k·m))`，
 * 取 m = 1 得 `10 / (2·√300) ≈ 0.289` —— 小于 1，所以回位时会过冲一次再停住。
 */
private const val FAVORITE_STIFFNESS = 300f
private const val FAVORITE_DAMPING_RATIO = 0.289f

/** 红点散开的时长；比弹簧回位短一点，先"撒出去"、爱心随后停稳 */
private const val FAVORITE_BURST_MS = 420

private const val FAVORITE_DOT_COUNT = 8

/**
 * 收藏按钮：点击后爱心先放大到 1.3 倍再弹簧回位，同时 8 个小红点向四周散开淡出。
 *
 * 放大分两段而不是一段：直接用弹簧从 1.0 弹向 1.3，ζ=0.289 会先冲过头约 40%
 * （实际到 1.42），"放大 1.3 倍"就不准了。所以上行用 110ms 的缓出、回位才交给弹簧。
 */
@Composable
private fun FavoriteButton(
    favorited: Boolean,
    inactiveTint: Color,
    onToggle: () -> Unit
) {
    // 撒点属于装饰性动效：动画档位在"较少"及以下时不撒（放大回弹仍保留，
    // 那是"点了有反馈"的必要信息，不是装饰）
    val decorative = LocalEffectLevel.current.decorative
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val burst = remember { Animatable(0f) }
    // 三条 spec 都得在组合期算好：点击回调是普通 lambda，不是 @Composable 上下文
    val popSpec = Motion.scaled<Float>(110, easing = FastOutSlowInEasing)
    val bounceSpec = Motion.springOrSnap<Float>(
        spring(dampingRatio = FAVORITE_DAMPING_RATIO, stiffness = FAVORITE_STIFFNESS)
    )
    val burstSpec = Motion.scaled<Float>(FAVORITE_BURST_MS, easing = LinearOutSlowInEasing)

    Box(contentAlignment = Alignment.Center) {
        // 红点画在爱心**下面**：同级 Canvas 排在 IconButton 之前，所以先画。
        // 视觉上是"从心背后钻出来"的，不会压住左边曲名。
        // 也不挂 clip —— Compose 默认不裁子级绘制，圆点可以画到 48dp 之外。
        Canvas(Modifier.matchParentSize()) {
            val p = burst.value
            if (p <= 0f || p >= 1f) return@Canvas
            // 半径二次缓出、透明度线性：先窜出去，再慢慢淡掉
            val eased = 1f - (1f - p) * (1f - p)
            val start = 8.dp.toPx()
            val travel = start + (21.dp.toPx() - start) * eased
            val dotRadius = (2.4f - 1.2f * p).dp.toPx()
            val color = Danger.copy(alpha = 1f - p)
            repeat(FAVORITE_DOT_COUNT) { i ->
                val angle = i * 2.0 * PI / FAVORITE_DOT_COUNT
                drawCircle(
                    color = color,
                    radius = dotRadius,
                    center = Offset(
                        x = center.x + (cos(angle) * travel).toFloat(),
                        y = center.y + (sin(angle) * travel).toFloat()
                    )
                )
            }
        }

        IconButton(onClick = {
            if (!reduceMotion) {
                scope.launch {
                    scale.snapTo(1f)
                    scale.animateTo(1.3f, popSpec)
                    scale.animateTo(targetValue = 1f, animationSpec = bounceSpec)
                }
            }
            // 只有"收藏"这一下才撒点：取消收藏还撒一圈庆祝点，语义是反的
            if (!favorited && decorative && !reduceMotion) {
                scope.launch {
                    burst.snapTo(0f)
                    burst.animateTo(1f, burstSpec)
                }
            }
            onToggle()
        }) {
            Icon(
                imageVector = if (favorited) AppIcons.favorite else AppIcons.favoriteOutline,
                contentDescription = stringResource(R.string.action_favorite),
                tint = if (favorited) Danger else inactiveTint,
                modifier = Modifier
                    .size(Size.iconNormal)
                    .graphicsLayer {
                        // 缩放只写图层，不触发重组；默认绕中心缩放
                        scaleX = scale.value
                        scaleY = scale.value
                    }
            )
        }
    }
}

/**
 * 侧边快捷按钮：一个槽位，图标随它当前绑定的动作变化。
 *
 * 着色约定：**"开启态"用主色，"关闭态"用中性色**。
 * 循环类动作只有 3 种图标（列表 / 单曲 / 随机），5 档模式靠"图标 + 是否主色"区分，
 * 具体档位名由点击后的提示补足——否则要在 24dp 里塞下 5 个可辨识的图标，
 * 结果是 5 个都认不出。
 *
 * 循环模式的图标切换走 [MorphIcon] 原位变形（复刻「动效与界面标准」的图标变换）：
 * 切到随机那一档时，重复箭头会扭成随机交叉箭头；只有 3 种图标里有变化的那一档才动，
 * tint 的明暗变化仍是瞬时的（那是颜色，不是形状）。
 */
@Composable
private fun QuickButton(
    action: QuickAction,
    playMode: PlayMode,
    muted: Boolean,
    lyricColor: Color,
    secondaryColor: Color,
    onClick: (QuickAction) -> Unit
) {
    val on = lyricColor
    val off = secondaryColor

    val icon = when (action) {
        QuickAction.REPEAT -> when (playMode) {
            PlayMode.SHUFFLE -> AppIcons.shuffle
            PlayMode.SINGLE_LOOP, PlayMode.SINGLE_ONCE -> AppIcons.repeatOne
            else -> AppIcons.repeatAll
        }

        QuickAction.EQUALIZER -> AppIcons.equalizer
        QuickAction.MUTE -> if (muted) AppIcons.volumeOff else AppIcons.volumeUp
        // 「暗黑模式」已迁到设置页右上角（§23.20）。这里给个占位图标只为让 `when` 穷尽——
        // 实际走不到：候选列表不再提供它，存量配置读进来时也已被 sanitized() 换成安全值。
        QuickAction.DARK_MODE -> AppIcons.darkMode
        QuickAction.MORE -> AppIcons.moreHorizontal
    }

    val tint = when (action) {
        QuickAction.REPEAT -> if (playMode.isLooping) on else secondaryColor
        QuickAction.MUTE -> if (muted) on else off
        // 均衡器与更多操作没有开关语义，保持中性色，避免主色被 4 个图标摊薄
        else -> off
    }

    val description = when (action) {
        QuickAction.REPEAT -> stringResource(R.string.quick_action_repeat)
        QuickAction.EQUALIZER -> stringResource(R.string.quick_action_equalizer)
        QuickAction.MUTE -> stringResource(
            if (muted) R.string.quick_action_unmute else R.string.quick_action_mute
        )
        QuickAction.DARK_MODE -> stringResource(R.string.quick_action_dark_mode)
        QuickAction.MORE -> stringResource(R.string.quick_action_more)
    }

    IconButton(onClick = { onClick(action) }) {
        if (action == QuickAction.REPEAT) {
            // 循环模式：图标原位变形。MorphIcon 内部记住上一份 ImageVector，
            // 只有真的换了图标（列表↔单曲↔随机）才跑形变，同一图标的档位切换（如列表循环↔列表播放）不动。
            MorphIcon(
                icon = icon,
                tint = tint,
                size = Size.iconNormal,
                contentDescription = description
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = tint,
                modifier = Modifier.size(Size.iconNormal)
            )
        }
    }
}

/**
 * 带长按的 48dp 控制按钮。
 *
 * 用 [combinedClickable] 而不是 `pointerInput` 手搓：拿得到 [PressInteraction]，
 * 从而知道"手指什么时候抬起"，快速切歌的循环才能正确停止。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LongPressControlButton(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPressEnd: () -> Unit,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    ObservePressEnd(interaction, onPressEnd)
    Box(
        modifier = Modifier
            .size(48.dp)
            // 48dp 的格子取 0.94：0.98 在这个尺寸上几乎读不出来
            .pressScale(pressedScale = 0.94f)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * 主播放键：64dp 圆底。
 *
 * 它是**页面级单一实体**（§23.21③）：封面模式停在控制区那一排的主键槽位，
 * 歌词页飞到右下角并缩到 48dp。位置与缩放由调用方的 [modifier] 在
 * `graphicsLayer` 里插值，这里只负责"长什么样"。
 *
 * 底色用**歌词字色**（`fillColor`）：歌词页里它要与歌词同色才不突兀，
 * 封面模式里它也是页面唯一的主操作色 —— 一套颜色，不在两种模式之间换色。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BigPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPressEnd: () -> Unit,
    fillColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    ObservePressEnd(interaction, onPressEnd)
    Box(
        modifier = modifier
            .size(Size.playButton)
            // 主播放键是全页最重要的动作，缩放最明显；长按连播期间保持按下态，符合"还在按"的直觉
            .pressScale(pressedScale = 0.92f)
            .clip(CircleShape)
            .background(fillColor)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // 旋转交叉淡入，与迷你播放条共用同一个组件（两处手感必须一致）
        PlayPauseIcon(
            isPlaying = isPlaying,
            tint = iconColor,
            size = 32.dp
        )
    }
}

/**
 * 单行文本，放不下时横向跑马灯。
 *
 * 判据用 `onTextLayout` 的 `hasVisualOverflow`（Compose 自己算好的"是否被截断"），
 * 不自己量宽度：`basicMarquee` 在文本**本身放得下**时也会先停 `initialDelayMillis`
 * 再"尝试"滚动，短标题上会看到一次不该有的抖动。
 *
 * 两段式（先 Ellipsis、溢出才换 marquee）不会闪：两者的起始位置都在左端同一点，
 * 第二帧开始滚，肉眼接得上。
 *
 * 停顿 1.5s 起滚：标题一进页面就动会让人以为页面在加载。
 * **单向循环**（跑完从右侧接回来）而不是来回滚：foundation 1.8 的 `basicMarquee`
 * 没有 `repeatMode` 参数（1.9 才加），来回滚只能自己写动画，收益不值。
 * 减动效时不滚，退回省略号。
 */
/**
 * 曲名 + 艺名的换歌动画：**整块模糊替换**（复刻「动效与界面标准」的 MochiBlurCrossfade）。
 *
 * 为什么是"整块"而不是两行各管各的：
 * 旧实现（`SongTextSwap` × 2）里曲名与艺名是两个独立的 `AnimatedContent`，
 * 各自换、艺名还错峰 60ms → 整块有约 160ms 处在"新的曲名 + 完整旧艺名"的半新半旧状态。
 * 两行本来是一组内容，被拆成两个动画就必然错帧。
 *
 * 为什么改成"模糊替换"（旧内容一边变糊一边缩小淡出、新内容从糊里清晰起来）：
 * 换歌是**内容替换**，不是位移。原来的"旧块上移 8dp 淡出、新块从下方落位"读作"一行行滚过去"，
 * 而且新旧两块在重叠窗口里都是低透明度的**清楚的字**，糊在一起反而像重影。
 * 模糊替换让两者的"旧"和"新"在视觉上是**同一层内容被替换**，
 * 而不是两行字在各自移动；模糊同时也是遮罩：淡到一半时已经糊开了，
 * 看不见两份清楚的字同时在场。
 *
 * 参数（与「动效与界面标准」的 MochiBlurTransitions.Replace 对齐）：
 * - 模糊：完全隐去时 8dp（API 31+ 才有真模糊，低版本只剩"越小越淡"）
 * - 缩放：旧内容缩到 0.9 退到后面，新内容从 0.9 长到原大
 * - 时长：进场 240ms emphasized、退场 160ms exit（走项目动效 token，自动乘档位系数）
 * - 减动效时直接换（Motion 的 spec 在「关闭」档就是 snap）
 *
 * @param title 曲名（无歌时是占位文案）
 * @param artist 艺名
 */
@Composable
private fun SongTextBlock(
    title: String,
    artist: String,
    titleColor: Color,
    artistColor: Color
) {
    // 用 Pair 而不是 Song 对象：靠 equals 判断"换没换"，
    // Song 若含可变字段会导致误判；Pair 是值比较，安全
    BlurReplaceCrossfade(
        targetState = title to artist,
        contentAlignment = Alignment.CenterStart,
    ) { (t, a) ->
        Column {
            MarqueeText(
                text = t,
                style = AppType.accent,
                color = titleColor
            )
            MarqueeText(
                text = a,
                style = MaterialTheme.typography.bodyLarge,
                color = artistColor
            )
        }
    }
}

@Composable
private fun MarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    var overflows by remember(text) { mutableStateOf(false) }

    if (overflows && !reduceMotion) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            modifier = modifier
                .fillMaxWidth()
                .basicMarquee(
                    iterations = Int.MAX_VALUE,
                    initialDelayMillis = 1500
                )
        )
    } else {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { overflows = it.hasVisualOverflow },
            modifier = modifier.fillMaxWidth()
        )
    }
}

/** 订阅按压结束事件：长按触发的连续动作需要在这里收尾 */
@Composable
private fun ObservePressEnd(interaction: MutableInteractionSource, onPressEnd: () -> Unit) {
    val latest by rememberUpdatedState(onPressEnd)
    LaunchedEffect(interaction) {
        interaction.interactions.collect { event ->
            if (event is PressInteraction.Release || event is PressInteraction.Cancel) latest()
        }
    }
}

/**
 * 播放页滑动。按主轴判定方向（|dx| 与 |dy| 比大小），阈值 48dp：
 * 小于这个距离基本是误触，真机上会变成"想滚动却切了歌"。
 *
 * - **左滑** → 进歌词页（固定语义，不进手势设置）。
 * - **右滑** → 不做事，也不消费事件（这一页没有"回到上一页"的对象）。
 * - **上滑 / 下滑** → 走用户绑定，默认是「什么都不做」。
 *
 * **不能用 `detectDragGestures`**：它在滑距越过阈值那一刻无条件 `consume()`，
 * 于是"这个方向绑的是什么都不做"也照样把事件吃掉。
 * 这里自己判方向：越过 touchSlop 时锁轴，纵向只有该方向**确实绑了动作**才接管并消费；
 * 没绑就立刻收手，事件原样留给上层。
 */
private fun Modifier.playerSwipeGestures(
    bindings: Map<GestureId, GestureAction>,
    onSwipe: (GestureId) -> Unit,
    onOpenLyrics: () -> Unit
): Modifier = pointerInput(bindings) {
    val threshold = 48.dp.toPx()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var dx = 0f
        var dy = 0f
        // null = 还没锁轴；纵向锁定后记方向；横向只认左滑
        var axis: GestureId? = null
        var horizontal = false
        var owned = false
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            // 子级（进度条、推子、歌词）已经吃掉这串事件，与我无关
            if (change.isConsumed) return@awaitEachGesture
            val delta = change.positionChange()
            dx += delta.x
            dy += delta.y
            if (axis == null && !horizontal) {
                if (abs(dx) <= slop && abs(dy) <= slop) continue
                if (abs(dx) > abs(dy)) {
                    horizontal = true
                    // 右滑：这一页没有可回退的对象，直接放手（别 consume）
                    if (dx >= 0f) return@awaitEachGesture
                    owned = true
                } else {
                    val id = if (dy >= 0f) GestureId.SWIPE_DOWN else GestureId.SWIPE_UP
                    axis = id
                    owned = (bindings[id] ?: GestureAction.NONE) != GestureAction.NONE
                    // 方向锁定了但没人认领 → 整串事件让给上层，自己退出（别 consume）
                    if (!owned) return@awaitEachGesture
                }
            }
            change.consume()
        }
        if (horizontal) {
            // 左滑进歌词页
            if (owned && dx <= -threshold) onOpenLyrics()
            return@awaitEachGesture
        }
        val id = axis ?: return@awaitEachGesture
        if (!owned) return@awaitEachGesture
        when {
            dy >= threshold -> onSwipe(GestureId.SWIPE_DOWN)
            dy <= -threshold -> onSwipe(GestureId.SWIPE_UP)
        }
    }
}

/**
 * 播放进度条：轨道视觉走 [RnSliderTrack]，手势自己管。
 *
 * 保留三个手势入口的原因：点按定位、横向拖动、**长按精细拖动**（1dp = 50ms）。
 * 精细拖动是手势绑定的产物，用通用 Slider 会被它自己的拖动实现吃掉。
 * 拖动时在推子上方给一个时间气泡——原来只有底部 12sp 小字，拖到一半根本看不清落点。
 */
@Composable
private fun SeekBar(
    fraction: Float,
    durationMs: Long,
    abA: Long?,
    abB: Long?,
    fineSeekEnabled: Boolean,
    lyricColor: Color,
    inkColor: Color,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    val clamped = fraction.coerceIn(0f, 1f)
    val latestFraction by rememberUpdatedState(clamped)
    val density = LocalDensity.current
    val thumbPx = with(density) { Size.seekThumbActive.toPx() }

    fun fractionAt(x: Float): Float {
        val usable = (widthPx - thumbPx).coerceAtLeast(1f)
        return ((x - thumbPx / 2f) / usable).coerceIn(0f, 1f)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(Size.seekTouchHeight)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeek(fractionAt(offset.x))
                    onSeekFinished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false; onSeekFinished() },
                    onDragCancel = { dragging = false },
                    onHorizontalDrag = { change, _ ->
                        onSeek(fractionAt(change.position.x))
                    }
                )
            }
            .pointerInput(fineSeekEnabled, durationMs) {
                if (!fineSeekEnabled || durationMs <= 0L) return@pointerInput
                var base = 0f
                var accumulated = 0f
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        base = latestFraction
                        accumulated = 0f
                        dragging = true
                    },
                    onDragEnd = {
                        dragging = false
                        onSeekFinished()
                    },
                    onDragCancel = { dragging = false },
                    onDrag = { _, amount ->
                        accumulated += amount.x
                        // density 是 Density 对象，取像素密度标量才能把 px 折成 dp
                        val deltaMs = (accumulated / density.density) * FINE_SEEK_MS_PER_DP
                        onSeek((base + deltaMs / durationMs).coerceIn(0f, 1f))
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        RnSliderTrack(
            fraction = clamped,
            dragging = dragging,
            activeColor = lyricColor,
            inactiveColor = lyricColor.copy(alpha = 0.18f),
            thumbFill = inkColor,
            modifier = Modifier.fillMaxWidth()
        )

        // A-B 区间：半透明覆盖 + 两个向下标记。画在轨道之上、气泡之下——
        // 气泡是拖动时的临时提示，被区间色盖住会看不清落点。
        if (abA != null && durationMs > 0L) {
            AbLoopOverlay(
                aFraction = (abA.toFloat() / durationMs).coerceIn(0f, 1f),
                bFraction = abB?.let { (it.toFloat() / durationMs).coerceIn(0f, 1f) },
                thumbPx = thumbPx,
                flagColor = lyricColor,
                letterColor = inkColor,
                modifier = Modifier.fillMaxWidth().height(Size.seekTouchHeight)
            )
        }

        // 时间气泡：固定宽 76dp、夹在轨道内，避免贴边时被裁掉
        // y 偏移按「气泡底边高于推子顶 6dp」反推：容器 48dp 居中放轨道，推子(拖动态 18dp)顶在 15dp 处，
        // 气泡高约 24dp，故顶部要落到 -15dp 上下；-6dp 时气泡会盖住推子与轨道（真机已复现）
        if (dragging) {
            val bubbleWidth = 76.dp
            val x = (maxWidth * clamped - bubbleWidth / 2).coerceIn(0.dp, maxWidth - bubbleWidth)
            Box(
                modifier = Modifier
                    .offset(x = x, y = (-16).dp)
                    .width(bubbleWidth)
                    .clip(RoundedCornerShape(Radius.small))
                    .background(lyricColor.copy(alpha = 0.92f))
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = TimeFormatter.duration((clamped * durationMs).roundToLong()),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = inkColor
                )
            }
        }
    }
}

/** 精细拖动灵敏度：1dp 位移对应 50ms */
private const val FINE_SEEK_MS_PER_DP = 50f

/**
 * A-B 循环区间在进度条上的表现：一段压暗的半透明覆盖 + 两个带字母的向下标记。
 *
 * 为什么用"压暗"而不是画一条彩色条：区间内部还要同时表达"已播放 / 未播放"，
 * 再叠一层彩色会把这两段混成一片；压暗只是降低明度，内部的两段对比仍在。
 * 这与设计给的示意图一致（覆盖区内的蓝和灰都暗了一档）。
 */
@Composable
private fun AbLoopOverlay(
    aFraction: Float,
    bFraction: Float?,
    thumbPx: Float,
    flagColor: Color,
    letterColor: Color,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()

    Canvas(modifier = modifier) {
        val startX = thumbPx / 2f
        val usable = (size.width - thumbPx).coerceAtLeast(1f)
        fun xOf(f: Float) = startX + usable * f
        val trackPx = Size.seekTrack.toPx()
        val centerY = size.height / 2f

        if (bFraction != null) {
            val left = xOf(aFraction)
            val right = xOf(bFraction)
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.28f),
                topLeft = Offset(left, centerY - trackPx / 2f),
                size = GeometrySize((right - left).coerceAtLeast(1f), trackPx),
                cornerRadius = CornerRadius(trackPx / 2f)
            )
        }

        // 标记：旗面 + 向下的尖，字母画在旗面中间
        val flagW = 18.dp.toPx()
        val flagH = 12.dp.toPx()
        val tipH = 4.dp.toPx()
        val top = 4.dp.toPx()

        fun drawFlag(fraction: Float, letter: String) {
            val cx = xOf(fraction)
            val left = (cx - flagW / 2f).coerceIn(0f, size.width - flagW)
            val path = Path().apply {
                val r = 3.dp.toPx()
                moveTo(left + r, top)
                lineTo(left + flagW - r, top)
                quadraticTo(left + flagW, top, left + flagW, top + r)
                lineTo(left + flagW, flagH - r)
                quadraticTo(left + flagW, flagH, left + flagW - r, flagH)
                lineTo(cx + 3.dp.toPx(), flagH)
                lineTo(cx, flagH + tipH)
                lineTo(cx - 3.dp.toPx(), flagH)
                lineTo(left + r, flagH)
                quadraticTo(left, flagH, left, flagH - r)
                lineTo(left, top + r)
                quadraticTo(left, top, left + r, top)
                close()
            }
            drawPath(path, flagColor)
            val layout = measurer.measure(
                AnnotatedString(letter),
                style = TextStyle(
                    color = letterColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    cx - layout.size.width / 2f,
                    top + (flagH - layout.size.height) / 2f
                )
            )
        }

        drawFlag(aFraction, "A")
        if (bFraction != null) drawFlag(bFraction, "B")
    }
}

/**
 * 在**独立的作用域**里读队列快照。
 *
 * 播放位置（`QueueState.positionMs`）每 500ms 更新一次，而 Compose 的状态读取是按
 * 「读到它的那个组合作用域」失效的。直接在主页面里 `queue.positionMs` 会把整页
 * （全屏模糊封面、控制区、歌词层）每 500ms 重组一遍 —— 位置只有进度区和歌词在用，
 * 所以把这两块各自包进一层：位置一变只重组这两块，其余照旧。
 *
 * 它不产生任何布局节点，视觉与结构零变化。
 */
@Composable
private fun QueueSnapshot(
    queueState: State<QueueState>,
    content: @Composable (QueueState) -> Unit
) {
    content(queueState.value)
}
