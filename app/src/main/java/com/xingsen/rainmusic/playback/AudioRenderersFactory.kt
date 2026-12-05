package com.xingsen.rainmusic.playback

import android.content.Context
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.xingsen.rainmusic.data.AudioOutputFormat
import com.xingsen.rainmusic.data.AudioSampleRate

/**
 * 按设置里的输出后端与采样率构造 AudioSink。
 *
 * 两条路径：
 * - AudioTrack（默认）：用 `DefaultAudioSink`，指定了固定采样率时在处理器链里插一个
 *   `SonicAudioProcessor` 做重采样，AudioTrack 就会以目标采样率打开；
 * - OpenSL ES / AAudio：换成 [OboeAudioSink]，由原生层直接开流。
 *
 * 原生后端在构造前先真正开一次流试探：宁可开机就回退，也不要播到一半报错。
 */
class AudioRenderersFactory(
    context: Context,
    private val outputFormat: AudioOutputFormat,
    private val sampleRate: AudioSampleRate
) : DefaultRenderersFactory(context) {

    /** 实际生效的后端说明；回退时非空，供上层提示用户 */
    @Volatile
    var fallbackReason: String? = null
        private set

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink? {
        val targetHz = sampleRate.hz

        if (outputFormat.isNative) {
            val nativeOk = OboeOutput.isAvailable &&
                OboeOutput.probe(outputFormat, targetHz ?: DEFAULT_PROBE_RATE, CHANNELS)
            if (nativeOk) {
                return OboeAudioSink(outputFormat, targetHz)
            }
            fallbackReason = if (!OboeOutput.isAvailable) {
                "原生音频库未加载"
            } else {
                "${outputFormat.name} 输出流打开失败"
            }
        }

        // 自适应采样率：完全走 ExoPlayer 默认链路，不做任何重采样
        if (targetHz == null) {
            return super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)
        }

        val resampler = SonicAudioProcessor().apply { setOutputSampleRateHz(targetHz) }
        val chain = DefaultAudioSink.DefaultAudioProcessorChain(
            arrayOf<AudioProcessor>(),
            SilenceSkippingAudioProcessor(),
            resampler
        )
        return DefaultAudioSink.Builder(context)
            .setAudioProcessorChain(chain)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
    }

    companion object {
        /** 探测用的采样率：48k 是所有 Android 设备都支持的默认值 */
        private const val DEFAULT_PROBE_RATE = 48000
        private const val CHANNELS = 2
    }
}
