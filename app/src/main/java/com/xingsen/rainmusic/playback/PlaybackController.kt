package com.xingsen.rainmusic.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.common.AppSnackbar
import com.xingsen.rainmusic.data.AudioConfig
import com.xingsen.rainmusic.data.PlayMode
import com.xingsen.rainmusic.data.PlayStatsRepository
import com.xingsen.rainmusic.data.ReplayGainRepository
import com.xingsen.rainmusic.data.PlaybackMemoryRepository
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private val settings = SettingsRepository.get(context)

    /** 「上次听到哪儿」：冷启动恢复位置用 */
    private val memory = PlaybackMemoryRepository(context)

    /** 位置写盘的防抖任务：切歌/暂停会连着来好几条事件，只要最后一条 */
    private var memoryJob: Job? = null

    /** 「每个列表上次播到哪首」的写盘防抖，与 [memoryJob] 分开调度 */
    private var lastListSaveJob: Job? = null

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

    /**
     * 连接建立前用户点的歌（列表点击 / 快捷方式等）。
     *
     * 以前 `play()` 在 `controller == null` 时直接静默 return：服务端把 session 构建挪到
     * 后台后，连接可能晚几百毫秒（甚至首次失败要重连），这段时间里点的歌**完全没有反应**。
     * 现在先把请求记下来，`connect()` 成功后立刻补执行。
     */
    private data class PendingPlay(val songs: List<Song>, val startIndex: Int, val listId: String?)

    /** 连接建立前收到的冷启动恢复请求（与 [PendingPlay] 分开：用户点歌优先于恢复） */
    private data class PendingRestore(
        val songs: List<Song>,
        val startIndex: Int,
        val positionMs: Long,
        val listId: String?
    )

    private var pendingPlay: PendingPlay? = null
    private var pendingRestore: PendingRestore? = null

    /**
     * 连接重试状态。
     *
     * Media3 的 `MediaController` 连接失败后**不会自动重试**；服务端在 session 建好前
     * `onGetSession` 会返回 null（不能阻塞主线程等待），所以这里必须自己带退避重连。
     * [connectGeneration] 用来丢弃 release() 之后才回来的旧连接回调。
     */
    private var reconnectJob: Job? = null
    private var reconnectAttempts = 0
    private var connectGeneration = 0


    /**
     * [localSongs] 的 id → 下标索引。
     *
     * `publish()` 每 500ms 被心跳调用一次，原先用 `indexOfFirst` 线性扫全队列；
     * 队列有变动时重建这份 Map，之后每次查当前曲目下标都是 O(1)。
     */
    private val localIndexById = HashMap<Long, Int>()

    private fun setLocalSongs(songs: List<Song>) {
        localSongs = songs
        localIndexById.clear()
        for (i in songs.indices) localIndexById.putIfAbsent(songs[i].id, i)
    }

    /**
     * SupervisorJob 子协程：单个任务失败不会拖垮其它任务；
     * 整个 scope 在 [release] 时取消，避免 Activity 重建后残留的心跳/写盘协程泄漏。
     */
    private var scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var progressJob: Job? = null
    private var settingsJob: Job? = null
    private var heartbeatJob: Job? = null

    /** 静音状态。Player 的 volume 会随服务存活，所以连接时按实际音量回填，避免标志位过期 */
    private var muted = false

    /** 5 档播放模式。repeatMode + shuffle 表达不了"单曲播放"，所以由本类持有 */
    private var playMode = PlayMode.LIST_LOOP

    /**
     * 当前队列来自哪个列表（默认列表 / 自建列表的 id）。
     *
     * 每个列表要各自记住"上次播到哪首"：在 A 列表播了甲、去 B 列表播了乙，
     * 切回 A 时列表要能定位到甲，而不是整页没有焦点。
     * 为 null 表示队列不是从列表页建的（快捷方式冷启动等），此时不做按列表的记忆。
     */
    private var activeListId: String? = null

    /** 是否已经从 DataStore 恢复过播放模式；用户先动了手就别再被异步读盘覆盖 */
    private var playModeRestored = false

    // ---------- A-B 循环 ----------
    private var abA: Long? = null
    private var abB: Long? = null
    private var abLooping = false
    private var abJob: Job? = null

    // ---------- 倒放 ----------
    /**
     * 进入倒放前的现场：倒放是"临时把队列换成一首倒序 WAV"，
     * 退出时必须能原样换回来（原队列、原下标、换算出的原位置、当时在不在播）。
     */
    private var reverseSnapshot: ReverseSnapshot? = null
    private var reversing = false
    private var reversePreparing = false

    /**
     * 倒放的现场快照。
     *
     * 位置存的是**原曲时间轴**上的位置，退出时直接拿它 seek 回去，
     * 不用再从倒放进度反算一次（少一次符号错误的机会）。
     */
    private data class ReverseSnapshot(
        val songs: List<Song>,
        val index: Int,
        val positionMs: Long,
        val repeatMode: Int
    )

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
            // 换了歌，上一首的 A-B 区间就没有意义了（位置完全不同），直接清掉。
            // 倒放本身也是靠 setMediaItems 换曲目，但那是 PLAYLIST_CHANGED，不算切歌。
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                if (abA != null || abB != null || abLooping) {
                    abA = null
                    abB = null
                    stopAbLoop()
                    publish()
                }
            }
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

    /** 常驻任务：音频设置监听 + 心跳落盘（绑定在 [scope] 上，release 时随 scope 一起取消） */
    private fun bindScope() {
        // 音频设置变化要立刻反映到音量上：改「音量均衡」开关不该等下一首歌才生效。
        // 输出后端与采样率由 MusicService 自己监听（需要重建播放器），这里不掺和。
        settingsJob = scope.launch {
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

        // 心跳落盘：一首歌连放十几分钟不会产生任何播放器事件，
        // 只靠事件驱动的防抖保存，被杀进程时会退回到这首歌开头
        heartbeatJob = scope.launch {
            while (true) {
                delay(MEMORY_HEARTBEAT_MS)
                val c = controller ?: continue
                if (!c.isPlaying) continue
                val songId = c.currentMediaItem?.mediaId?.toLongOrNull() ?: continue
                memory.save(songId, c.currentPosition.coerceAtLeast(0L))
                activeListId?.let { memory.saveLastSongFor(it, songId) }
            }
        }
    }

    init {
        bindScope()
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
        val song = localIndexById[mediaId]?.let { localSongs.getOrNull(it) } ?: return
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
        if (controller != null || controllerFuture != null) return
        val generation = ++connectGeneration
        val sessionToken = SessionToken(
            context,
            ComponentName(context, MusicService::class.java)
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        // 先记下 future 再挂 listener：listener 在 directExecutor 上可能同步回调，
        // 反过来的话赋值会把回调里清理好的 null 又写回成非空，之后再也重连不了
        controllerFuture = future
        future.addListener(
            {
                if (generation != connectGeneration) {
                    // 已经 release() 或开始了新一轮连接：丢弃这次结果
                    if (controllerFuture === future) controllerFuture = null
                    runCatching { MediaController.releaseFuture(future) }
                    return@addListener
                }
                try {
                    val mediaController = future.get()
                    controllerFuture = null
                    controller = mediaController
                    reconnectAttempts = 0
                    mediaController.addListener(listener)
                    // 进程重建后服务里的 Player 可能仍是静音状态，按实际音量回填标志位
                    muted = mediaController.volume == 0f
                    expectedVolume = mediaController.volume
                    startProgressPolling()
                    publish()
                    restorePlayMode()
                    refreshReplayGain()
                    // 连接期间排队的动作与点歌请求，连上后按顺序补执行
                    dispatchPendingWork()
                } catch (e: Exception) {
                    // 服务端 session 还没建好（onGetSession 返回 null）时这里会失败：
                    // 不能静默吞掉，也不能就此放弃——带退避重连，等 session 就绪自然接上。
                    Log.w(
                        TAG,
                        "连接 MediaSession 失败（第 ${reconnectAttempts + 1} 次尝试），稍后重试",
                        e
                    )
                    if (controllerFuture === future) controllerFuture = null
                    runCatching { MediaController.releaseFuture(future) }
                    scheduleReconnect()
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    /** 连接成功后把连接期间排队的请求补执行：先快捷动作，再点歌，最后冷启动恢复 */
    private fun dispatchPendingWork() {
        val queued = pendingActions.toList()
        pendingActions.clear()
        queued.forEach { runCatching { it() } }

        val playRequest = pendingPlay
        pendingPlay = null
        if (playRequest != null) {
            play(playRequest.songs, playRequest.startIndex, playRequest.listId)
            pendingRestore = null
            return
        }
        val restoreRequest = pendingRestore
        pendingRestore = null
        if (restoreRequest != null) {
            restore(
                restoreRequest.songs,
                restoreRequest.startIndex,
                restoreRequest.positionMs,
                restoreRequest.listId
            )
        }
    }

    /** 连接失败后按退避节奏重连；[MAX_CONNECT_ATTEMPTS] 次仍失败就停下，等用户点歌时再唤醒 */
    private fun scheduleReconnect() {
        if (controller != null) return
        if (reconnectAttempts >= MAX_CONNECT_ATTEMPTS) {
            Log.w(TAG, "MediaSession 连续 $MAX_CONNECT_ATTEMPTS 次连接失败，等待下次播放操作再重连")
            return
        }
        reconnectAttempts++
        val waitMs = (CONNECT_RETRY_BASE_MS * reconnectAttempts).coerceAtMost(CONNECT_RETRY_MAX_MS)
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(waitMs)
            reconnectJob = null
            connect()
        }
    }

    /** 立即发起一次连接（有请求在途时不动；退避等待中则取消等待马上连） */
    private fun connectIfNeeded() {
        if (controller != null || controllerFuture != null) return
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectAttempts = 0
        connect()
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
        // 先断开播放器，再取消所有协程：心跳/设置监听/防抖写盘/淡入淡出/A-B 循环都挂在 scope 上
        progressJob?.cancel()
        progressJob = null
        pendingActions.clear()
        pendingPlay = null
        pendingRestore = null
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectAttempts = 0
        // 让还在路上的连接回调作废（release 之后不应该再重连）
        connectGeneration++
        memoryJob?.cancel()
        memoryJob = null
        lastListSaveJob?.cancel()
        lastListSaveJob = null
        volumeJob?.cancel()
        volumeJob = null
        abJob?.cancel()
        abJob = null
        abLooping = false
        pendingMediaBuild?.cancel()
        pendingMediaBuild = null
        queueToken++
        // T-MEM-03：整个 scope 也要取消——否则挂在 scope 上的常驻任务（settingsJob 的
        // `settings.state.collect`、heartbeatJob 的 while(true)、release 期间新 launch 的协程）
        // 永远不会结束，Activity 重建一次就多泄漏一份。cancel 后再换一个新 scope 供 connect 复用。
        scope.cancel()
        scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        settingsJob?.cancel()
        settingsJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        bindScope()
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
        play(songs, startIndex, listId = null)
    }

    /**
     * 从某个列表发起播放。
     *
     * [listId] 用来做"每个列表各自记住上次播到哪首"——播放过程中切歌（含自动接下一首）
     * 都会经 [scheduleMemorySave] 落盘，靠的就是这里记下的列表身份。
     * 传 null 表示队列与任何列表无关（桌面快捷方式、搜索结果等），此时不做按列表记忆。
     */
    fun play(songs: List<Song>, startIndex: Int, listId: String?) {
        setLocalSongs(songs)
        activeListId = listId
        val mediaController = controller
        if (mediaController == null) {
            // 连接还没建立（服务还在后台建 session / 正在退避重连）：把这次点歌记下来并
            // 立刻重连，连上后补执行。以前这里 `?: return` 静默丢弃 —— 用户看到的就是
            // "点了歌没反应"。
            pendingPlay = PendingPlay(songs, startIndex, listId)
            connectIfNeeded()
            Log.d(TAG, "play() 时 MediaController 尚未就绪，已排队等连接后执行（songs=${songs.size}）")
            return
        }
        pendingPlay = null
        val safeStart = startIndex.coerceIn(0, (songs.size - 1).coerceAtLeast(0))
        // 队列整份替换（全库可能几千首）挪到后台线程构造 MediaItem 列表，
        // 回主线程再 setMediaItems/play；避免点歌时主线程卡一下。
        // 若后台构造期间又有新的 play() 发起，旧的这次直接作废。
        val token = ++queueToken
        pendingMediaBuild?.cancel()
        pendingMediaBuild = scope.launch {
            val items = withContext(Dispatchers.Default) { songs.map(MediaItemMapper::toMediaItem) }
            if (token != queueToken) return@launch
            // F-06b：让点击那一帧先提交（播放页首次组合 / 转场），下一帧再下发 631 项队列。
            // 这里**不能**用 withFrameNanos：controller 的作用域只有 Dispatchers.Main，
            // 没有 Compose 的 MonotonicFrameClock，会直接抛异常导致点歌不出声。
            // delay(16) 是等价的"至少让出一帧"，出声只晚 ≤1 帧（不可感知）。
            delay(FRAME_YIELD_MS)
            if (token != queueToken) return@launch
            pendingMediaBuild = null
            mediaController.setMediaItems(items, safeStart, 0L)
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
    }

    /** 后台构造 MediaItem 的任务与代际号：新一代取代未完成的旧构造 */
    private var pendingMediaBuild: Job? = null
    private var queueToken = 0L

    private suspend fun buildMediaItems(songs: List<Song>): List<MediaItem> =
        withContext(Dispatchers.Default) { songs.map(MediaItemMapper::toMediaItem) }

    /**
     * 冷启动恢复：把队列建好、定位到上次那一首、跳到上次的位置，但**不自动播放**。
     *
     * 不 play 是刻意的：应用一打开就出声是最招人烦的行为之一（可能在地铁、可能在开会）。
     * 恢复的是"上次听到哪儿"，不是"接着放"。
     *
     * [positionMs] 传上次保存的位置；不传则从这首歌的开头起。
     */
    fun restore(songs: List<Song>, startIndex: Int, positionMs: Long = 0L, listId: String? = null) {
        if (songs.isEmpty()) return
        setLocalSongs(songs)
        activeListId = listId
        val c = controller
        if (c == null) {
            // 冷启动时恢复请求可能比连接更早到达：同样排队，连上后补建队列，别把它丢掉
            pendingRestore = PendingRestore(songs, startIndex, positionMs, listId)
            connectIfNeeded()
            Log.d(TAG, "restore() 时 MediaController 尚未就绪，已排队等连接后执行")
            return
        }
        pendingRestore = null
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        val token = ++queueToken
        pendingMediaBuild?.cancel()
        pendingMediaBuild = scope.launch {
            val items = withContext(Dispatchers.Default) { songs.map(MediaItemMapper::toMediaItem) }
            if (token != queueToken) return@launch
            // 与 play() 同理：冷启动恢复的 631 项队列不抢列表首帧的 deadline
            delay(FRAME_YIELD_MS)
            if (token != queueToken) return@launch
            pendingMediaBuild = null
            c.setMediaItems(items, safeIndex, positionMs.coerceAtLeast(0L))
            c.playWhenReady = false
            c.prepare()
            refreshReplayGain()
            publish()
        }
    }

    /**
     * 洗牌当前队列：打乱顺序，但当前这首**留在原地**、进度不动、播放状态不变。
     *
     * 为什么不能让"当前曲目"跟着随机换位置：用户点「随机」的意图是"接下来别按顺序放"，
     * 不是"立刻换一首"。真换了歌，正在听的这段就被打断，多数人第一反应是再点一次随机。
     */
    fun shuffleQueue() {
        val c = controller ?: return
        if (localSongs.size < 2) return
        val currentId = c.currentMediaItem?.mediaId?.toLongOrNull()
        val currentPosition = c.currentPosition.coerceAtLeast(0L)
        val wasPlaying = c.isPlaying
        val shuffled = localSongs.shuffled()
        // 当前曲目若在打乱后的列表里，用它的新下标；找不到（理论上不会）就从头
        val newIndex = shuffled.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
        setLocalSongs(shuffled)
        // 打乱本身发生在主线程（队列顺序必须立刻定下来），MediaItem 构造与 setMediaItems
        // 放在后台+主线程两段：这里直接在已有 scope 里做，避免阻塞点击事件
        val token = ++queueToken
        pendingMediaBuild?.cancel()
        pendingMediaBuild = scope.launch {
            val items = withContext(Dispatchers.Default) { shuffled.map(MediaItemMapper::toMediaItem) }
            if (token != queueToken) return@launch
            pendingMediaBuild = null
            c.setMediaItems(items, newIndex, currentPosition)
            c.prepare()
            if (wasPlaying) c.play()
            publish()
        }
        publish()
    }

    fun togglePlayPause() {
        val c = controller
        if (c == null) {
            // 连接未就绪时点播放键同样不能丢：排队等连接后执行（并主动重连）
            runWhenConnected { togglePlayPause() }
            connectIfNeeded()
            return
        }
        if (c.isPlaying) pauseWithFade() else playWithFade()
    }

    /**
     * 按给定的新列表顺序重建队列，**保住正在播的那一首与它的进度**。
     *
     * 与 [shuffleQueue] 的区别：那个自己打乱，这个接受外部给好的顺序——
     * 因为洗牌要在列表页可见地发生（用户看得见列表变了），队列必须跟着同一份顺序走。
     * 若当前曲目不在新列表里（换了列表 / 歌被删），从第 0 首开始、不自动播。
     */
    fun playListShuffled(songs: List<Song>, listId: String?) {
        if (songs.isEmpty()) return
        val c = controller ?: return
        val currentId = c.currentMediaItem?.mediaId?.toLongOrNull()
        val currentPosition = c.currentPosition.coerceAtLeast(0L)
        val wasPlaying = c.isPlaying
        val newIndex = songs.indexOfFirst { it.id == currentId }
        setLocalSongs(songs)
        activeListId = listId
        val token = ++queueToken
        pendingMediaBuild?.cancel()
        pendingMediaBuild = scope.launch {
            val items = withContext(Dispatchers.Default) { songs.map(MediaItemMapper::toMediaItem) }
            if (token != queueToken) return@launch
            pendingMediaBuild = null
            c.setMediaItems(items, if (newIndex >= 0) newIndex else 0, currentPosition)
            c.prepare()
            if (wasPlaying && newIndex >= 0) c.play()
            publish()
        }
        publish()
    }

    fun next() {
        // 连接还没就绪时切歌同样不能丢：排队等连接建立后执行（与 play()/togglePlayPause() 一致）
        if (controller == null) {
            runWhenConnected { next() }
            connectIfNeeded()
            return
        }
        skipWithFade {
            leaveReverseIfNeeded()
            controller?.seekToNextMediaItem()
        }
    }
    fun previous() {
        if (controller == null) {
            runWhenConnected { previous() }
            connectIfNeeded()
            return
        }
        skipWithFade {
            leaveReverseIfNeeded()
            controller?.seekToPreviousMediaItem()
        }
    }

    /**
     * 跳转（界面时间轴）。
     *
     * 倒放时音频是倒着放的，播放器内部的 position 与用户看到的进度是互补的
     * （内部 0 = 原曲末尾），所以这里必须换算一次再往下发，否则拖进度条会跳反。
     */
    fun seekTo(positionMs: Long) {
        val c = controller ?: return
        val target = if (reversing) {
            val d = displayDuration(c)
            if (d > 0) (d - positionMs).coerceIn(0L, d) else 0L
        } else {
            positionMs
        }
        c.seekTo(target)
    }

    fun pause() = pauseWithFade()

    // ---------- A-B 循环 ----------

    /** 把 A 点定在当前位置（界面时间轴） */
    fun setAbStart() {
        // 倒放期间时间轴是镜像的，标记点没有意义
        if (reversing) return
        abA = _queue.value.positionMs.coerceAtLeast(0L)
        // B 点在前就作废：负区间没有意义，留着只会让下一次点"开始"直接失败
        if ((abB ?: 0L) <= (abA ?: 0L)) abB = null
        publish()
    }

    /** 把 B 点定在当前位置；早于 A 点则拒绝并返回 false，由弹层提示 */
    fun setAbEnd(): Boolean {
        if (reversing) return false
        val a = abA ?: return false
        val now = _queue.value.positionMs
        if (now <= a + MIN_AB_GAP_MS) return false
        abB = now
        publish()
        return true
    }

    fun clearAb() {
        abA = null
        abB = null
        stopAbLoop()
        publish()
    }

    /**
     * 开始循环。
     *
     * Media3 没有"片段循环"，只能靠高频检查位置：到 B 点就 seek 回 A。
     * 80ms 的检查间隔对应最多 80ms 的越界——比用 500ms 的进度轮询准得多，
     * 又不会像 16ms 那样每秒 60 次 seek 把播放器拖累。
     */
    fun startAbLoop(): Boolean {
        if (reversing) return false
        val a = abA ?: return false
        val b = abB ?: return false
        if (b <= a + MIN_AB_GAP_MS) return false
        abLooping = true
        abJob?.cancel()
        abJob = scope.launch {
            while (true) {
                delay(AB_TICK_MS)
                val c = controller ?: break
                val now = displayPosition(c)
                val end = abB ?: break
                if (now >= end) seekTo(abA ?: a)
            }
        }
        publish()
        return true
    }

    fun stopAbLoop() {
        abJob?.cancel()
        abJob = null
        if (abLooping) {
            abLooping = false
            publish()
        }
    }

    // ---------- 倒放 ----------

    /**
     * 开关倒放。
     *
     * 开启：把当前曲目解码成倒序 WAV，再把队列临时换成这一首（mediaId 不变，
     * 队列身份、封面、通知栏文案都不动），从"原位置的镜像点"开始放。
     * 关闭：换回原队列，seek 回倒放听到的位置。
     *
     * 倒放期间会临时把 repeatMode 关掉：倒放文件放到头（原曲开头）就停，
     * 否则列表循环会让它无限倒着转。
     */
    fun toggleReverse() {
        val c = controller ?: return
        if (reversing) {
            leaveReverse()
            return
        }
        if (reversePreparing) return
        val song = _queue.value.currentSong() ?: return
        val duration = displayDuration(c)
        if (duration <= 0L) return

        // A-B 的两点是按原曲时间轴记的，倒放镜像后同一毫秒指向相反的音频位置。
        // 混在一起循环会卡在一个听不出意义的区间上，索性进倒放前先清掉。
        if (abA != null || abB != null || abLooping) clearAb()

        val snapshot = ReverseSnapshot(
            songs = localSongs,
            index = c.currentMediaItemIndex,
            positionMs = _queue.value.positionMs,
            repeatMode = c.repeatMode
        )
        reversePreparing = true
        publish()
        scope.launch {
            val key = "${song.id}-$duration"
            val file = ReverseAudio.reversedFile(context, song.uri, key)
            reversePreparing = false
            if (file == null) {
                publish()
                AppSnackbar.show(context, R.string.reverse_failed)
                return@launch
            }
            // 生成期间用户可能已经切歌/换了队列，现场对不上就别硬上
            if (controller == null || _queue.value.currentSong()?.id != song.id) {
                publish()
                return@launch
            }
            val wasPlaying = c.isPlaying
            reverseSnapshot = snapshot
            reversing = true
            c.repeatMode = Player.REPEAT_MODE_OFF
            val item = MediaItemMapper.toMediaItem(song)
                .buildUpon()
                .setUri(Uri.fromFile(file))
                .build()
            val startAt = (duration - snapshot.positionMs).coerceIn(0L, duration)
            c.setMediaItems(listOf(item), 0, startAt)
            c.prepare()
            if (wasPlaying) c.play()
            publish()
        }
    }

    /** 主动退出倒放（切歌、播到结尾时也走这里） */
    fun leaveReverseIfNeeded() {
        if (reversing) leaveReverse()
    }

    private fun leaveReverse() {
        val c = controller ?: return
        val snapshot = reverseSnapshot
        val wasPlaying = c.isPlaying
        val mapped = displayPosition(c)
        reversing = false
        reverseSnapshot = null
        if (snapshot != null) {
            setLocalSongs(snapshot.songs)
            scope.launch {
                runCatching {
                    val items = withContext(Dispatchers.Default) {
                        snapshot.songs.map(MediaItemMapper::toMediaItem)
                    }
                    c.setMediaItems(
                        items,
                        snapshot.index.coerceIn(0, snapshot.songs.lastIndex.coerceAtLeast(0)),
                        mapped
                    )
                    c.repeatMode = snapshot.repeatMode
                    c.prepare()
                    if (wasPlaying) c.play()
                }
            }
        }
        publish()
    }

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
        setLocalSongs(localSongs.toMutableList().also { it.add(index + 1, song) })
        publish()
    }

    /** 用本地库按 mediaId 回查歌曲信息（MediaItem 只携带展示元数据） */
    fun snapshotSongs(songs: List<Song>) {
        setLocalSongs(songs)
        publish()
        // 冷启动时队列先恢复、媒体库后扫描完，此时才拿得到 Song，需要补一次增益
        refreshReplayGain()
    }

    /** 给当前曲目记一次播放；同一首连续播放期间只记一次 */
    private fun countPlayOnce() {
        // 倒放不算一次播放：用户可能只是试一下，算进去会污染"最多播放"排行
        if (reversing) return
        val id = controller?.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        if (id == lastCountedSongId) return
        lastCountedSongId = id
        scope.launch { stats.recordPlay(id) }
    }

    /**
     * 界面看到的时长。
     *
     * 倒放文件与原曲等长，直接取播放器时长即可；`C.TIME_UNSET`（切歌瞬间）当 0。
     */
    private fun displayDuration(c: MediaController): Long =
        if (c.duration == C.TIME_UNSET) 0L else c.duration

    /**
     * 界面看到的位置。
     *
     * 倒放时播放器内部从 0 走到时长（放的是倒序波形），用户看到的时间轴是原曲的，
     * 两者互补：内部 0 → 原曲时长，内部 时长 → 原曲 0。
     */
    private fun displayPosition(c: MediaController): Long {
        val raw = c.currentPosition.coerceAtLeast(0L)
        if (!reversing) return raw
        val d = displayDuration(c)
        return if (d > 0) (d - raw).coerceIn(0L, d) else 0L
    }

    private fun publish() {
        val c = controller ?: return
        val currentMediaId = c.currentMediaItem?.mediaId?.toLongOrNull()
        val index = if (currentMediaId != null) {
            localIndexById[currentMediaId] ?: c.currentMediaItemIndex
        } else {
            c.currentMediaItemIndex
        }
        _queue.value = QueueState(
            songs = localSongs,
            currentIndex = index,
            playMode = playMode,
            isPlaying = c.isPlaying,
            muted = muted,
            positionMs = displayPosition(c),
            durationMs = displayDuration(c),
            listId = activeListId,
            abA = abA,
            abB = abB,
            abLooping = abLooping,
            reversing = reversing,
            reversePreparing = reversePreparing
        )
        scheduleMemorySave()
    }

    /**
     * 把"听到哪儿"写盘，防抖 1.5s。
     *
     * 暂停、切歌、拖动进度都会连着打好几条事件，逐条写等于反复写同一份文件；
     * 但也不能只在 `onStop` 写——进程被杀时根本走不到。
     */
    private fun scheduleMemorySave() {
        val c = controller ?: return
        // 倒放时播放器的 position 是"倒着走的"，直接存会把记忆写成镜像位置，
        // 下次冷启动就从歌尾开始播——这段本来也不该记，跳过
        if (reversing) return
        val songId = c.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        // 队列来自列表页时，同时记一份"这个列表上次播到哪首"。
        // 不复用上面的防抖 Job：全局记忆要位置，列表记忆只要 id，且切列表时要立刻生效。
        activeListId?.let { listId ->
            lastListSaveJob?.cancel()
            lastListSaveJob = scope.launch {
                delay(MEMORY_SAVE_DEBOUNCE_MS)
                memory.saveLastSongFor(listId, songId)
            }
        }
        memoryJob?.cancel()
        memoryJob = scope.launch {
            delay(MEMORY_SAVE_DEBOUNCE_MS)
            memory.save(songId, c.currentPosition.coerceAtLeast(0L))
        }
    }

    /**
     * 切到列表 [listId] 时要定位到的那首歌曲 id（可能为 null = 这个列表还没播过）。
     *
     * 走挂起函数而不是缓存：列表切换是低频动作，读一次 DataStore 的代价远小于
     * 维护一份可能与磁盘不同步的内存副本。
     */
    suspend fun lastSongIdForList(listId: String): Long? = memory.lastSongIdFor(listId)

    private companion object {
        private const val TAG = "PlaybackController"

        /** 增益下限：ReplayGain 极端值（-30dB）会把歌压到听不见，留个头 */
        const val MIN_GAIN = 0.05f

        /** 上限：Player.volume 最大 1.0，正增益只能在 1.0 以内生效，这里留着给未来接 AudioProcessor 用 */
        const val MAX_GAIN = 4f

        const val FADE_STEP_MS = 16L

        /** 单曲队列手动切歌后没有 transition，等这么久仍停在 0 就把音量拉回来 */
        const val FALLBACK_RESTORE_MS = 220L

        /** 位置写盘防抖 */
        const val MEMORY_SAVE_DEBOUNCE_MS = 1500L

        /** 长时间连续播放不会触发任何事件，靠这个心跳定期落盘 */
        const val MEMORY_HEARTBEAT_MS = 10_000L

        /** A-B 循环的检查间隔：80ms 对应最坏 80ms 越界，够听不出、也不至于拖动播放器 */
        const val AB_TICK_MS = 80L

        /** A、B 两点至少差 1 秒，否则"循环"会变成卡在同一帧上的噪音 */
        const val MIN_AB_GAP_MS = 1_000L

        /** 连接失败后的首次重连等待；之后按尝试次数线性退避，封顶 [CONNECT_RETRY_MAX_MS] */
        const val CONNECT_RETRY_BASE_MS = 120L
        const val CONNECT_RETRY_MAX_MS = 600L

        /** 自动重连的最大尝试次数（约 4 秒）；仍失败则等用户下次播放操作时再唤醒 */
        const val MAX_CONNECT_ATTEMPTS = 12

        /** 队列下发前让出一帧：约一个 60Hz 帧，120Hz 上也不会超过 1 帧的感知 */
        const val FRAME_YIELD_MS = 16L
    }
}
