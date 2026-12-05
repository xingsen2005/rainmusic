package com.xingsen.rainmusic.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.xingsen.rainmusic.data.AudioConfig
import com.xingsen.rainmusic.data.PlayMode
import com.xingsen.rainmusic.data.PlayStatsRepository
import com.xingsen.rainmusic.data.ReplayGainRepository
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow

/**
 * 播放控制器：封装 MediaController 连接与所有播放操作。
 *
 * - Media3 Player 是播放唯一事实源；本类监听其事件，映射为 QueueState 供 UI 只读。
 * - 连接建立后由 UI 首次调用 play() 触发 MediaSessionService 启动（Android 17 WIU）。
 */
class PlaybackController(private val context: Context) {

    private val _queue = MutableStateFlow(QueueState())
    val queue: StateFlow<QueueState> = _queue.asStateFlow()

    /** 只用来读写"播放模式"这一项偏好；DataStore 是进程内单例，多实例不会冲突 */
    private val settings = SettingsRepository(context)

    /** 播放次数统计（统计数据页的数据来源） */
    private val stats = PlayStatsRepository(context)

    /** ReplayGain 标签读取（音量均衡） */
    private val replayGain = ReplayGainRepository(context)

    /** 音频设置快照：淡入淡出与音量均衡都只影响运行期行为，不进 QueueState */
    private var audioConfig = AudioConfig.Default

    /** ReplayGain 换算出的线性增益（1.0 = 不调整） */
    private var gainLinear = 1f

    /** 淡入淡出的包络系数，与 gainLinear 相乘得到最终音量 */
    private var fadeFactor = 1f

    /** 期望音量：用于区分"我们自己写的音量"与"外部改的音量" */
    private var expectedVolume = 1f

    private var volumeJob: Job? = null

    /**
     * 上一次已经计过数的歌曲 id。
     *
     * 用 [onIsPlayingChanged] 而不是 `onMediaItemTransition` 计数：后者在
     * `setMediaItems` 建队列、拖动进度条、列表变更时都会触发，会把"还没播"的歌算进统计。
     * 反过来，同一首暂停后继续播不应该再计一次，所以这里记住已计数的 id 做去重。
     */
    private var lastCountedSongId: Long? = null

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    /**
     * 连接建立前到达的动作队列。
     *
     * 桌面快捷方式冷启动时 Activity 先起来，MediaController 还在异步连服务，
     * 此时直接调 togglePlayPause()/next() 会打在 null 上被静默丢弃。
     */
    private val pendingActions = mutableListOf<() -> Unit>()
    private var localSongs: List<Song> = emptyList()
    private val scope = CoroutineScope(Dispatchers.Main)
    private var progressJob: Job? = null

    /** 静音状态。Player 的 volume 会随服务存活，所以连接时按实际音量回填，避免标志位过期 */
    private var muted = false

    /** 5 档播放模式。repeatMode + shuffle 表达不了"单曲播放"，所以由本类持有 */
    private var playMode = PlayMode.LIST_LOOP

    /** 是否已经从 DataStore 恢复过播放模式；用户先动了手就别再被异步读盘覆盖 */
    private var playModeRestored = false

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            publish()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) countPlayOnce()
            publish()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            publish()
            // 换歌就换增益，否则上一首的 -8dB 会继续压着这一首
            refreshReplayGain()
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                fadeInForNewTrack()
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            publish()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            publish()
        }

        override fun onVolumeChanged(volume: Float) {
            // 只有"不是我们刚写的那个值"才算外部改动（通知栏、蓝牙耳机、系统音量面板）。
            // 直接用 volume == 0 判断会把淡出过程中的 0 误判成用户静音，
            // 之后播放就一直停在 0 音量上。
            if (abs(volume - expectedVolume) > 0.005f) {
                muted = volume == 0f
                expectedVolume = volume
            }
            publish()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            // 「单曲播放」的实现：映射到 repeatMode=ONE，本曲播完 Media3 会无缝回到自身，
            // 在这个瞬间暂停并归零，用户看到的就是"播完即停"。
            // 用「列表循环」那一档不会走到这里，所以不会误伤正常循环。
            val loopedSameItem = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION &&
                newPosition.mediaItemIndex == oldPosition.mediaItemIndex
            if (playMode == PlayMode.SINGLE_ONCE && loopedSameItem) {
                controller?.let { c ->
                    c.pause()
                    c.seekTo(0L)
                }
                return
            }
            publish()
        }
    }

    init {
        // 音频设置变化要立刻反映到音量上：改「音量均衡」开关不该等下一首歌才生效。
        // 输出后端与采样率由 MusicService 自己监听（需要重建播放器），这里不掺和。
        scope.launch {
            settings.state.collect { state ->
                val previous = audioConfig
                audioConfig = state.audio
                if (previous.replayGainEnabled != audioConfig.replayGainEnabled) {
                    refreshReplayGain()
                }
                if (previous.fadeOnPause && !audioConfig.fadeOnPause) {
                    // 关掉淡入淡出时可能正停在 0 音量上，必须把包络拉回满值
                    cancelFade()
                    fadeFactor = 1f
                    applyVolume()
                }
            }
        }
    }

    // ---------- 音量：ReplayGain × 淡入淡出 × 静音 ----------

    /**
     * 音量 = 静音? 0 : 增益 × 包络。
     *
     * 统一在这里算，是因为三个来源会互相打架：ReplayGain 每首歌不同、淡入淡出是毫秒级动画、
     * 静音是用户意图。任何一处直接写 `player.volume` 都会把另外两个覆盖掉。
     */
    private fun applyVolume() {
        val c = controller ?: return
        val target = if (muted) 0f else (gainLinear * fadeFactor).coerceIn(0f, 1f)
        expectedVolume = target
        if (abs(c.volume - target) > 0.001f) c.volume = target
    }

    /** 读取当前歌曲的 ReplayGain 并换算成线性增益；无标签或关闭时归 1 */
    private fun refreshReplayGain() {
        val mediaId = controller?.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        val song = localSongs.firstOrNull { it.id == mediaId } ?: return
        if (!audioConfig.replayGainEnabled) {
            gainLinear = 1f
            applyVolume()
            return
        }
        scope.launch {
            val db = replayGain.gainDb(song) ?: 0f
            // 读盘期间可能已经切歌了，别把上一首的增益盖到这一首上
            if (controller?.currentMediaItem?.mediaId?.toLongOrNull() != mediaId) return@launch
            gainLinear = 10f.pow(db / 20f).coerceIn(MIN_GAIN, MAX_GAIN)
            applyVolume()
        }
    }

    private fun cancelFade() {
        volumeJob?.cancel()
        volumeJob = null
    }

    /** 线性淡入淡出；[onDone] 在包络落定后执行（静音标志也会在这里被复位） */
    private fun animateFadeTo(target: Float, durationMs: Int, onDone: (() -> Unit)? = null) {
        cancelFade()
        if (durationMs <= 0) {
            fadeFactor = target
            applyVolume()
            onDone?.invoke()
            return
        }
        volumeJob = scope.launch {
            val start = fadeFactor
            val steps = (durationMs / FADE_STEP_MS).coerceAtLeast(1).toInt()
            for (step in 1..steps) {
                fadeFactor = start + (target - start) * step / steps
                applyVolume()
                delay(FADE_STEP_MS)
            }
            fadeFactor = target
            applyVolume()
            onDone?.invoke()
        }
    }

    /** 切歌后的淡入；暂停态切歌不动音量，免得恢复播放时从 0 起 */
    private fun fadeInForNewTrack() {
        if (!audioConfig.fadeOnTrackChange || muted) {
            fadeFactor = 1f
            applyVolume()
            return
        }
        fadeFactor = 0f
        animateFadeTo(1f, AudioConfig.FADE_MS)
    }

    /** 手动切歌：先淡出再切，切完由 transition 回调负责淡入 */
    private fun skipWithFade(action: () -> Unit) {
        val c = controller ?: return
        if (!audioConfig.fadeOnTrackChange || muted || !c.isPlaying) {
            action()
            return
        }
        animateFadeTo(0f, AudioConfig.SKIP_FADE_MS) {
            action()
            // 队列只有一首时不会触发 transition，包络会一直停在 0，必须兜底拉回来
            scope.launch {
                delay(FALLBACK_RESTORE_MS)
                if (fadeFactor == 0f) animateFadeTo(1f, AudioConfig.FADE_MS)
            }
        }
    }

    fun pauseWithFade() {
        val c = controller ?: return
        if (!audioConfig.fadeOnPause || muted || !c.isPlaying) {
            c.pause()
            return
        }
        val wasMuted = muted
        animateFadeTo(0f, AudioConfig.FADE_MS) {
            c.pause()
            // 淡出到 0 不等于用户想静音：把意图复位，否则下次播放永远没声音
            muted = wasMuted
        }
    }

    fun playWithFade() {
        val c = controller ?: return
        if (!audioConfig.fadeOnPause || muted) {
            c.play()
            return
        }
        fadeFactor = 0f
        applyVolume()
        c.play()
        animateFadeTo(1f, AudioConfig.FADE_MS)
    }

    /** 建立与服务的连接。应在 Activity 生命周期中调用一次。 */
    fun connect() {
        if (controllerFuture != null) return
        val sessionToken = SessionToken(
            context,
            ComponentName(context, MusicService::class.java)
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        future.addListener(
            {
                try {
                    val mediaController = future.get()
                    controller = mediaController
                    mediaController.addListener(listener)
                    // 进程重建后服务里的 Player 可能仍是静音状态，按实际音量回填标志位
                    muted = mediaController.volume == 0f
                    expectedVolume = mediaController.volume
                    startProgressPolling()
                    publish()
                    restorePlayMode()
                    refreshReplayGain()
                    // 队列就绪后再执行冷启动时排队的快捷动作
                    val queued = pendingActions.toList()
                    pendingActions.clear()
                    queued.forEach { runCatching { it() } }
                } catch (_: Exception) {
                    // 服务尚未就绪或未授权：UI 显示空态，不阻断应用启动
                }
            },
            MoreExecutors.directExecutor()
        )
        controllerFuture = future
    }

    /** 从 DataStore 恢复上次的播放模式（只在用户还没手动改过时生效） */
    private fun restorePlayMode() {
        scope.launch {
            val stored = settings.playMode.first()
            if (!playModeRestored) {
                playMode = stored
                applyPlayMode()
                playModeRestored = true
                publish()
            }
        }
    }

    /** 断开连接（Activity 销毁时调用） */
    fun release() {
        progressJob?.cancel()
        progressJob = null
        pendingActions.clear()
        controller?.removeListener(listener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    /** 播放进度轮询：Player 事件不携带 position 变化，UI 进度条依赖此定时刷新 */
    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                delay(500)
                publish()
            }
        }
    }

    /**
     * 连接就绪后执行 [action]；已经连上就立即执行。
     * 供桌面快捷方式在冷启动路径上安全调用。
     */
    fun runWhenConnected(action: () -> Unit) {
        if (controller != null) action() else pendingActions += action
    }

    /** 从列表页发起播放：设置队列并从指定位置开始 */
    fun play(songs: List<Song>, startIndex: Int) {
        localSongs = songs
        val mediaController = controller ?: return
        mediaController.setMediaItems(songs.map(MediaItemMapper::toMediaItem), startIndex, 0L)
        mediaController.prepare()
        if (audioConfig.fadeOnPause && !muted) {
            fadeFactor = 0f
            applyVolume()
        }
        mediaController.play()
        if (audioConfig.fadeOnPause && !muted) animateFadeTo(1f, AudioConfig.FADE_MS)
        refreshReplayGain()
        publish()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) pauseWithFade() else playWithFade()
    }

    fun next() = skipWithFade { controller?.seekToNextMediaItem() }
    fun previous() = skipWithFade { controller?.seekToPreviousMediaItem() }
    fun seekTo(positionMs: Long) = controller?.seekTo(positionMs)
    fun pause() = pauseWithFade()

    /**
     * 静音开关：走 ExoPlayer 的 volume 而不是暂停——用户要的是"没声音但进度继续走"。
     * 返回切换后的状态。
     *
     * `muted` 是唯一权威：外部改动由 [listener] 的 `onVolumeChanged` 回填，
     * 音量本身则统一由 [applyVolume] 按「静音 × 增益 × 包络」重算，
     * 否则一静音就会把 ReplayGain 和淡入淡出的状态一起踩掉。
     */
    fun toggleMute(): Boolean {
        if (controller == null) return muted
        muted = !muted
        applyVolume()
        publish()
        return muted
    }

    /** 随机下一曲：在当前队列里挑一首非当前的歌，队列不足 2 首时退化为顺序切歌 */
    fun playRandomNext() {
        val c = controller ?: return
        if (localSongs.size < 2) {
            c.seekToNextMediaItem()
            return
        }
        val current = c.currentMediaItemIndex
        var target = current
        while (target == current) {
            target = localSongs.indices.random()
        }
        c.seekToDefaultPosition(target)
        c.play()
    }

    // ---------- 播放模式 ----------

    /** 点一下切到下一档，返回切换后的模式（调用方用它弹提示） */
    fun cyclePlayMode(): PlayMode {
        val next = playMode.next()
        setPlayMode(next)
        return next
    }

    fun setPlayMode(mode: PlayMode) {
        playMode = mode
        playModeRestored = true
        applyPlayMode()
        publish()
        scope.launch { settings.setPlayMode(mode) }
    }

    /**
     * 5 档模式 → Media3 的两个开关。
     *
     * | 模式 | repeatMode | shuffle |
     * | --- | --- | --- |
     * | 列表循环 | ALL | off |
     * | 随机播放 | ALL | on |
     * | 单曲循环 | ONE | off |
     * | 列表播放 | OFF | off |
     * | 单曲播放 | ONE | off | ← 播完由 onPositionDiscontinuity 拦停
     */
    private fun applyPlayMode() {
        val c = controller ?: return
        val targetRepeat = when (playMode) {
            PlayMode.LIST_LOOP, PlayMode.SHUFFLE -> Player.REPEAT_MODE_ALL
            PlayMode.SINGLE_LOOP, PlayMode.SINGLE_ONCE -> Player.REPEAT_MODE_ONE
            PlayMode.LIST_ONCE -> Player.REPEAT_MODE_OFF
        }
        val targetShuffle = playMode == PlayMode.SHUFFLE
        if (c.repeatMode != targetRepeat) c.repeatMode = targetRepeat
        if (c.shuffleModeEnabled != targetShuffle) c.shuffleModeEnabled = targetShuffle
    }

    /** 将歌曲插入当前队列的下一首播放 */
    fun playNext(song: Song) {
        val c = controller ?: return
        val index = c.currentMediaItemIndex
        c.addMediaItem(index + 1, MediaItemMapper.toMediaItem(song))
        localSongs = localSongs.toMutableList().also { it.add(index + 1, song) }
        publish()
    }

    /** 用本地库按 mediaId 回查歌曲信息（MediaItem 只携带展示元数据） */
    fun snapshotSongs(songs: List<Song>) {
        localSongs = songs
        publish()
        // 冷启动时队列先恢复、媒体库后扫描完，此时才拿得到 Song，需要补一次增益
        refreshReplayGain()
    }

    /** 给当前曲目记一次播放；同一首连续播放期间只记一次 */
    private fun countPlayOnce() {
        val id = controller?.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        if (id == lastCountedSongId) return
        lastCountedSongId = id
        scope.launch { stats.recordPlay(id) }
    }

    private fun publish() {        val c = controller ?: return
        val currentMediaId = c.currentMediaItem?.mediaId?.toLongOrNull()
        val index = if (currentMediaId != null) {
            localSongs.indexOfFirst { it.id == currentMediaId }.takeIf { it >= 0 } ?: c.currentMediaItemIndex
        } else {
            c.currentMediaItemIndex
        }
        _queue.value = QueueState(
            songs = localSongs,
            currentIndex = index,
            playMode = playMode,
            isPlaying = c.isPlaying,
            muted = muted,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = if (c.duration == C.TIME_UNSET) 0L else c.duration
        )
    }

    private companion object {
        /** 增益下限：ReplayGain 极端值（-30dB）会把歌压到听不见，留个头 */
        const val MIN_GAIN = 0.05f

        /** 上限：Player.volume 最大 1.0，正增益只能在 1.0 以内生效，这里留着给未来接 AudioProcessor 用 */
        const val MAX_GAIN = 4f

        const val FADE_STEP_MS = 16L

        /** 单曲队列手动切歌后没有 transition，等这么久仍停在 0 就把音量拉回来 */
        const val FALLBACK_RESTORE_MS = 220L
    }
}
