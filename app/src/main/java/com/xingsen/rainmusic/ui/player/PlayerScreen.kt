package com.xingsen.rainmusic.ui.player

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.FavoritesRepository
import com.xingsen.rainmusic.data.LyricsRepository
import com.xingsen.rainmusic.data.PlayMode
import com.xingsen.rainmusic.data.QuickAction
import com.xingsen.rainmusic.data.QuickButtonConfig
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.data.ThemeMode
import com.xingsen.rainmusic.data.gesture.GestureAction
import com.xingsen.rainmusic.data.gesture.GestureId
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.playback.QueueState
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.pressScale
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.RnSliderTrack
import com.xingsen.rainmusic.ui.common.songCoverUri
import com.xingsen.rainmusic.ui.gesture.LocalGestureBindings
import com.xingsen.rainmusic.ui.gesture.runGestureAction
import com.xingsen.rainmusic.ui.gesture.skipOne
import com.xingsen.rainmusic.ui.theme.AppType
import com.xingsen.rainmusic.ui.theme.Danger
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.ui.theme.TrackBg
import com.xingsen.rainmusic.ui.theme.resolveDark
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.util.TimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToLong
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion

/**
 * 播放页：封面/歌词切换、红心、进度、控制、更多操作。
 *
 * 布局原则（2026-12-03 重做）：
 * 1. 封面仍居中，但「封面 + 曲名」被视为**一个整体**垂直居中，
 *    留白只出现在整体上下两端，而不再在封面与曲名之间裂开一道空洞；
 * 2. 封面尺寸取「宽度可用值」与「高度 58%」的较小者 —— 411dp 宽的真机上约 363dp，
 *    用大封面吃掉多余高度，这是消费级音乐 App 的通用解法；
 * 3. 曲名 / 艺术家 / 红心、进度条三者共用 `Space.gutterWide` 栅格，左缘与封面左缘对齐；
 * 4. 曲名用 [AppType.accent]（28sp），比列表标题高一档，配 bodyLarge 的艺术家名。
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
    val lyricsRepo = remember { LyricsRepository(context) }
    val queue by controller.queue.collectAsStateWithLifecycle()
    val song = queue.currentSong()
    val scope = rememberCoroutineScope()
    val bindings = LocalGestureBindings.current

    // 两侧快捷按钮的配置（是否启用 + 分别是什么动作）
    val settingsState by settings.state.collectAsStateWithLifecycle(SettingsUiState())
    val quickButtons = settingsState.quickButtons
    val isDark = settingsState.themeMode.resolveDark(isSystemInDarkTheme())

    var showLyrics by remember { mutableStateOf(false) }
    var lyrics by remember { mutableStateOf(emptyList<com.xingsen.rainmusic.data.LyricLine>()) }
    var isFavorite by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(-1f) }
    var fastSkipJob by remember { mutableStateOf<Job?>(null) }

    /**
     * 页面进入进度 0→1。
     *
     * 播放页是被 tab 切换进来的，没有"从迷你条展开"的共享元素过渡——导航结构是
     * 五个 tab 平铺（`detailStack` 之外没有压栈），做跨 tab 共享元素会把底栏高亮、
     * 详情栈的进出一起卷进同一段 transition，任何一处状态不同步就会闪。
     * 折中做法：在页面内部做一次"封面从 0.92 浮起 + 控制区从下方 12dp 上滑"，
     * 打开播放页仍然有明确的过渡感，代价是没有封面位置连续变化。
     */
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val enter by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = Motion.emphasized(),
        label = "playerEnter"
    )

    LaunchedEffect(song?.id) {
        lyrics = song?.let { lyricsRepo.load(it) } ?: emptyList()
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
                if (song != null) showLyrics = !showLyrics
            },
            onMuted = { muted ->
                Toast.makeText(
                    context,
                    if (muted) R.string.gesture_mute_enabled else R.string.gesture_mute_disabled,
                    Toast.LENGTH_SHORT
                ).show()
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
                Toast.makeText(context, context.getString(mode.labelRes), Toast.LENGTH_SHORT).show()
            }

            QuickAction.EQUALIZER -> onOpenEqualizer()

            QuickAction.MUTE -> {
                val muted = controller.toggleMute()
                Toast.makeText(
                    context,
                    if (muted) R.string.gesture_mute_enabled else R.string.gesture_mute_disabled,
                    Toast.LENGTH_SHORT
                ).show()
            }

            // 快捷按钮只在浅色 / 深色之间明确切换；要回到「跟随系统」去设置页选
            QuickAction.DARK_MODE -> scope.launch {
                settings.setThemeMode(if (isDark) ThemeMode.LIGHT else ThemeMode.DARK)
            }

            QuickAction.MORE -> song?.let(onSongMore)
        }
    }

    // 空队列时**不换一套布局**，而是把同一套布局喂占位内容：
    // 曲名「暂无歌曲」、封面用单曲占位图、艺术家「艺术家」。
    // 理由：空态另做一套居中提示时，页面会从"有封面"突然塌成一行灰字，
    // 冷启动那一下的落差比"封面位置空着"更明显。
    val placeholderTitle = stringResource(R.string.no_playing_song)
    val placeholderArtist = stringResource(R.string.no_artist_name)

    Column(
        modifier = modifier
            .fillMaxSize()
            // 控制区原来贴着底栏胶囊，手指按主播放键时手掌压到系统手势条。
            // 16dp 是量出来的折中：再往上封面区就开始被压缩，再往下又贴回去了
            .padding(bottom = LocalBottomInset.current + 16.dp)
    ) {
        // ── 主区：封面 / 歌词 + 曲名 ──────────────────────────────────────
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // 预留给曲名区块的高度（accent 36 + 2 + bodyLarge 26 + 呼吸）
            val titleBlock = 96.dp
            val coverSide = (maxWidth - Space.gutterWide * 2)
                .coerceAtMost((maxHeight - titleBlock) * 0.92f)

            Column(
                // 歌词模式下不挂滑动识别：那里是 LazyColumn，抢走纵向拖动会让歌词滚不动
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (showLyrics) Modifier
                        else Modifier.playerSwipeGestures(bindings) { id -> perform(id) }
                    ),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (showLyrics) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            // 退出歌词固定用"点一下"，不跟随手势绑定：
                            // 否则把封面绑成"什么都不做"之后用户就退不出来了
                            .clickable { showLyrics = false },
                        contentAlignment = Alignment.Center
                    ) {
                        LyricsView(
                            lines = lyrics,
                            positionMs = queue.positionMs,
                            appearance = settingsState.appearance,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = Space.gutterWide)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                } else {
                    CoverImage(
                        // song 为 null 时 CoverImage 走 placeholder_song（单曲占位图），
                        // 与"未匹配图片的单曲"这个语义一致
                        uri = song?.let { songCoverUri(it) },
                        kind = CoverKind.SONG,
                        contentDescription = stringResource(R.string.action_album_art),
                        modifier = Modifier
                            .size(coverSide)
                            .graphicsLayer {
                                // 0.92 → 1：只做很小的缩放，大封面做大幅缩放会像"怼到脸上"
                                val s = 0.92f + 0.08f * enter
                                scaleX = s
                                scaleY = s
                                alpha = enter
                            }
                            .clip(RoundedCornerShape(Radius.card))
                            // 占位图本身是纯白底：浅色模式的页面底是 #F1F3F5，
                            // 两者只差 6% 亮度，封面边界读不出来，看起来像页面上挖了个洞。
                            // 只在没有封面时补一道极细描边，真封面不加（会显得脏）。
                            // 颜色用「黑 @10%」而不是 `onSurface`：描边是**占位图自身**
                            // 的属性，不跟主题走。用 onSurface 时深色下是近白色，
                            // 画在纯白占位图上等于隐形（实测像素验证）。
                            .then(
                                if (song == null) {
                                    Modifier.border(
                                        width = 1.dp,
                                        color = Color.Black.copy(alpha = 0.10f),
                                        shape = RoundedCornerShape(Radius.card)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { perform(GestureId.TAP_COVER) }
                    )
                    Spacer(Modifier.height(28.dp))
                }

                // 曲名 / 艺术家 / 红心：文本左对齐到封面左缘，与进度条同一栅格
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Space.gutterWide, end = Space.gutterWide - 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        MarqueeText(
                            text = song?.title ?: placeholderTitle,
                            style = AppType.accent,
                            // 占位标题压一档颜色：同字号但不再抢视觉重心，避免
                            // 「暂无歌曲」看起来像一首真歌的名字
                            color = if (song == null) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        MarqueeText(
                            text = song?.displayArtist ?: placeholderArtist,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // 没有歌就没有可收藏的对象，红心整个隐去而不是禁用——
                    // 禁用态的红心会让人以为"这首歌被取消了收藏"
                    if (song != null) {
                        IconButton(onClick = {
                            isFavorite = !isFavorite
                            scope.launch { favorites.toggle(song.id) }
                        }) {
                            Icon(
                                imageVector = if (isFavorite) AppIcons.favorite else AppIcons.favoriteOutline,
                                contentDescription = stringResource(R.string.action_favorite),
                                tint = if (isFavorite) Danger else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Size.iconNormal)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        // ── 进度 ─────────────────────────────────────────────────────────
        // 显隐只按"当前有没有歌"判断，**不能按 durationMs > 0**：
        // 切上/下一首的瞬间 Media3 会先回到 C.TIME_UNSET（duration = 0），
        // 用 duration 作条件会让整块进度条被摘掉再插回来，表现就是"闪一下"。
        // 时长未知时按 0 显示，高度不变，视觉上只是推子在起点。
        if (song != null) {
            val duration = queue.durationMs.coerceAtLeast(0L)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.gutterWide)
            ) {
                val fraction = if (duration > 0) {
                    queue.positionMs.toFloat() / duration
                } else {
                    0f
                }
                SeekBar(
                    fraction = if (seekFraction >= 0f) seekFraction else fraction.coerceIn(0f, 1f),
                    durationMs = duration,
                    abA = queue.abA,
                    abB = queue.abB,
                    // 只有长按进度条绑定了「毫秒级调整」时才启用精细拖动
                    fineSeekEnabled = bindings[GestureId.LONG_PRESS_PROGRESS] == GestureAction.FINE_SEEK,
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
                        text = TimeFormatter.duration(queue.positionMs),
                        style = timeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = TimeFormatter.duration(duration),
                        style = timeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                    alpha = enter
                }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧快捷按钮（默认「循环模式」，可在 设置 → 用户界面 → 快捷功能按钮 改）
            if (quickButtons.enabled) {
                QuickButton(
                    action = quickButtons.left,
                    playMode = queue.playMode,
                    muted = queue.muted,
                    isDark = isDark,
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
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(Size.iconLarge)
                )
            }

            // 主按钮：主色圆底 + 白色图标，视觉权重最高
            BigPlayButton(
                isPlaying = queue.isPlaying,
                onClick = { controller.togglePlayPause() },
                onLongClick = { handleLongPress(GestureId.LONG_PRESS_PLAY, 0) },
                onPressEnd = ::stopFastSkip
            )

            LongPressControlButton(
                onClick = { controller.next() },
                onLongClick = { handleLongPress(GestureId.LONG_PRESS_NEXT, 1) },
                onPressEnd = ::stopFastSkip
            ) {
                Icon(
                    imageVector = AppIcons.next,
                    contentDescription = stringResource(R.string.action_next),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(Size.iconLarge)
                )
            }

            // 右侧快捷按钮（默认「更多操作」）
            if (quickButtons.enabled) {
                QuickButton(
                    action = quickButtons.right,
                    playMode = queue.playMode,
                    muted = queue.muted,
                    isDark = isDark,
                    onClick = ::runQuickAction
                )
            }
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
 */
@Composable
private fun QuickButton(
    action: QuickAction,
    playMode: PlayMode,
    muted: Boolean,
    isDark: Boolean,
    onClick: (QuickAction) -> Unit
) {
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.onSurface

    val icon = when (action) {
        QuickAction.REPEAT -> when (playMode) {
            PlayMode.SHUFFLE -> AppIcons.shuffle
            PlayMode.SINGLE_LOOP, PlayMode.SINGLE_ONCE -> AppIcons.repeatOne
            else -> AppIcons.repeatAll
        }

        QuickAction.EQUALIZER -> AppIcons.equalizer
        QuickAction.MUTE -> if (muted) AppIcons.volumeOff else AppIcons.volumeUp
        QuickAction.DARK_MODE -> if (isDark) AppIcons.lightMode else AppIcons.darkMode
        QuickAction.MORE -> AppIcons.moreHorizontal
    }

    val tint = when (action) {
        QuickAction.REPEAT -> if (playMode.isLooping) on else MaterialTheme.colorScheme.onSurfaceVariant
        QuickAction.MUTE -> if (muted) on else off
        QuickAction.DARK_MODE -> if (isDark) on else off
        // 均衡器与更多操作没有开关语义，保持中性色，避免主色被 4 个图标摊薄
        else -> off
    }

    val description = when (action) {
        QuickAction.REPEAT -> stringResource(R.string.quick_action_repeat)
        QuickAction.EQUALIZER -> stringResource(R.string.quick_action_equalizer)
        QuickAction.MUTE -> stringResource(
            if (muted) R.string.quick_action_unmute else R.string.quick_action_mute
        )
        QuickAction.DARK_MODE -> stringResource(
            if (isDark) R.string.quick_action_switch_to_light else R.string.quick_action_switch_to_dark
        )
        QuickAction.MORE -> stringResource(R.string.quick_action_more)
    }

    IconButton(onClick = { onClick(action) }) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(Size.iconNormal)
        )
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

/** 64dp 主播放键：同一套长按语义，只是尺寸与配色不同 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BigPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPressEnd: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    ObservePressEnd(interaction, onPressEnd)
    Box(
        modifier = Modifier
            .size(Size.playButton)
            // 主播放键是全页最重要的动作，缩放最明显；长按连播期间保持按下态，符合"还在按"的直觉
            .pressScale(pressedScale = 0.92f)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isPlaying) AppIcons.pause else AppIcons.play,
            contentDescription = stringResource(if (isPlaying) R.string.action_pause else R.string.action_play),
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(32.dp)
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
 * 播放页四向滑动。按主轴判定方向（|dx| 与 |dy| 比大小），阈值 48dp：
 * 小于这个距离基本是误触，真机上会变成"想滚动却切了歌"。
 */
private fun Modifier.playerSwipeGestures(
    bindings: Map<GestureId, GestureAction>,
    onSwipe: (GestureId) -> Unit
): Modifier = pointerInput(bindings) {
    val threshold = 48.dp.toPx()
    var dx = 0f
    var dy = 0f
    detectDragGestures(
        onDragStart = {
            dx = 0f
            dy = 0f
        },
        onDrag = { change, amount ->
            dx += amount.x
            dy += amount.y
            change.consume()
        },
        onDragEnd = {
            val horizontal = abs(dx) > abs(dy)
            when {
                horizontal && dx >= threshold -> onSwipe(GestureId.SWIPE_RIGHT)
                horizontal && dx <= -threshold -> onSwipe(GestureId.SWIPE_LEFT)
                !horizontal && dy >= threshold -> onSwipe(GestureId.SWIPE_DOWN)
                !horizontal && dy <= -threshold -> onSwipe(GestureId.SWIPE_UP)
            }
        }
    )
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
            modifier = Modifier.fillMaxWidth()
        )

        // A-B 区间：半透明覆盖 + 两个向下标记。画在轨道之上、气泡之下——
        // 气泡是拖动时的临时提示，被区间色盖住会看不清落点。
        if (abA != null && durationMs > 0L) {
            AbLoopOverlay(
                aFraction = (abA.toFloat() / durationMs).coerceIn(0f, 1f),
                bFraction = abB?.let { (it.toFloat() / durationMs).coerceIn(0f, 1f) },
                thumbPx = thumbPx,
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
                    .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f))
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = TimeFormatter.duration((clamped * durationMs).roundToLong()),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.inverseOnSurface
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
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val flagColor = MaterialTheme.colorScheme.primary
    val letterColor = MaterialTheme.colorScheme.onPrimary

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
                lineTo(left + flagW, top + flagH - r)
                quadraticTo(left + flagW, top + flagH, left + flagW - r, top + flagH)
                lineTo(cx + 3.dp.toPx(), top + flagH)
                lineTo(cx, top + flagH + tipH)
                lineTo(cx - 3.dp.toPx(), top + flagH)
                lineTo(left + r, top + flagH)
                quadraticTo(left, top + flagH, left, top + flagH - r)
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
