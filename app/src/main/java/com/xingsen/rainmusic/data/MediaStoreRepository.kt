package com.xingsen.rainmusic.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/**
 * 本地音频库唯一事实源：MediaStore。
 *
 * - 只读取 content:// Uri，不保存裸路径（分区存储兼容）；
 * - 查询条件：is_music != 0 且 duration > 0，过滤铃声/非音频；
 * - 权限未授予时返回空列表并由上层显示空态，不抛异常。
 */
class MediaStoreRepository(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    /** 扫描结果流（T02 先提供一次性扫描；T03 接入 ContentObserver 后自动刷新） */
    fun observeSongs(): Flow<List<Song>> = flow {
        emit(scanSongs(MediaSourceConfig.Default))
    }

    /**
     * 按媒体来源配置扫描系统媒体库。
     *
     * 30 秒门槛直接压进 SQL 而不是查出来再过滤：本地库常见 600+ 首，
     * 语音条/提示音能占掉相当比例，让 Cursor 少吐几行比在 Kotlin 侧 filter 更划算。
     */
    suspend fun scanSongs(config: MediaSourceConfig): List<Song> = withContext(Dispatchers.IO) {
        if (!config.useMediaStore) return@withContext emptyList()
        val minDuration = config.effectiveMinDurationMs
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ARTIST_ID,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.MIME_TYPE
            // 不查询 BITRATE / SAMPLERATE：部分厂商 ROM（如 MIUI）MediaStore 无此列，
            // 直接查询会抛 IllegalArgumentException: Invalid column samplerate。
            // 码率/采样率/位深统一由 FileInfoReader 通过 MediaExtractor/Retriever 获取。
        )

        val selection = buildString {
            append("${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0")
            if (minDuration > 0L) {
                append(" AND ${MediaStore.Audio.Media.DURATION} >= $minDuration")
            }
        }
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val songs = mutableListOf<Song>()
        try {
            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idx = ColumnIndex(cursor)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idx.id)
                    val title = cursor.getString(idx.title).orEmpty().ifBlank { "未命名歌曲" }
                    // MediaStore 在无标签时返回 "<unknown>" 字面量，统一归一化为空串，
                    // 交给 displayArtist/displayAlbum 走「未知艺术家/未知专辑」兜底
                    val artist = cursor.getString(idx.artist).orEmpty().normalizeUnknown()
                    val album = cursor.getString(idx.album).orEmpty().normalizeUnknown()
                    val albumId = cursor.getLong(idx.albumId)
                    val key = SortKeyUtil.sortKey(title)

                    songs += Song(
                        id = id,
                        uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString()),
                        title = title,
                        artist = artist,
                        artistId = cursor.getLong(idx.artistId),
                        album = album,
                        albumId = albumId,
                        durationMs = cursor.getLong(idx.duration),
                        sizeBytes = cursor.getLong(idx.size),
                        dateAddedSec = cursor.getLong(idx.dateAdded),
                        year = cursor.getInt(idx.year),
                        track = cursor.getInt(idx.track),
                        mimeType = cursor.getString(idx.mimeType).orEmpty(),
                        bitrateKbps = null, // FileInfoReader 按需读取
                        sampleRateHz = null, // FileInfoReader 按需读取
                        bitDepth = null, // T02-3 由 FileInfoReader 按需补全
                        sortKey = key,
                        initial = SortKeyUtil.initial(key)
                    )
                }
            }
        } catch (e: SecurityException) {
            // 权限未授予：上层展示空态与授权引导
            return@withContext emptyList()
        }

        songs.toList()
    }

    fun groupAlbums(songs: List<Song>, artwork: Map<Long, Uri?> = emptyMap()): List<Album> {
        val grouped = LinkedHashMap<Long, MutableList<Song>>()
        for (song in songs) {
            grouped.getOrPut(song.albumId) { mutableListOf() }.add(song)
        }
        return grouped.map { (albumId, items) ->
            val first = items.first()
            val key = SortKeyUtil.sortKey(first.displayAlbum)
            Album(
                id = albumId,
                name = first.album,
                artist = first.artist,
                songCount = items.size,
                totalDurationMs = items.sumOf { it.durationMs },
                year = items.firstOrNull { it.year > 0 }?.year ?: 0,
                // artwork 来自 ArtworkResolver（系统表 + 内嵌图兜底），已包含"查过没有"的结论；
                // 没查过时按老规矩拼 albumart，合成 ID 直接给 null——系统里不存在对应记录
                coverUri = when {
                    artwork.containsKey(albumId) -> artwork[albumId]
                    SyntheticId.isSynthetic(albumId) -> null
                    else -> albumArtUri(albumId)
                },
                sortKey = key,
                initial = SortKeyUtil.initial(key)
            )
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.sortKey })
    }

    fun groupArtists(songs: List<Song>, albums: List<Album>): List<Artist> {
        // 两张表的名字口径必须一致：专辑存的是原始 artist（可能为空串），
        // 艺术家这边用的是 displayArtist（空串会变成"未知艺术家"），
        // 直接拿两边原始值对齐会让"无艺术家"的那批人永远拿不到封面
        fun displayNameOf(raw: String) = raw.ifBlank { Song.UNKNOWN_ARTIST }

        val albumCounts = albums.groupingBy { displayNameOf(it.artist) }.eachCount()
        val grouped = LinkedHashMap<Long, MutableList<Song>>()
        for (song in songs) {
            grouped.getOrPut(song.artistId) { mutableListOf() }.add(song)
        }

        // 艺术家封面：取该艺术家首张有封面的专辑封面（封面已在扫描期解析过，
        // 含内嵌图兜底；这里只做挑选，不再发请求）
        val coverByArtist = LinkedHashMap<String, Uri>()
        for (album in albums) {
            val cover = album.coverUri ?: continue
            coverByArtist.getOrPut(displayNameOf(album.artist)) { cover }
        }

        return grouped.map { (artistId, items) ->
            val name = items.first().displayArtist
            val key = SortKeyUtil.sortKey(name)
            Artist(
                id = artistId,
                name = name,
                songCount = items.size,
                albumCount = albumCounts[name] ?: 0,
                coverUri = coverByArtist[name],
                sortKey = key,
                initial = SortKeyUtil.initial(key)
            )
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.sortKey })
    }

    fun albumArtUri(albumId: Long): Uri =
        Uri.withAppendedPath(ALBUM_ART_URI, albumId.toString())

    companion object {
        private val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
        const val TAG = "RainMusicMediaStore"
    }

    /** Cursor 列索引缓存，避免每次 getColumnIndex 字符串查找 */
    private class ColumnIndex(cursor: android.database.Cursor) {
        val id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val title = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val artistId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST_ID)
        val album = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val albumId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
        val duration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val size = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
        val dateAdded = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
        val year = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
        val track = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
        val mimeType = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
    }
}

/** MediaStore 用 "<unknown>" 表示缺失标签，视为空值 */
private fun String.normalizeUnknown(): String =
    if (equals("<unknown>", ignoreCase = true)) "" else this
