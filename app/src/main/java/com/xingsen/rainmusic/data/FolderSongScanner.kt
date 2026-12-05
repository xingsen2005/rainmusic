package com.xingsen.rainmusic.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 合成 ID：自定义文件夹里的歌曲没有 MediaStore `_ID`，必须自己造一个。
 *
 * 用 Uri 字符串的 hashCode 而不是递增序号，是为了让同一个文件每次扫描得到同一个 ID——
 * 收藏、隐藏、播放次数全是按 ID 落盘的，ID 一变这些数据就全对不上了。
 * 高位置 1 是为了和 MediaStore 的自增 ID 拉开距离（后者目前是百万量级），
 * 避免"某天系统媒体库的 ID 正好长到我的合成区间"这种没法排查的串号。
 */
object SyntheticId {

    const val BASE = 1L shl 40

    fun isSynthetic(id: Long): Boolean = id >= BASE

    fun of(key: String): Long = BASE + (key.hashCode().toLong() and 0xFFFF_FFFFL)
}

/**
 * 自定义文件夹扫描器（SAF）。
 *
 * 为什么不用裸路径：Android 10+ 分区存储下读不到别人的目录，`/storage/emulated/0/QQMusic`
 * 只是个展示用的字符串。真正的访问凭证是用户经 `ACTION_OPEN_DOCUMENT_TREE` 授权、
 * 再由 `takePersistableUriPermission` 持久化的 tree Uri。
 *
 * 元数据只能靠 [MediaMetadataRetriever] 逐个文件读（SAF 不提供标签索引），
 * 单文件约 20–60ms，所以并发 4 路跑；文件多时依然慢，这是选择 SAF 路线的固有代价。
 */
class FolderSongScanner(private val context: Context) {

    data class Progress(val scanned: Int, val total: Int, val found: Int)

    /** 一次扫描的中间产物：只有真正能解出时长的才算候选 */
    private data class AudioDoc(val uri: Uri, val name: String, val mimeType: String, val size: Long, val modifiedSec: Long)

    /**
     * 扫描全部自定义文件夹并合并。
     *
     * [minDurationMs] 为 0 表示不过滤；否则丢掉时长读不出来或不足门槛的文件
     * （读不出时长的一律丢掉——宁可少一首，也不要把铃声塞进音乐库）。
     */
    suspend fun scan(
        folders: List<CustomFolder>,
        minDurationMs: Long,
        onProgress: (Progress) -> Unit = {}
    ): List<Song> = withContext(Dispatchers.IO) {
        if (folders.isEmpty()) return@withContext emptyList()

        val docs = mutableListOf<AudioDoc>()
        folders.forEach { folder -> docs += listAudioDocs(folder) }
        if (docs.isEmpty()) return@withContext emptyList()

        onProgress(Progress(0, docs.size, 0))
        val semaphore = Semaphore(MAX_CONCURRENCY)
        var done = 0
        var found = 0
        val counterLock = Any()

        val songs = coroutineScope {
            docs.map { doc ->
                async {
                    val song = semaphore.withPermit { readSong(doc, minDurationMs) }
                    synchronized(counterLock) {
                        done++
                        if (song != null) found++
                        // 进度回调按 5% 节流，避免几百首时疯狂重绘
                        if (done % 16 == 0 || done == docs.size) {
                            onProgress(Progress(done, docs.size, found))
                        }
                    }
                    song
                }
            }.awaitAll()
        }

        songs.filterNotNull().distinctBy { it.id }
    }

    // ---------- 目录遍历 ----------

    /**
     * BFS 收集音频文件。
     *
     * 用队列而不是递归：目录极深时递归会把栈吃穿，而这里是 IO 线程，栈很小。
     * 同时限制总访问数与深度，防止用户误选 `/` 或存在符号链接环时把设备拖死。
     */
    private fun listAudioDocs(folder: CustomFolder): List<AudioDoc> {
        val treeUri = runCatching { Uri.parse(folder.treeUri) }.getOrNull() ?: return emptyList()
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return emptyList()

        val result = mutableListOf<AudioDoc>()
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add(rootId to 0)
        var visitedDirs = 0
        var visitedFiles = 0

        while (queue.isNotEmpty()) {
            if (visitedDirs >= MAX_DIRS || visitedFiles >= MAX_FILES) {
                Log.w(TAG, "scan truncated for ${folder.displayName}: dirs=$visitedDirs files=$visitedFiles")
                break
            }
            val (docId, depth) = queue.removeFirst()
            visitedDirs++
            val childrenUri =
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            try {
                context.contentResolver.query(childrenUri, PROJECTION, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                    val modifiedIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    while (cursor.moveToNext()) {
                        val childId = cursor.getString(idIdx) ?: continue
                        val name = cursor.getString(nameIdx).orEmpty()
                        val mime = cursor.getString(mimeIdx).orEmpty()
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < MAX_DEPTH) queue.add(childId to (depth + 1))
                            continue
                        }
                        if (!isAudio(name, mime)) continue
                        visitedFiles++
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        result += AudioDoc(
                            uri = childUri,
                            name = name,
                            mimeType = mime,
                            size = if (cursor.isNull(sizeIdx)) 0L else cursor.getLong(sizeIdx),
                            modifiedSec = (if (cursor.isNull(modifiedIdx)) 0L else cursor.getLong(modifiedIdx)) / 1000
                        )
                    }
                }
            } catch (e: SecurityException) {
                // 授权被用户撤销或目录已删除：跳过该文件夹，不影响其它来源
                Log.w(TAG, "permission lost for ${folder.displayName}", e)
                return result
            } catch (e: Exception) {
                Log.w(TAG, "query failed under ${folder.displayName}", e)
            }
        }
        return result
    }

    /**
     * 音频判定：优先信 MIME，其次看扩展名。
     *
     * 不少第三方文件管理器把 flac/ape 报成 `application/octet-stream`，
     * 只看 MIME 会漏掉整批文件，所以扩展名必须兜底。
     */
    private fun isAudio(name: String, mime: String): Boolean {
        if (mime.startsWith("audio/")) return true
        if (mime == "application/ogg") return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in AUDIO_EXTENSIONS
    }

    // ---------- 单文件元数据 ----------

    private fun readSong(doc: AudioDoc, minDurationMs: Long): Song? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, doc.uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: return null
            if (durationMs <= 0L) return null
            if (minDurationMs > 0L && durationMs < minDurationMs) return null

            val fallbackTitle = doc.name.substringBeforeLast('.').ifBlank { doc.name }
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim().orEmpty().ifBlank { fallbackTitle }
            // MediaStore 会把缺失标签写成 "<unknown>"，这里同样归一化，
            // 否则列表里会冒出成片的 "<unknown>" 艺术家
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim().orEmpty().normalizeUnknown()
                .ifBlank {
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                        ?.trim().orEmpty().normalizeUnknown()
                }
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim().orEmpty().normalizeUnknown()
            val year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?.trim()?.toIntOrNull() ?: 0
            val track = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0

            val key = SortKeyUtil.sortKey(title)
            Song(
                id = SyntheticId.of(doc.uri.toString()),
                uri = doc.uri,
                title = title,
                artist = artist,
                // 专辑/艺术家分组键必须由名字派生：同一张专辑的多个文件要聚到一起，
                // 用文件路径派生会把它们拆成一首一个"专辑"
                artistId = SyntheticId.of("artist:" + artist.ifBlank { UNKNOWN_ARTIST }),
                album = album,
                albumId = SyntheticId.of("album:" + album.ifBlank { UNKNOWN_ALBUM }),
                durationMs = durationMs,
                sizeBytes = doc.size,
                dateAddedSec = doc.modifiedSec,
                year = year,
                track = track,
                mimeType = doc.mimeType,
                bitrateKbps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull()?.let { (it / 1000).toInt() },
                sampleRateHz = null,
                bitDepth = null,
                sortKey = key,
                initial = SortKeyUtil.initial(key)
            )
        } catch (e: Exception) {
            Log.w(TAG, "metadata failed: ${doc.name}", e)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun String.normalizeUnknown(): String =
        if (equals("<unknown>", ignoreCase = true)) "" else this

    companion object {
        private const val TAG = "RainMusicFolderScan"

        /** 并发读元数据的路数：4 路在多数设备上已能吃满 IO，再高只会互相抢 */
        private const val MAX_CONCURRENCY = 4

        /** 防御性上限：误选根目录时不要把整机遍历一遍 */
        private const val MAX_DIRS = 2_000
        private const val MAX_FILES = 20_000
        private const val MAX_DEPTH = 12

        private const val UNKNOWN_ARTIST = "未知艺术家"
        private const val UNKNOWN_ALBUM = "未知专辑"

        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "flac", "m4a", "aac", "ogg", "oga", "opus", "wav",
            "wma", "ape", "alac", "aiff", "aif", "dsf", "dff", "mka", "mp2", "mid", "midi"
        )

        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
    }
}
