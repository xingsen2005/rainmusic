package com.xingsen.rainmusic.data

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack

/**
 * 音频输出能力探测。
 *
 * Android 没有"列出设备支持的全部采样率"的公开 API：`AudioManager.getProperty` 只给一个
 * 原生混音采样率，`AudioTrack.getNativeOutputSampleRate` 也只有一个值。唯一可靠办法是
 * 逐个候选值去问系统：`AudioTrack.getMinBufferSize` 对不支持的采样率返回 `ERROR_BAD_VALUE`。
 * 探测结果按进程缓存——这组值只跟硬件/系统相关，运行期不会变。
 */
object AudioCapabilities {

    /** 一次探测的结果；[supported] 按采样率升序，[nativeHz] 是系统混音率（可能为 null） */
    data class Report(val nativeHz: Int?, val supported: List<Int>)

    @Volatile
    private var cached: Report? = null

    fun report(context: Context): Report =
        cached ?: synchronized(this) {
            cached ?: Report(
                nativeHz = probeNativeRate(context),
                supported = probeSupportedRates()
            ).also { cached = it }
        }

    /**
     * 候选值来自 [AudioSampleRate]，逐个试。用 16bit 立体声探测：这是本应用解码器的实际输出格式，
     * 用 8bit 单声道探测会把只支持高精度输出的设备误判为不支持。
     */
    private fun probeSupportedRates(): List<Int> = AudioSampleRate.entries
        .mapNotNull { it.hz }
        .filter { hz ->
            runCatching {
                AudioTrack.getMinBufferSize(
                    hz,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            }.getOrDefault(AudioTrack.ERROR_BAD_VALUE) > 0
        }
        .sorted()

    private fun probeNativeRate(context: Context): Int? = runCatching {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
    }.getOrNull()
}
