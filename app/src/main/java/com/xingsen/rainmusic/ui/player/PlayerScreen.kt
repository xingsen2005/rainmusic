package com.xingsen.rainmusic.ui.player

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.xingsen.rainmusic.ui.common.LocalBottomInset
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
            onShowLyrics = { showLyrics = !showLyrics },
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = LocalBottomInset.current)
    ) {
        if (song == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.no_playing_song),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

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
                        uri = songCoverUri(song),
                        kind = CoverKind.SONG,
                        contentDescription = stringResource(R.string.action_album_art),
                        modifier = Modifier
                            .size(coverSide)
                            .clip(RoundedCornerShape(Radius.card))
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
                        Text(
                            text = song.title,
                            style = AppType.accent,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = song.displayArtist,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
                Spacer(Modifier.height(16.dp))
            }
        }

        // ── 进度 ─────────────────────────────────────────────────────────
        if (queue.durationMs > 0) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.gutterWide)
            ) {
                val fraction = queue.positionMs.toFloat() / queue.durationMs
                SeekBar(
                    fraction = if (seekFraction >= 0f) seekFraction else fraction.coerceIn(0f, 1f),
                    durationMs = queue.durationMs,
                    // 只有长按进度条绑定了「毫秒级调整」时才启用精细拖动
                    fineSeekEnabled = bindings[GestureId.LONG_PRESS_PROGRESS] == GestureAction.FINE_SEEK,
                    onSeek = { seekFraction = it },
                    onSeekFinished = {
                        controller.seekTo((seekFraction * queue.durationMs).roundToLong())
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
                        text = TimeFormatter.duration(queue.durationMs),
                        style = timeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Spacer(Modifier.height(32.dp))
        }

        Spacer(Modifier.height(4.dp))

        // ── 控制区 ───────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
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
 * 进度条：4dp 轨道 + 蓝色活动段 + 滑块。
 *
 * 三种操作并存：
 * - 点按：跳到该位置；
 * - 横向拖动：绝对定位拖动；
 * - 长按后拖动：**相对**微调，50ms/像素密度（即 1dp ≈ 50ms），用于精确对拍。
 *   长按检测用 `detectDragGesturesAfterLongPress`，与上面的拖动检测器互不抢事件：
 *   手指先移动就被普通拖动接管，先按住不动才进入精细模式。
 */
@Composable
private fun SeekBar(
    fraction: Float,
    durationMs: Long,
    fineSeekEnabled: Boolean,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    val clamped = fraction.coerceIn(0f, 1f)
    val latestFraction by rememberUpdatedState(clamped)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeek((offset.x / widthPx).coerceIn(0f, 1f))
                    onSeekFinished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false; onSeekFinished() },
                    onDragCancel = { dragging = false },
                    onHorizontalDrag = { change, _ ->
                        onSeek((change.position.x / widthPx).coerceIn(0f, 1f))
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
                        val deltaMs = (accumulated / density) * FINE_SEEK_MS_PER_DP
                        onSeek((base + deltaMs / durationMs).coerceIn(0f, 1f))
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(Size.seekTrack)
                .clip(RoundedCornerShape(Size.seekTrack / 2))
                .background(TrackBg)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(Size.seekTrack)
                .clip(RoundedCornerShape(Size.seekTrack / 2))
                .background(MaterialTheme.colorScheme.primary)
        )
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().height(28.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            val thumb = if (dragging) Size.seekThumbActive else Size.seekThumb
            Box(
                modifier = Modifier
                    .offset(x = maxWidth * clamped - thumb / 2)
                    .size(thumb)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

/** 精细拖动灵敏度：1dp 位移对应 50ms */
private const val FINE_SEEK_MS_PER_DP = 50f
