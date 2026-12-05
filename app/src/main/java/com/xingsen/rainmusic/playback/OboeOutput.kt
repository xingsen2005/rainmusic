package com.xingsen.rainmusic.playback

import com.xingsen.rainmusic.data.AudioOutputFormat
import java.nio.ByteBuffer

/**
 * Oboe 输出的 JNI 桥。句柄 0 表示流未打开。
 *
 * 只暴露"打开/写/查位置"这几件事，重采样与格式校验都在 Kotlin 侧完成，
 * 原生层只负责把 PCM 塞进 AAudio / OpenSL ES 的流。
 */
internal object OboeOutput {

    /** 原生库加载失败（例如 ABI 未打包）时为 false，调用方回退到 AudioTrack */
    val isAvailable: Boolean = runCatching { System.loadLibrary("rainmusic_audio") }.isSuccess

    @JvmStatic
    external fun nativeOpen(
        sampleRate: Int,
        channelCount: Int,
        useAAudio: Boolean,
        useFloat: Boolean
    ): Long

    @JvmStatic
    external fun nativeStart(handle: Long): Boolean

    @JvmStatic
    external fun nativePause(handle: Long)

    @JvmStatic
    external fun nativeFlush(handle: Long)

    @JvmStatic
    external fun nativeWriteDirect(handle: Long, buffer: ByteBuffer, offset: Int, bytes: Int): Int

    @JvmStatic
    external fun nativeWriteArray(handle: Long, buffer: ByteArray, offset: Int, bytes: Int): Int

    @JvmStatic
    external fun nativeFramesWritten(handle: Long): Long

    @JvmStatic
    external fun nativeLatencyFrames(handle: Long): Int

    @JvmStatic
    external fun nativeSetVolume(handle: Long, volume: Float)

    @JvmStatic
    external fun nativeClose(handle: Long)

    /**
     * 真正开一条流再关掉，用来判断这个后端在**本机**能不能用。
     *
     * 只看 `isAvailable`（原生库加载成功）不够：某些机型会禁掉独占模式的 AAudio，
     * 或者根本没实现 OpenSL ES 的某个 profile。提前试探一次，坏了就回退到 AudioTrack，
     * 而不是等用户播到一半抛异常。
     */
    fun probe(format: AudioOutputFormat, sampleRate: Int, channelCount: Int): Boolean {
        if (!isAvailable) return false
        val handle = runCatching {
            nativeOpen(sampleRate, channelCount, format == AudioOutputFormat.AAUDIO, false)
        }.getOrDefault(0L)
        if (handle == 0L) return false
        runCatching { nativeClose(handle) }
        return true
    }
}
