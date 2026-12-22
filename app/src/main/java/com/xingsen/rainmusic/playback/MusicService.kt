package com.xingsen.rainmusic.playback

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.AudioConfig
import com.xingsen.rainmusic.data.AudioOutputFormat
import com.xingsen.rainmusic.data.AudioSampleRate
import com.xingsen.rainmusic.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 后台播放服务：ExoPlayer + MediaSession + 媒体通知。
 *
 * Android 17（targetSdk 37）合规要点：
 * - MediaSessionService 在 MediaController 建立连接（来自可见 Activity 的用户操作）时
 *   自动 startForeground(mediaPlayback)，满足 While-In-Use 豁免要求；
 * - 不做 BOOT_COMPLETE 自启；播放结束由 Media3 自动结束会话并 stopSelf；
 * - 使用 Media3 默认通知样式，避免自定义 RemoteViews 触发 Android 17 内存限制。
 *
 * 音频输出后端（AudioTrack / OpenSL ES / AAudio）与固定采样率只能在构造播放器时决定，
 * 所以设置变更时这里整体重建 ExoPlayer 并把队列与播放位置搬过去——
 * 不做"重启应用才生效"那种半吊子实现。
 */
class MusicService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())

    /** 当前播放器已经应用的（后端, 采样率），用来判断设置变化是否需要重建 */
    private var appliedOutput: Pair<AudioOutputFormat, AudioSampleRate>? = null

    override fun onCreate() {
        super.onCreate()

        val settings = SettingsRepository.get(this)

        // 媒体通知：Media3 默认样式 + 中文渠道名。
        // 小图标必须传单色矢量：默认取应用启动图标（自适应图标/彩色图），
        // 状态栏会把它整块涂白成方块，改用纯音符矢量。
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.notification_channel_name)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification) }
        )

        // T-LOD-01：onCreate 里不再 runBlocking 同步读设置。
        // 配置（输出后端 / 采样率）读盘 + buildPlayer（ExoPlayer + MediaSession +
        // Oboe 开流探测）全部挪到后台协程里做，onCreate 立即返回——
        // 否则这段主线程等待和首帧抢同一个线程，冷启动白屏直接拉长。
        // 在 session 建好之前 `onGetSession` 直接返回 null（绝不阻塞主线程：onGetSession
        // 其实由主线程 Handler 调用），由客户端 `PlaybackController.connect()` 负责重连并
        // 把连接期间的播放请求排队，连上后补执行。
        serviceScope.launch {
            try {
                // 读盘 + 构建都挪到后台：读盘要等 DataStore 真实落盘（snapshot 是冷 Flow），
                // 构建要开原生音频流，都不该占着主线程。
                val built = withContext(Dispatchers.Default) {
                    val config = settings.snapshot().audio
                    appliedOutput = config.needsPlayerRebuild
                    buildPlayer(config, announce = false, announceToast = true)
                }
                // 后台构造期间 onDestroy 可能已经取消 scope：白造了一个 player 要释放，别泄漏
                if (!isActive) {
                    built.release()
                    return@launch
                }
                val builtSession = MediaSession.Builder(this@MusicService, built).build()
                player = built
                session = builtSession
            } catch (e: Exception) {
                Log.w(TAG, "构建播放会话失败", e)
            }
        }

        serviceScope.launch {
            settings.audioOutput.collect { output ->
                if (output == appliedOutput) return@collect
                appliedOutput = output
                val config = settings.snapshot().audio
                withContext(Dispatchers.Main) { rebuildPlayer(config) }
            }
        }
    }

    private fun buildPlayer(config: AudioConfig, announce: Boolean, announceToast: Boolean = true): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val renderers = AudioRenderersFactory(this, config.outputFormat, config.sampleRate)
        val built = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        // 原生后端开流失败时工厂已经回退到 AudioTrack，这里负责告知用户：
        // 否则"选了 AAudio 却什么都没变"会被当成 bug
        val reason = renderers.fallbackReason
        if (reason != null) {
            // Toast 只能主线程弹；buildPlayer 可能在后台线程构造（T-LOD-01），这里统一回主线程
            if (announceToast) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(
                        this,
                        this.getString(R.string.audio_backend_fallback, reason),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } else if (announce) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(
                    this,
                    this.getString(R.string.audio_backend_applied, this.getString(config.outputFormat.labelRes)),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        return built
    }

    private fun rebuildPlayer(config: AudioConfig) {
        val old = player ?: return
        val items = ArrayList<MediaItem>(old.mediaItemCount)
        for (index in 0 until old.mediaItemCount) items.add(old.getMediaItemAt(index))
        val index = old.currentMediaItemIndex
        val position = old.currentPosition.coerceAtLeast(0L)
        val wasPlaying = old.playWhenReady
        val repeatMode = old.repeatMode
        val shuffle = old.shuffleModeEnabled
        val volume = old.volume

        val fresh = buildPlayer(config, announce = true)
        if (items.isNotEmpty()) {
            fresh.setMediaItems(items, index, position)
            fresh.repeatMode = repeatMode
            fresh.shuffleModeEnabled = shuffle
            fresh.volume = volume
            fresh.prepare()
            fresh.playWhenReady = wasPlaying
        }
        session?.player = fresh
        player = fresh
        old.release()
    }

    /**
     * 客户端连接时取会话。
     *
     * **这里绝不能等待**：Media3 的 `MediaSessionService$MediaSessionServiceStub.connect()`
     * 把回调 `Handler(mainLooper).post` 到**主线程**后才调用 `onGetSession`——之前按
     * "binder 线程"的错误假设在这里 `CountDownLatch.await(3s)` 会直接冻住主线程；
     * 更糟的是后台构建协程的续体也要回主线程才能把 `session` 赋上，于是等待必然拖满
     * 3 秒超时并返回 null：客户端连接失败、`controller` 永远为 null、点歌无反应，
     * 同时冷启动首帧被卡住。
     *
     * 现在的契约：session 就绪就给会话，没就绪立即返回 null（不占主线程），
     * 由 `PlaybackController.connect()` 带退避重连；连接期间的播放请求在控制器侧排队，
     * 连上后补执行。
     */
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val ready = session
        if (ready == null) {
            Log.d(TAG, "onGetSession: session 尚未就绪，返回 null（由客户端稍后重连）")
        }
        return ready
    }

    override fun onDestroy() {
        serviceScope.cancel()
        session?.release()
        session = null
        player?.release()
        player = null
        super.onDestroy()
    }

    private companion object {
        private const val TAG = "MusicService"
    }
}
