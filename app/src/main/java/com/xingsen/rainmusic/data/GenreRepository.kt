package com.xingsen.rainmusic.data

import android.content.ContentResolver
import android.content.Context
import android.provider.MediaStore
import com.xingsen.rainmusic.data.model.Genre
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 流派数据源。
 *
 * MediaStore 不把流派放在 `Audio.Media` 表上（API 30 才有 `GENRE` 列，且很多 ROM
 * 不填），流派实际存在独立的两张表：`Audio.Genres` 与 `Audio.Genres.Members`。
 * 所以先扫流派清单，再按需查某个流派下的歌曲 id。
 *
 * 全量扫 631 首的流派时，逐个 genre 查 members 会有 N 次 IPC；流派通常几十个，
 * 单次查询走索引，实测总耗时与一次全表扫描同量级，可以接受，换来的是
 * API 24~35 全版本一致的取数路径。
 */
class GenreRepository(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    suspend fun scanGenres(): List<Genre> = withContext(Dispatchers.IO) {
        val result = mutableListOf<Genre>()
        try {
            resolver.query(
                GENRES_URI,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
                null,
                null,
                MediaStore.Audio.Genres.NAME
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val name = cursor.getString(1).orEmpty().trim()
                    if (name.isEmpty()) continue
                    val count = countMembers(id)
                    if (count <= 0) continue // 空流派（只剩历史元数据）不展示
                    val key = SortKeyUtil.sortKey(name)
                    result += Genre(
                        id = id,
                        name = name,
                        songCount = count,
                        sortKey = key,
                        initial = SortKeyUtil.initial(key)
                    )
                }
            }
        } catch (_: SecurityException) {
            return@withContext emptyList()
        } catch (_: IllegalArgumentException) {
            // 个别 ROM 没有 Genres 表，按"无流派数据"处理
            return@withContext emptyList()
        }
        result.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.sortKey })
    }

    /** 某流派下的歌曲 id 集合。详情页拿它与已扫描歌曲求交集，拿到完整 Song 对象 */
    suspend fun songIdsOf(genreId: Long): Set<Long> = withContext(Dispatchers.IO) {
        val ids = mutableSetOf<Long>()
        try {
            resolver.query(
                membersUri(genreId),
                arrayOf(MediaStore.Audio.Media._ID),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) ids += cursor.getLong(0)
            }
        } catch (_: Exception) {
            return@withContext emptySet()
        }
        ids
    }

    private fun countMembers(genreId: Long): Int {
        return try {
            resolver.query(membersUri(genreId), arrayOf(MediaStore.Audio.Media._ID), null, null, null)
                ?.use { it.count }
                ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun membersUri(genreId: Long) =
        MediaStore.Audio.Genres.Members.getContentUri(VOLUME, genreId)

    companion object {
        /** 旧版本的 volume 名，API 29+ 的 VOLUME_EXTERNAL 值也是 "external" */
        private const val VOLUME = "external"

        @Suppress("DEPRECATION")
        private val GENRES_URI = MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI
    }
}
