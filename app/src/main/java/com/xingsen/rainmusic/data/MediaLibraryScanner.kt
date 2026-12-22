package com.xingsen.rainmusic.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * 媒体库扫描总入口：把系统媒体库与自定义文件夹两个来源合并成一份歌曲清单。
 *
 * 抽成独立类是因为有两个调用方——`LibraryViewModel`（界面主链路）和 `MainActivity`
 * （桌面快捷方式在队列为空时临时取一堆可播的歌）。合并与去重规则只能有一份，
 * 否则两处会慢慢跑偏成"快捷方式播出来的歌和列表里的不是一回事"。
 */
class MediaLibraryScanner(context: Context) {

    private val appContext = context.applicationContext
    private val mediaStore = MediaStoreRepository(appContext)
    private val folderScanner = FolderSongScanner(appContext)
    private val artworkResolver = ArtworkResolver(appContext)

    /**
     * 是否已拿到音频读取权限。
     *
     * 扫描前必须知道这件事：没有权限时 `MediaStore` 查询会抛 `SecurityException`、
     * 结果与"库里本来就没有歌"完全无法区分，于是上层会把一次空扫描缓存成"已扫过"，
     * 用户授权后界面就停在空列表上，只能去设置里手动扫——这正是首次运行的典型故障。
     */
    fun hasAudioPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    suspend fun scan(
        config: MediaSourceConfig,
        onProgress: (FolderSongScanner.Progress) -> Unit = {}
    ): List<Song> = withContext(Dispatchers.IO) {
        val storeSongs = mediaStore.scanSongs(config)
        val folderSongs = folderScanner.scan(
            folders = config.customFolders,
            minDurationMs = config.effectiveMinDurationMs,
            onProgress = onProgress
        )
        merge(storeSongs, folderSongs)
    }

    /** 每张专辑的封面 Uri（null = 确认没有封面，走占位图）。扫描结束后算一次 */
    suspend fun resolveArtwork(
        songs: List<Song>,
        onProgress: ((Map<Long, Uri?>) -> Unit)? = null
    ): Map<Long, Uri?> = artworkResolver.resolveAll(songs, onProgress)

    /** 标签编辑改了内嵌封面：让这张专辑的封面重新解一次 */
    fun invalidateArtwork(albumId: Long) = artworkResolver.invalidate(albumId)

    /** 媒体库整体变化：系统封面表的探测结论可能过期，整份索引作废 */
    fun invalidateArtworkIndex() = artworkResolver.invalidateIndex()

    fun groupAlbums(songs: List<Song>, covers: Map<Long, Uri?>) =
        mediaStore.groupAlbums(songs, covers)

    fun groupArtists(songs: List<Song>, albums: List<com.xingsen.rainmusic.data.model.Album>) =
        mediaStore.groupArtists(songs, albums)

    /**
     * 同一首歌可能既在媒体库里、又在自定义文件夹里（自定义目录本来就在内部存储上）。
     *
     * 按 Uri 去重行不通：MediaStore 给的是 `content://media/external/audio/media/123`，
     * SAF 给的是 `content://...documents/tree/.../document/...`，指向同一个文件却毫无相似性。
     * 只能按「标题 + 艺术家 + 时长」近似判重，命中时保留媒体库那条——
     * 它有封面、有流派归属、能进专辑详情页，信息量严格多于 SAF 那条。
     */
    private fun merge(storeSongs: List<Song>, folderSongs: List<Song>): List<Song> {
        if (folderSongs.isEmpty()) return storeSongs
        if (storeSongs.isEmpty()) return folderSongs.sortedBySortKey()

        // O(n×m) 的逐条比对改成「(标题, 艺术家, 时长秒)」哈希索引做 O(n+m)。
        // 判重语义与旧实现完全一致：标题、艺术家全等，且时长差 |Δ| < 1000ms。
        // 秒级粒度下相差 1 秒的两首都有可能落在阈值内（例如 999ms 与 2000ms 差 1001ms 不算，
        // 但 999ms 与 1998ms 算），所以各查 [sec-1, sec, sec+1] 三个桶再按原条件精确确认。
        val storeIndex = HashMap<String, HashMap<Int, MutableList<Song>>>()
        for (existing in storeSongs) {
            storeIndex.getOrPut(existing.title + '\u0000' + existing.artist) { HashMap() }
                .getOrPut((existing.durationMs / 1000L).toInt()) { ArrayList(1) }
                .add(existing)
        }
        val folderOnly = folderSongs.filter { folderSong ->
            val buckets = storeIndex[folderSong.title + '\u0000' + folderSong.artist]
            if (buckets == null) {
                true
            } else {
                val sec = (folderSong.durationMs / 1000L).toInt()
                var matched = false
                for (s in sec - 1..sec + 1) {
                    val list = buckets[s] ?: continue
                    if (list.any { existing -> matches(existing, folderSong) }) {
                        matched = true
                        break
                    }
                }
                !matched
            }
        }
        return (storeSongs + folderOnly).sortedBySortKey()
    }

    private fun matches(a: Song, b: Song): Boolean =
        a.title == b.title && a.artist == b.artist && abs(a.durationMs - b.durationMs) < 1000L

    private fun List<Song>.sortedBySortKey(): List<Song> =
        sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.sortKey })
}
