package com.xingsen.rainmusic.data

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 专辑封面解析器：系统专辑封面表 → 音频内嵌图 → 放弃（走占位图）。
 *
 * 为什么要两层：`content://media/external/audio/albumart/<albumId>` 依赖 MediaProvider
 * 事先把封面抽出来存成缩略图。两条路径会拿不到：
 * 1. 自定义文件夹（SAF）里的歌没有 MediaStore 记录，albumId 是我们自己合成的，天然无此表项；
 * 2. 部分 ROM / 部分容器（如 FLAC）在媒体扫描时不会抽封面，表项存在性并不由我们控制。
 * 这两种情况下单靠 albumart 就是"所有封面都是占位图"，所以补一层内嵌图兜底：
 * 用 [MediaMetadataRetriever] 从文件里取 `embeddedPicture`，落盘到 `cacheDir/album_art`，
 * 之后按文件命中，第二次启动不再解码。
 *
 * 顺序不能反：albumart 是系统已缩好的小图，一次 open 就够；内嵌图往往几 MB，
 * Flac 还可能是 1000px 以上的 PNG，能省则省。
 */
class ArtworkResolver(context: Context) {

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val cacheDir = File(appContext.cacheDir, "album_art")

    /**
     * 进程内记忆：key 是 albumId，value 是 Uri 或 [NO_ART]。
     * LruCache 存不了 null，而"确认没有封面"本身是要缓存的结论——否则每次扫描都要
     * 重新 open 一次 albumart 再解一次文件头。
     */
    private val memory = HashMap<Long, Any>()

    /**
     * 为每张专辑解析一个可用封面 Uri。
     *
     * 同一张专辑只取一首样本曲（封面是专辑级属性，逐首解等于重复劳动）；
     * 解不出来的专辑返回 null，由调用方落到对应占位图。
     */
    suspend fun resolveAll(songs: List<Song>): Map<Long, Uri?> = withContext(Dispatchers.IO) {
        val sample = LinkedHashMap<Long, Song>()
        for (song in songs) {
            if (!sample.containsKey(song.albumId)) sample[song.albumId] = song
        }

        val result = LinkedHashMap<Long, Uri?>(sample.size)
        for ((albumId, song) in sample) {
            result[albumId] = resolveOne(albumId, song.uri)
        }
        result
    }

    private fun resolveOne(albumId: Long, songUri: Uri): Uri? {
        memory[albumId]?.let { cached ->
            return if (cached === NO_ART) null else cached as Uri
        }

        val resolved = fromSystemTable(albumId) ?: fromEmbeddedPicture(albumId, songUri)
        memory[albumId] = resolved ?: NO_ART
        if (resolved == null) Log.d(TAG, "no artwork for album=$albumId")
        return resolved
    }

    /** 系统专辑封面表；合成 ID 不必查（一定不存在），省一次异常 */
    private fun fromSystemTable(albumId: Long): Uri? {
        if (SyntheticId.isSynthetic(albumId)) return null
        val uri = Uri.withAppendedPath(ALBUM_ART_URI, albumId.toString())
        return if (canRender(uri)) uri else null
    }

    /**
     * 探测这张封面能不能真的解码出像素（只读图片头，不分配位图）。
     *
     * 只判断"能不能 open"不够：缺封面时有的 provider 会给出长度未知的空流，
     * 交给 Coil 还是解码失败、还是占位图——那这层兜底就白写了。
     * 用 `inJustDecodeBounds` 读一次尺寸，能拿到宽高才算数。
     */
    private fun canRender(uri: Uri): Boolean = try {
        resolver.openInputStream(uri)?.use { input ->
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(input, null, options)
            options.outWidth > 0 && options.outHeight > 0
        } ?: false
    } catch (e: Exception) {
        false
    }

    /** 内嵌图兜底：解一次、落盘、之后直接命中文件 */
    private fun fromEmbeddedPicture(albumId: Long, songUri: Uri): Uri? {
        val file = cacheFile(albumId)
        if (file.exists() && file.length() > 0L) return Uri.fromFile(file)

        val bytes = extractEmbeddedPicture(songUri) ?: return null
        return runCatching {
            cacheDir.mkdirs()
            file.writeBytes(bytes)
            if (file.length() > 0L) Uri.fromFile(file) else null
        }.getOrElse {
            Log.w(TAG, "write artwork failed for album=$albumId", it)
            null
        }
    }

    private fun extractEmbeddedPicture(songUri: Uri): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, songUri)
            retriever.embeddedPicture
        } catch (e: Exception) {
            // 单个文件读不出封面是常态（无标签、损坏、容器不支持），不打扰用户
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** 合成 ID 加前缀，避免与真实 albumId 撞文件名 */
    private fun cacheFile(albumId: Long): File =
        File(cacheDir, if (SyntheticId.isSynthetic(albumId)) "s$albumId" else "a$albumId")

    private companion object {
        val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
        const val TAG = "RainArtwork"

        /** null 的替身：HashMap 允许 null 值，但这里要区分"没算过"与"算过没有" */
        val NO_ART = Any()
    }
}
