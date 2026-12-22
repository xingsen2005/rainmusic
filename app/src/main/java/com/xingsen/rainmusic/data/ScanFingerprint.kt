package com.xingsen.rainmusic.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 扫描结果落盘缓存（T-LOD-07）：二次冷启动不再全量重扫。
 *
 * ## 为什么可以跳过重扫
 *
 * 系统媒体库在一段时间内是稳定的：歌没有增删改，`MediaStore` 全表查询结果就与前一次相同。
 * 但每次冷启动都要把整张表查一遍并按 TITLE 排序（600+ 首），这是冷启动延迟中最大的一块。
 * 所以把「上次扫描的配置指纹 + 结果」写到 cacheDir：
 * - 启动时先读指纹，与当前 `MediaSourceConfig` 一致 → 直接复用缓存的歌曲表；
 * - 定时 [INVALIDATE_MS] 后让缓存过期（应用在前台时由 `MediaLibraryWatcher` 的
 *   ContentObserver 兜底刷新，见下）；
 * - 指纹不一致（配置改了）→ 正常重扫。
 *
 * ## 什么时候必须重扫
 *
 * 用户改配置（媒体来源 / 自定义文件夹 / 30 秒门槛）、手动「扫描全部音乐」、或者
 * 媒体库真的变了。后两种情况分别由 `rescanNow()` 与 `MediaLibraryWatcher` 触发。
 * 单测的代价是全表查询错一次，收益是冷启动快很多，所以这是一笔划算的取舍。
 *
 * ## 文件格式
 *
 * 内部存储 cacheDir 下的 `library-scan.json`，Gson 直接序列化 `List<Song>`（字段全稳定）。
 * 写盘放在 IO 线程，读也在 IO 线程，不挡主线程。文件损坏/版本不符直接忽略并重扫。
 */
internal class ScanFingerprint(private val context: Context) {

    private val file: File get() = File(context.cacheDir, FILE_NAME)

    /**
     * 读缓存；指纹一致且未过期时返回歌曲表，否则 null。
     *
     * `now - savedAt < INVALIDATE_MS` 才算新鲜：超过就让上层重扫一次（同时 `MediaLibraryWatcher`
     * 收到媒体库变更也会清掉缓存）。
     */
    suspend fun read(config: MediaSourceConfig, now: Long = System.currentTimeMillis()): List<Song>? =
        withContext(Dispatchers.IO) {
            try {
                if (!file.exists()) return@withContext null
                val json = file.readText()
                val payload = runCatching { gson.fromJson(json, CachedPayload::class.java) }.getOrNull()
                    ?: return@withContext null
                if (payload.version != VERSION || payload.config != config) return@withContext null
                if (now - payload.savedAt > INVALIDATE_MS || payload.savedAt > now + CLOCK_SKEW_MS) {
                    return@withContext null
                }
                // 防御：缓存里的歌必须还带着可用的 uri，否则宁可重扫一次。
                // 历史上踩过的坑：Gson 反射序列化 `android.net.Uri` 会把它写成空对象 `{}`，
                // 反序列化回来是个字段全空的壳 —— uri 失效 → 点歌播不了；albumArtUri 失效 → 封面全丢。
                if (!payload.songs.hasUsableUris()) {
                    Log.w(TAG, "扫描缓存里的 uri 不可用，丢弃缓存并重扫")
                    return@withContext null
                }
                payload.songs
            } catch (e: Exception) {
                Log.w(TAG, "读取扫描缓存失败，回退全量扫描", e)
                null
            }
        }

    /** 写缓存：失败不拦启动（磁盘满 / 权限异常时下次照样重扫） */
    suspend fun write(config: MediaSourceConfig, songs: List<Song>, now: Long = System.currentTimeMillis()) {
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File(context.cacheDir, "$FILE_NAME.tmp")
                tmp.writeText(gson.toJson(CachedPayload(VERSION, config, now, songs)))
                if (!tmp.renameTo(file)) {
                    file.delete()
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            }.onFailure { Log.w(TAG, "写扫描缓存失败（下次冷启动会重扫）", it) }
        }
    }

    /** 媒体库变了：作废缓存，下次启动会重扫 */
    fun invalidate() {
        runCatching { if (file.exists()) file.delete() }
    }

    private data class CachedPayload(
        val version: Int = 0,
        val config: MediaSourceConfig? = null,
        val savedAt: Long = 0L,
        val songs: List<Song> = emptyList()
    )

    companion object {
        private const val TAG = "ScanFingerprint"
        private const val FILE_NAME = "library-scan.json"

        /** 缓存有效期：超过这个时间认为媒体库可能已变，重扫一次 */
        const val INVALIDATE_MS = 24L * 60L * 60L * 1000L

        /** 时钟回拨容忍（用户改系统时间） */
        private const val CLOCK_SKEW_MS = 5L * 60L * 1000L

        /** 缓存格式版本：Song 字段或扫描口径变了就 +1，旧缓存自动失效 */
        private const val VERSION = 2

        /**
         * Uri 专用的编解码器。
         *
         * **为什么必须显式注册**：Gson 默认反射序列化字段，而 `android.net.Uri` 的内部字段
         * （scheme / authority / path…）在当前 SDK 上序列化出来是空对象 `{}`，
         * 反序列化回来的 Uri 是个字段全空的壳 —— 歌的 `uri` 失效就播不了，
         * `albumArtUri` 失效就整片封面丢。
         *
         * Uri 的字符串形式是自描述且可逆的（`content://…` → `Uri.parse` 原样还原），
         * 所以按字符串存、按字符串还原即可，语义与原来完全一致。
         */
        private object UriAdapter : TypeAdapter<Uri>() {
            override fun write(out: JsonWriter, value: Uri?) {
                if (value == null) out.nullValue() else out.value(value.toString())
            }

            override fun read(reader: JsonReader): Uri? {
                val raw = reader.nextString()
                if (raw.isBlank()) return null
                return runCatching { Uri.parse(raw) }.getOrNull()
            }
        }

        private val gson: Gson = GsonBuilder()
            .registerTypeAdapter(Uri::class.java, UriAdapter.nullSafe())
            .create()
    }

    /**
     * 缓存里的歌是否都还带着能用的 uri。
     *
     * 判据：
     * - `uri` 必须有 scheme（`content://media/external/audio/media/…`）——否则 Media3 拿不到可播的地址；
     * - `albumId > 0` 的歌必须有 `albumArtUri`（它在 `Song` 构造期算好）——否则封面全丢。
     *
     * 空列表算合法（用户库里确实没有歌）。
     */
    private fun List<Song>.hasUsableUris(): Boolean = all { song ->
        val scheme = song.uri.scheme
        (scheme != null && scheme.isNotBlank()) && (song.albumId <= 0L || song.albumArtUri != null)
    }
}
