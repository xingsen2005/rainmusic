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
import com.xingsen.rainmusic.data.PlayMode
import com.xingsen.rainmusic.data.PlayStatsRepository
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
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            publish()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            publish()
        }

        override fun onVolumeChanged(volume: Float) {
            // 音量可能被通知栏、蓝牙耳机、其他应用改掉，标志位跟着实际值走
            muted = volume == 0f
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
                    startProgressPolling()
                    publish()
                    restorePlayMode()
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
        mediaController.play()
        publish()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() = controller?.seekToNextMediaItem()
    fun previous() = controller?.seekToPreviousMediaItem()
    fun seekTo(positionMs: Long) = controller?.seekTo(positionMs)
    fun pause() = controller?.pause()

    /**
     * 静音开关：走 ExoPlayer 的 volume 而不是暂停——用户要的是"没声音但进度继续走"。
     * 返回切换后的状态。
     */
    fun toggleMute(): Boolean {
        val c = controller ?: return muted
        // 以 Player 的当前音量为准推导下一个状态，而不是取反缓存的标志位：
        // 标志位会在进程重建、播放器换实例、系统音量被外部改动时变旧，
        // 一旦和服务里的实际音量脱节，就会出现"提示已静音但什么都没变"。
        muted = c.volume != 0f
        c.volume = if (muted) 0f else 1f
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
}
