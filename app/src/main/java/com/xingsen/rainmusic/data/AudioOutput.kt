package com.xingsen.rainmusic.data

import androidx.annotation.StringRes
import com.xingsen.rainmusic.R

/**
 * 音频输出后端。
 *
 * AudioTrack 走 Java 层系统 API（ExoPlayer 默认路径）；OpenSL ES 与 AAudio 都是 NDK C API，
 * 由 `OboeAudioSink` 通过 JNI 打开对应后端的流。两者不能与 AudioTrack 共存于同一个播放器实例，
 * 切换后端必须重建播放器（见 `MusicService.rebuildPlayer`）。
 */
enum class AudioOutputFormat(@param:StringRes val labelRes: Int) {
    AUDIO_TRACK(R.string.audio_format_audio_track),
    OPENSL_ES(R.string.audio_format_opensl_es),
    AAUDIO(R.string.audio_format_aaudio);

    /** 是否需要走原生（Oboe）输出 */
    val isNative: Boolean get() = this != AUDIO_TRACK

    companion object {
        fun fromName(name: String?): AudioOutputFormat? =
            entries.firstOrNull { it.name == name }
    }
}

/**
 * 输出采样率。
 *
 * [ADAPTIVE] 表示不重采样、每个文件按自身采样率播放（最保真）；其余值是**强制输出**到该采样率，
 * 由 Sonic 重采样器完成，用于"整机统一到 48k/96k"这类诉求。
 */
enum class AudioSampleRate(val hz: Int?) {
    ADAPTIVE(null),
    HZ_44100(44100),
    HZ_48000(48000),
    HZ_88200(88200),
    HZ_96000(96000),
    HZ_176400(176400),
    HZ_192000(192000),
    HZ_352800(352800),
    HZ_384000(384000);

    companion object {
        fun fromName(name: String?): AudioSampleRate =
            entries.firstOrNull { it.name == name } ?: ADAPTIVE
    }
}

/** 音频设置整体状态（DataStore 唯一事实源） */
data class AudioConfig(
    /** 音量均衡（ReplayGain）：优先 track gain，缺失时用 album gain */
    val replayGainEnabled: Boolean = true,
    val outputFormat: AudioOutputFormat = AudioOutputFormat.AUDIO_TRACK,
    val sampleRate: AudioSampleRate = AudioSampleRate.ADAPTIVE,
    val fadeOnPause: Boolean = true,
    val fadeOnTrackChange: Boolean = true
) {
    /** 只有这两项影响播放器构造，改动才需要重建（淡入淡出与 ReplayGain 是运行期行为） */
    val needsPlayerRebuild: Pair<AudioOutputFormat, AudioSampleRate>
        get() = outputFormat to sampleRate

    companion object {
        val Default = AudioConfig()

        /** 暂停/恢复的淡入淡出时长 */
        const val FADE_MS = 280

        /** 切歌时淡出的时长；比暂停短，避免手动切歌有明显延迟感 */
        const val SKIP_FADE_MS = 120
    }
}
