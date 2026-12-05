package com.xingsen.rainmusic.playback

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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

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

        val settings = SettingsRepository(this)
        val config = runBlocking { settings.state.first() }.audio
        appliedOutput = config.needsPlayerRebuild
        player = buildPlayer(config, announce = false)

        session = MediaSession.Builder(this, player!!).build()

        // 媒体通知：Media3 默认样式 + 中文渠道名。
        // 小图标必须传单色矢量：默认取应用启动图标（自适应图标/彩色图），
        // 状态栏会把它整块涂白成方块，改用纯音符矢量。
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.notification_channel_name)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification) }
        )

        serviceScope.launch {
            settings.audioOutput.collect { output ->
                if (output == appliedOutput) return@collect
                appliedOutput = output
                rebuildPlayer(settings.state.first().audio)
            }
        }
    }

    private fun buildPlayer(config: AudioConfig, announce: Boolean): ExoPlayer {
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
            Toast.makeText(
                this,
                getString(R.string.audio_backend_fallback, reason),
                Toast.LENGTH_LONG
            ).show()
        } else if (announce) {
            Toast.makeText(
                this,
                getString(R.string.audio_backend_applied, getString(config.outputFormat.labelRes)),
                Toast.LENGTH_SHORT
            ).show()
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        serviceScope.cancel()
        session?.release()
        session = null
        player?.release()
        player = null
        super.onDestroy()
    }
}
