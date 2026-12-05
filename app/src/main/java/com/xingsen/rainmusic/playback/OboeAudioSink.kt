package com.xingsen.rainmusic.playback

import android.media.AudioDeviceInfo
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import com.xingsen.rainmusic.data.AudioOutputFormat
import java.nio.ByteBuffer

/**
 * 用 Oboe 把 PCM 直接写进 AAudio / OpenSL ES 的 AudioSink。
 *
 * 为什么不用 `DefaultAudioSink`：它只会开 AudioTrack。OpenSL ES 与 AAudio 是 NDK C API，
 * Java 层没有入口，必须走原生流；而 ExoPlayer 允许通过
 * `DefaultRenderersFactory.buildAudioSink()` 换掉整个 Sink，这是唯一干净的接入点。
 *
 * 与默认实现的差异（都属于"实验性通道"的已知取舍）：
 * - **不支持变速**：`setPlaybackParameters` 只记录，倍速不会生效——本应用没有倍速 UI，等需要时再接 Sonic 的 speed。
 * - **不支持 AudioEffect**：Oboe 流没有 audio session id，均衡器/环绕等效果挂不上（均衡器本身目前也仅是 UI）。
 * - **不支持声道路由/隧道**：`setPreferredDevice` 与 tunneling 均忽略。
 * - **位置精度依赖流的延迟估算**：比 AudioTrack 的原生时间戳略粗，进度条与歌词同步在 ±50ms 量级。
 */
internal class OboeAudioSink(
    private val outputFormat: AudioOutputFormat,
    private val targetSampleRate: Int?
) : AudioSink {

    private var listener: AudioSink.Listener? = null
    private var audioAttributes: AudioAttributes = AudioAttributes.DEFAULT
    private var volume: Float = 1f
    private var playbackParameters: PlaybackParameters = PlaybackParameters.DEFAULT
    private var skipSilenceEnabled: Boolean = false

    private var handle: Long = 0L
    private var streamRate: Int = 48000
    private var channelCount: Int = 2
    private var bytesPerFrame: Int = 4

    private val resampler = SonicAudioProcessor()
    private var resampling: Boolean = false

    /** 当前这段音频对应的媒体位置（微秒），以及那一刻已写出的帧数 */
    private var positionBaseUs: Long = 0L
    private var baseFrames: Long = 0L
    private var hasBase: Boolean = false
    private var drained: Boolean = false
    private var ended: Boolean = false

    /** 本地库没加载成功时直接判为不支持，让工厂回落到 AudioTrack */
    override fun supportsFormat(format: Format): Boolean =
        getFormatSupport(format) == AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY

    override fun getFormatSupport(format: Format): Int {
        if (!OboeOutput.isAvailable) return AudioSink.SINK_FORMAT_UNSUPPORTED
        val isPcm = format.sampleMimeType == MimeTypes.AUDIO_RAW
        val encodingOk = format.pcmEncoding == C.ENCODING_PCM_16BIT
        val channelsOk = format.channelCount == 1 || format.channelCount == 2
        return if (isPcm && encodingOk && channelsOk) {
            AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        } else {
            AudioSink.SINK_FORMAT_UNSUPPORTED
        }
    }

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
    }

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        this.audioAttributes = audioAttributes
    }

    override fun getAudioAttributes(): AudioAttributes = audioAttributes

    override fun setAudioSessionId(audioSessionId: Int) = Unit

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = Unit

    override fun setPreferredDevice(preferredDevice: AudioDeviceInfo?) = Unit

    override fun enableTunnelingV21() = Unit

    override fun disableTunneling() = Unit

    override fun configure(
        format: Format,
        specifiedBufferSize: Int,
        audioTrackChannelConfig: IntArray?
    ) {
        val sourceRate = format.sampleRate
        val channels = format.channelCount
        if (format.pcmEncoding != C.ENCODING_PCM_16BIT || channels !in 1..2 || sourceRate <= 0) {
            throw AudioSink.ConfigurationException(
                "Oboe 输出仅支持 16bit 单/双声道 PCM，收到：${format.pcmEncoding}/${channels}ch",
                format
            )
        }
        closeStream()

        // 用户指定了固定采样率就按它开流，源采样率不同则先重采样；
        // 自适应（targetSampleRate == null）直接用源采样率，避免一次无意义的重采样
        streamRate = targetSampleRate ?: sourceRate
        channelCount = channels
        bytesPerFrame = channels * 2

        val opened = OboeOutput.nativeOpen(
            sampleRate = streamRate,
            channelCount = channels,
            useAAudio = useAAudio,
            useFloat = false
        )
        if (opened == 0L) {
            throw AudioSink.ConfigurationException(
                "无法打开 ${outputFormat.displayName()} 输出流（${streamRate}Hz/${channels}ch）",
                format
            )
        }
        handle = opened
        OboeOutput.nativeSetVolume(handle, volume)
        if (!configureResampler(sourceRate, channels)) {
            // 重采样没起来却开了一个不同采样率的流，声音会变调；宁可报错让上层回退到 AudioTrack
            closeStream()
            throw AudioSink.ConfigurationException(
                "无法把 $sourceRate Hz 重采样到 $streamRate Hz",
                format
            )
        }
        // 先启动：阻塞写在未启动的流上会一路超时，ExoPlayer 会误判为"Sink 不收数据"
        OboeOutput.nativeStart(handle)
        hasBase = false
        drained = false
        ended = false
    }

    private fun AudioOutputFormat.displayName(): String = when (this) {
        AudioOutputFormat.AAUDIO -> "AAudio"
        AudioOutputFormat.OPENSL_ES -> "OpenSL ES"
        AudioOutputFormat.AUDIO_TRACK -> "AudioTrack"
    }

    private val useAAudio: Boolean get() = outputFormat == AudioOutputFormat.AAUDIO

    /** 只有目标采样率与源不同才启用；返回 false 表示"需要重采样但没搭起来" */
    private fun configureResampler(sourceRate: Int, channels: Int): Boolean {
        resampling = try {
            val input = AudioProcessor.AudioFormat(sourceRate, channels, C.ENCODING_PCM_16BIT)
            resampler.setOutputSampleRateHz(
                if (streamRate != sourceRate) streamRate else SonicAudioProcessor.SAMPLE_RATE_NO_CHANGE
            )
            resampler.setSpeed(1f)
            resampler.setPitch(1f)
            resampler.configure(input)
            resampler.flush()
            resampler.isActive
        } catch (error: Exception) {
            Log.w(TAG, "重采样器初始化失败，改为直通", error)
            false
        }
        return resampling || streamRate == sourceRate
    }

    override fun handleDiscontinuity() {
        hasBase = false
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        if (handle == 0L) return false
        if (!hasBase) {
            // 这段音频的第一个 buffer 的 PTS 就是"流里最老的那一帧"对应的媒体时间
            positionBaseUs = presentationTimeUs
            baseFrames = OboeOutput.nativeFramesWritten(handle)
            hasBase = true
        }
        if (resampling) {
            resampler.queueInput(buffer)
            drainResampler()
        } else {
            writeBuffer(buffer)
        }
        drained = false
        ended = false
        return true
    }

    private fun drainResampler() {
        while (true) {
            val output = resampler.output
            if (!output.hasRemaining()) break
            writeBuffer(output)
        }
    }

    private fun writeBuffer(buffer: ByteBuffer) {
        if (buffer.isDirect) {
            while (buffer.hasRemaining()) {
                val written = OboeOutput.nativeWriteDirect(
                    handle, buffer, buffer.position(), buffer.remaining()
                )
                if (written <= 0) return
                buffer.position(buffer.position() + written)
            }
        } else {
            val array = ByteArray(buffer.remaining())
            buffer.get(array)
            var offset = 0
            while (offset < array.size) {
                val written = OboeOutput.nativeWriteArray(handle, array, offset, array.size - offset)
                if (written <= 0) return
                offset += written
            }
        }
    }

    override fun play() {
        if (handle != 0L) OboeOutput.nativeStart(handle)
    }

    override fun pause() {
        if (handle != 0L) OboeOutput.nativePause(handle)
    }

    override fun flush() {
        if (handle != 0L) {
            OboeOutput.nativePause(handle)
            OboeOutput.nativeFlush(handle)
        }
        if (resampling) resampler.flush()
        hasBase = false
        drained = false
        ended = false
        baseFrames = 0
    }

    override fun reset() {
        flush()
        closeStream()
    }

    override fun release() {
        reset()
        listener = null
    }

    private fun closeStream() {
        if (handle != 0L) {
            OboeOutput.nativeClose(handle)
            handle = 0L
        }
    }

    override fun playToEndOfStream() {
        if (handle == 0L) return
        // 等流里剩余的帧播完再宣告结束，否则尾音会被截断
        val deadline = SystemClock.elapsedRealtime() + 1200
        while (SystemClock.elapsedRealtime() < deadline) {
            val pending = OboeOutput.nativeLatencyFrames(handle)
            if (pending <= 0) break
            Thread.sleep(10)
        }
        drained = true
        ended = true
    }

    override fun isEnded(): Boolean = ended

    override fun hasPendingData(): Boolean =
        handle != 0L && !drained && OboeOutput.nativeFramesWritten(handle) > 0

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        if (handle == 0L || !hasBase) return AudioSink.CURRENT_POSITION_NOT_SET
        val frames = OboeOutput.nativeFramesWritten(handle)
        val played = (frames - OboeOutput.nativeLatencyFrames(handle) - baseFrames).coerceAtLeast(0L)
        return positionBaseUs + played * 1_000_000L / streamRate
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        if (playbackParameters.speed != 1f || playbackParameters.pitch != 1f) {
            Log.w(TAG, "Oboe 输出暂不支持变速，已忽略 $playbackParameters")
        }
        this.playbackParameters = playbackParameters
    }

    override fun getPlaybackParameters(): PlaybackParameters = playbackParameters

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        this.skipSilenceEnabled = skipSilenceEnabled
    }

    override fun getSkipSilenceEnabled(): Boolean = skipSilenceEnabled

    override fun setVolume(volume: Float) {
        this.volume = volume.coerceIn(0f, 1f)
        if (handle != 0L) OboeOutput.nativeSetVolume(handle, this.volume)
    }

    companion object {
        private const val TAG = "OboeAudioSink"
    }
}
