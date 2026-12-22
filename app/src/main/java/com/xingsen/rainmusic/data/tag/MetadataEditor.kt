package com.xingsen.rainmusic.data.tag

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.xingsen.rainmusic.data.SyntheticId
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/**
 * 「编辑元数据」的执行者：把 [TagValues] 真正写回音频文件本体。
 *
 * 写的是**文件的标签**，不是只改数据库。理由很实在：只改数据库的话，文件一被别的
 * 播放器重扫、或者拷到电脑上，用户改的东西就全没了——那不叫编辑元数据。
 *
 * ## 全流程
 * 1. 按扩展名/MIME 判定容器，只接受 **MP3（ID3v2）** 与 **FLAC（Vorbis Comment）**；
 * 2. 把原文件整份复制到 `cacheDir/tags/`，所有改写都在副本上做——原件只在最后一步被覆盖，
 *    中途任何异常都不会留下半截文件；
 * 3. 用 [MediaMetadataRetriever] 复核副本：标题读回来与提交值一致才继续；
 * 4. 把副本写回原 Uri（`openOutputStream(uri, "wt")`，带截断）。
 *
 * ## 权限
 * 自定义文件夹（SAF）里的歌：我们持有用户授予并持久化的 tree 权限，直接可写。
 * MediaStore 里的歌：Android 11 起修改别的应用的媒体文件必须由系统弹一次授权，
 * 第一次写入会被拒，这里返回 [Result.NeedsConsent]，由 UI 起一个 Activity 拿到授权后再写一次。
 *
 * ## 为什么不做 M4A / OGG / WAV
 * - **M4A/AAC**：iTunes 原子结构层层嵌套，父级 atom 的 size 要跟着改，还要处理
 *   `moov` 与 `mdat` 的相对位置（在 `mdat` 之后时得整段搬移），手写风险太高；
 * - **OGG**：Vorbis 注释按页（page）分页存放，改长度必须重排页表并逐页重算 CRC；
 * - **WAV**：标准里没有统一的标签块，ID3 chunk、LIST/INFO、BWF 三种写法并存，
 *   写进去一半播放器不认，反而不如不写。
 * 这几种容器在 [Result.Unsupported] 里如实告诉用户"暂不支持"，不做"看起来成功但只改了数据库"的假动作。
 */
class MetadataEditor(context: Context) {

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val workDir = File(appContext.cacheDir, "tags")

    sealed interface Result {
        data object Done : Result

        /** 需要系统授权：调用方拿 intentSender 起 Activity，成功后重试一次 */
        data class NeedsConsent(val intentSender: IntentSender) : Result

        /** 容器不支持写标签（M4A / OGG / WAV…） */
        data object Unsupported : Result

        /** 写进去了但读回来对不上——当作失败，不让用户以为改成功了 */
        data object VerifyFailed : Result

        data class Failed(val detail: String?) : Result
    }

    /** 该歌曲能否编辑：返回容器名（"MP3"/"FLAC"）或 null */
    fun editableFormatOf(song: Song): String? = when (formatOf(song)) {
        Format.MP3 -> "MP3"
        Format.FLAC -> "FLAC"
        Format.OTHER -> null
    }

    private enum class Format { MP3, FLAC, OTHER }

    private fun formatOf(song: Song): Format {
        val mime = song.mimeType.lowercase()
        val name = song.uri.lastPathSegment?.lowercase().orEmpty()
        return when {
            mime.contains("mpeg") || mime.contains("mp3") || name.endsWith(".mp3") -> Format.MP3
            mime.contains("flac") || name.endsWith(".flac") -> Format.FLAC
            else -> Format.OTHER
        }
    }

    /**
     * @param retryAfterConsent 已拿到系统授权后的重试，不再重复申请
     */
    suspend fun write(song: Song, values: TagValues, retryAfterConsent: Boolean = false): Result =
        withContext(Dispatchers.IO) {
            val format = formatOf(song)
            if (format == Format.OTHER) return@withContext Result.Unsupported

            workDir.mkdirs()
            val temp = File(workDir, "edit_${song.id}.tmp")
            try {
                copyToCache(song.uri, temp)
                if (format == Format.MP3) Mp3Tag.write(temp, values) else FlacTag.write(temp, values)
                if (!verify(temp, values)) return@withContext Result.VerifyFailed

                try {
                    writeBack(song.uri, temp)
                    Result.Done
                } catch (e: Exception) {
                    // 首次被系统拒绝 → 交回 UI 走授权流程；授权后仍失败才算真失败
                    val consent = if (retryAfterConsent) null else consentIntentFor(song, e)
                    if (consent == null) {
                        Log.w(TAG, "write back failed: ${song.uri}", e)
                        Result.Failed(e.message)
                    } else {
                        Result.NeedsConsent(consent)
                    }
                }
            } catch (e: TagWriteException) {
                Log.w(TAG, "tag write rejected: ${e.reason}", e)
                Result.Failed(e.reason)
            } catch (e: Exception) {
                Log.w(TAG, "tag write failed", e)
                Result.Failed(e.javaClass.simpleName)
            } finally {
                temp.delete()
            }
        }

    private fun copyToCache(uri: Uri, target: File) {
        val input = resolver.openInputStream(uri) ?: throw IOException("open failed")
        input.use { source ->
            target.outputStream().buffered(1 shl 16).use { dst -> source.copyTo(dst, 1 shl 16) }
        }
        if (target.length() <= 0) throw IOException("empty source")
    }

    private fun writeBack(uri: Uri, temp: File) {
        val output = resolver.openOutputStream(uri, "wt") ?: throw IOException("open for write failed")
        output.use { dst ->
            temp.inputStream().use { src -> src.copyTo(dst, 1 shl 16) }
            dst.flush()
        }
    }

    /** 复核：读回副本的标题（与发行年）必须与提交值一致，否则说明标签结构没被正确重建 */
    private fun verify(temp: File, values: TagValues): Boolean = try {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(temp.absolutePath)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val expectedTitle = values.title.ifBlank { null }
            val titleOk = expectedTitle == null || title == expectedTitle
            val year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
            val expectedYear = values.year.filter { it.isDigit() }.take(4).ifBlank { null }
            val yearOk = expectedYear == null || year == expectedYear
            titleOk && yearOk
        } finally {
            retriever.release()
        }
    } catch (e: Exception) {
        // 我们刚写出来的文件自己都读不了，那一定不能覆盖原件
        Log.w(TAG, "verify failed", e)
        false
    }

    private fun consentIntentFor(song: Song, error: Exception): IntentSender? {
        if (SyntheticId.isSynthetic(song.id)) return null // SAF 文件不该走到这里
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return runCatching {
                MediaStore.createWriteRequest(resolver, listOf(song.uri)).intentSender
            }.getOrNull()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && error is RecoverableSecurityException) {
            return error.userAction.actionIntent.intentSender
        }
        return null
    }

    /**
     * 把用户选的图片压成可以直接塞进标签的 JPEG。
     *
     * 原图常常是 3000px 的 PNG（几 MB）：直接写会把 8MB 的歌顶成 12MB，而且超过 ID3
     * 单帧上限（v2.3 是 16MB，实际播放器普遍更保守）。统一缩到最长边 1080、质量 88，
     * 通常落在 150–400KB。解码失败返回 null，由 UI 提示"无法读取该图片"。
     */
    suspend fun prepareCover(source: ByteArray): CoverUpdate.Replace? = withContext(Dispatchers.IO) {
        if (source.isEmpty()) return@withContext null
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            while (bounds.outWidth / sample > MAX_COVER_EDGE * 2 ||
                bounds.outHeight / sample > MAX_COVER_EDGE * 2
            ) {
                sample *= 2
            }
            val decoded = BitmapFactory.decodeByteArray(
                source, 0, source.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return@runCatching null

            val scaled = scaleToMaxEdge(decoded, MAX_COVER_EDGE)
            val coverWidth = scaled.width
            val coverHeight = scaled.height
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()

            CoverUpdate.Replace(
                jpeg = out.toByteArray(),
                mime = "image/jpeg",
                width = coverWidth,
                height = coverHeight
            )
        }.getOrNull()
    }

    private fun scaleToMaxEdge(source: Bitmap, maxEdge: Int): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= maxEdge) return source
        val ratio = maxEdge.toFloat() / longest
        return Bitmap.createScaledBitmap(
            source,
            (source.width * ratio).toInt().coerceAtLeast(1),
            (source.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private companion object {
        const val TAG = "RainMusicTag"
        const val MAX_COVER_EDGE = 1080
    }
}

/** 面向用户的格式名：优先扩展名，拿不到就退回 MIME 后半段，绝不显示空串 */
internal fun Song.formatLabel(): String {
    val ext = uri.lastPathSegment.orEmpty().substringAfterLast('.', "")
    if (ext.isNotBlank() && ext.length <= 5) return ext.uppercase()
    return mimeType.substringAfter('/', "").uppercase().ifBlank { "?" }
}
