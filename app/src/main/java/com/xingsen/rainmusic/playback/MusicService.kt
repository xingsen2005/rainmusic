package com.xingsen.rainmusic.playback

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.xingsen.rainmusic.R

/**
 * 后台播放服务：ExoPlayer + MediaSession + 媒体通知。
 *
 * Android 17（targetSdk 37）合规要点：
 * - MediaSessionService 在 MediaController 建立连接（来自可见 Activity 的用户操作）时
 *   自动 startForeground(mediaPlayback)，满足 While-In-Use 豁免要求；
 * - 不做 BOOT_COMPLETE 自启；播放结束由 Media3 自动结束会话并 stopSelf；
 * - 使用 Media3 默认通知样式，避免自定义 RemoteViews 触发 Android 17 内存限制。
 */
class MusicService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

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
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.release()
        session = null
        player?.release()
        player = null
        super.onDestroy()
    }
}
