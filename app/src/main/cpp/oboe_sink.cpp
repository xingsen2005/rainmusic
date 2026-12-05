// Oboe 输出后端：把一块 PCM 数据阻塞写入 AAudio 或 OpenSL ES 的流。
//
// 这里不做重采样、不做混音——重采样已经在 Kotlin 侧用 SonicAudioProcessor 完成，
// 一旦重采样分开放在两处，音高与进度就会各算一套。
// 每次写入都是阻塞写（Oboe 的 blocking write 模式），所以 ExoPlayer 的音频渲染线程
// 天然被流控住，不需要额外的环形缓冲。

#include <jni.h>
#include <android/log.h>
#include <oboe/Oboe.h>

#include <cstring>
#include <memory>
#include <mutex>
#include <vector>

#define LOG_TAG "RainOboe"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int64_t kWriteTimeoutNs = 500LL * 1000 * 1000;

class OboeSink {
public:
    oboe::Result open(bool useAAudio, int32_t sampleRate, int32_t channelCount, bool useFloat) {
        std::lock_guard<std::mutex> lock(mutex_);
        // 用明确的枚举名而不是把 Kotlin 侧的整数直传：Oboe 的 AudioApi / AudioFormat
        // 枚举值并未承诺稳定，跨版本会静默错位。
        const auto api = useAAudio ? oboe::AudioApi::AAudio : oboe::AudioApi::OpenSLES;
        const auto audioFormat = useFloat ? oboe::AudioFormat::Float : oboe::AudioFormat::I16;

        oboe::AudioStreamBuilder builder;
        builder.setDirection(oboe::Direction::Output)
                ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                ->setSharingMode(oboe::SharingMode::Exclusive)
                ->setFormat(audioFormat)
                ->setChannelCount(channelCount)
                ->setSampleRate(sampleRate)
                ->setAudioApi(api);

        oboe::Result result = builder.openStream(stream_);
        if (result != oboe::Result::OK) {
            LOGE("openStream failed: %s (api=%s rate=%d ch=%d)",
                 oboe::convertToText(result), useAAudio ? "AAudio" : "OpenSLES",
                 sampleRate, channelCount);
            stream_.reset();
            return result;
        }

        // 缓冲取 4 个 burst（通常 ~40-60ms）：太小会频繁欠载，太大则进度条与歌词明显滞后
        int32_t burst = stream_->getFramesPerBurst();
        if (burst <= 0) burst = 192;
        stream_->setBufferSizeInFrames(burst * 4);

        sampleRate_ = stream_->getSampleRate() > 0 ? stream_->getSampleRate() : sampleRate;
        channelCount_ = stream_->getChannelCount() > 0 ? stream_->getChannelCount() : channelCount;
        bytesPerFrame_ = channelCount_ * (useFloat ? 4 : 2);
        apiUsed_ = static_cast<int32_t>(stream_->getAudioApi());
        framesWritten_.store(0);
        LOGI("stream opened: api=%s rate=%d ch=%d bufferFrames=%d",
             apiUsed_ == static_cast<int32_t>(oboe::AudioApi::AAudio) ? "AAudio" : "OpenSLES",
             sampleRate_, channelCount_, stream_->getBufferSizeInFrames());
        return oboe::Result::OK;
    }

    bool start() {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!stream_) return false;
        return stream_->requestStart() == oboe::Result::OK;
    }

    void pause() {
        std::lock_guard<std::mutex> lock(mutex_);
        if (stream_) stream_->requestPause();
    }

    void flush() {
        std::lock_guard<std::mutex> lock(mutex_);
        if (stream_) stream_->requestFlush();
        framesWritten_.store(0);
    }

    /** 返回实际写入的字节数；-1 表示不可恢复的失败 */
    int32_t write(const void *data, int32_t bytes) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!stream_ || bytesPerFrame_ <= 0) return -1;
        int32_t frames = bytes / bytesPerFrame_;
        if (frames <= 0) return 0;

        // Oboe 没有音量接口（它假设应用自己在回调里缩放采样），
        // 这里是阻塞写模式，所以只能先缩放再交给流。只处理 16bit PCM。
        const void *source = data;
        const float volume = volume_.load();
        if (volume < 0.999f) {
            const size_t samples = static_cast<size_t>(bytes) / 2;
            scratch_.resize(static_cast<size_t>(bytes));
            const auto *input = static_cast<const int16_t *>(data);
            auto *output = reinterpret_cast<int16_t *>(scratch_.data());
            for (size_t i = 0; i < samples; ++i) {
                output[i] = static_cast<int16_t>(static_cast<float>(input[i]) * volume);
            }
            source = scratch_.data();
        }

        auto result = stream_->write(source, frames, kWriteTimeoutNs);
        if (!result) {
            // 欠载超时不算失败：ExoPlayer 下一轮会继续喂，返回 0 让它自己决定节奏
            if (result.error() == oboe::Result::ErrorTimeout) return 0;
            LOGE("write failed: %s", oboe::convertToText(result.error()));
            return -1;
        }
        framesWritten_.fetch_add(result.value());
        return result.value() * bytesPerFrame_;
    }

    int64_t framesWritten() const { return framesWritten_.load(); }

    /** 已写入但还没被播出的帧数，用于把"写到的位置"换算成"听到的位置" */
    int32_t latencyFrames() {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!stream_) return 0;
        auto latency = stream_->calculateLatencyMillis();
        if (latency) {
            int64_t frames = static_cast<int64_t>(latency.value() * sampleRate_ / 1000.0);
            return static_cast<int32_t>(frames);
        }
        return stream_->getBufferSizeInFrames() / 2;
    }

    void setVolume(float volume) { volume_.store(volume); }

    int32_t apiUsed() const { return apiUsed_; }

    void close() {
        std::lock_guard<std::mutex> lock(mutex_);
        if (stream_) {
            stream_->requestStop();
            stream_->close();
            stream_.reset();
        }
    }

private:
    std::mutex mutex_;
    std::shared_ptr<oboe::AudioStream> stream_;
    std::atomic<int64_t> framesWritten_{0};
    std::atomic<float> volume_{1.0f};
    std::vector<uint8_t> scratch_;
    int32_t sampleRate_ = 48000;
    int32_t channelCount_ = 2;
    int32_t bytesPerFrame_ = 4;
    int32_t apiUsed_ = 0;
};

OboeSink *fromHandle(jlong handle) {
    return reinterpret_cast<OboeSink *>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeOpen(
        JNIEnv *, jclass, jint sampleRate, jint channelCount, jboolean useAAudio, jboolean useFloat) {
    auto *sink = new OboeSink();
    if (sink->open(useAAudio, sampleRate, channelCount, useFloat) != oboe::Result::OK) {
        delete sink;
        return 0L;
    }
    return reinterpret_cast<jlong>(sink);
}

JNIEXPORT jint JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeApiUsed(JNIEnv *, jclass, jlong handle) {
    auto *sink = fromHandle(handle);
    return sink ? sink->apiUsed() : -1;
}

JNIEXPORT jboolean JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeStart(JNIEnv *, jclass, jlong handle) {
    auto *sink = fromHandle(handle);
    return sink && sink->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativePause(JNIEnv *, jclass, jlong handle) {
    if (auto *sink = fromHandle(handle)) sink->pause();
}

JNIEXPORT void JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeFlush(JNIEnv *, jclass, jlong handle) {
    if (auto *sink = fromHandle(handle)) sink->flush();
}

JNIEXPORT jint JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeWriteDirect(
        JNIEnv *env, jclass, jlong handle, jobject buffer, jint offset, jint bytes) {
    auto *sink = fromHandle(handle);
    if (!sink || bytes <= 0) return 0;
    auto *base = static_cast<uint8_t *>(env->GetDirectBufferAddress(buffer));
    if (base == nullptr) return -1;
    return sink->write(base + offset, bytes);
}

// 非直接缓冲（ByteBuffer.allocate 出来的）：为每种类型各留一个入口，
// 不能把 ByteBuffer 当 jbyteArray 传给 GetByteArrayElements，会直接崩。
JNIEXPORT jint JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeWriteArray(
        JNIEnv *env, jclass, jlong handle, jbyteArray buffer, jint offset, jint bytes) {
    auto *sink = fromHandle(handle);
    if (!sink || bytes <= 0) return 0;
    auto *elements = env->GetByteArrayElements(buffer, nullptr);
    if (elements == nullptr) return -1;
    int32_t written = sink->write(elements + offset, bytes);
    env->ReleaseByteArrayElements(buffer, elements, JNI_ABORT);
    return written;
}

JNIEXPORT jlong JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeFramesWritten(JNIEnv *, jclass, jlong handle) {
    auto *sink = fromHandle(handle);
    return sink ? sink->framesWritten() : 0L;
}

JNIEXPORT jint JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeLatencyFrames(JNIEnv *, jclass, jlong handle) {
    auto *sink = fromHandle(handle);
    return sink ? sink->latencyFrames() : 0;
}

JNIEXPORT void JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeSetVolume(
        JNIEnv *, jclass, jlong handle, jfloat volume) {
    if (auto *sink = fromHandle(handle)) sink->setVolume(volume);
}

JNIEXPORT void JNICALL
Java_com_xingsen_rainmusic_playback_OboeOutput_nativeClose(JNIEnv *, jclass, jlong handle) {
    auto *sink = fromHandle(handle);
    if (sink) {
        sink->close();
        delete sink;
    }
}

} // extern "C"
