package com.xingsen.rainmusic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.playbackMemoryDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "playback_memory"
)

/**
 * 「上次听到哪儿」——播放位置的持久化。
 *
 * 为什么单独开一个 DataStore 而不是塞进 `SettingsRepository`：
 * 前者是**播放过程**的高频写入（暂停、切歌、退到后台都会写），后者是用户设置；
 * 混在一个文件里等于每次暂停都要重算整份设置的状态流，进而触发无谓的重组。
 *
 * 只记 id 与位置，不记整个队列：队列可以由当前媒体库重建（`library.songs`），
 * 而库是会变的（文件被删、扫描范围改了）。存 id 的好处是"歌不在了"这种情况
 * 天然降级成"从头开始"，不会恢复出一个满是空洞的队列。
 */
class PlaybackMemoryRepository(private val context: Context) {

    /** 上次播放的歌曲 id；`null` 表示还没播过任何东西（首次运行） */
    suspend fun lastSongId(): Long? =
        runCatching { context.playbackMemoryDataStore.data.first()[KEY_SONG_ID] }.getOrNull()

    /** 上次播放到的位置（毫秒）。恢复时若大于时长会被播放器自动夹紧，不必额外校验 */
    suspend fun lastPositionMs(): Long =
        runCatching { context.playbackMemoryDataStore.data.first()[KEY_POSITION] ?: 0L }
            .getOrDefault(0L)

    suspend fun save(songId: Long, positionMs: Long) {
        runCatching {
            context.playbackMemoryDataStore.edit { prefs ->
                prefs[KEY_SONG_ID] = songId
                prefs[KEY_POSITION] = positionMs.coerceAtLeast(0L)
            }
        }
    }

    // ---------- 按列表记忆 ----------

    /**
     * 每个列表各自记住"上次播到哪一首"。
     *
     * 只记 songId 不记下标：列表的排序会变（用户改排序、加歌、洗牌），
     * 下标会指向错误的歌；id 在列表里搜一次即可，搜不到就当作没有记忆。
     *
     * 键里带列表 id（默认列表用 `__default__`，自建列表用它的 id），
     * 这样一个列表里播了 A 歌、切到另一个列表播了 B 歌，切回来仍是 A。
     */
    suspend fun lastSongIdFor(listId: String): Long? =
        runCatching {
            context.playbackMemoryDataStore.data.first()[listSongKey(listId)]?.toLongOrNull()
        }.getOrNull()

    suspend fun saveLastSongFor(listId: String, songId: Long) {
        runCatching {
            context.playbackMemoryDataStore.edit { prefs ->
                prefs[listSongKey(listId)] = songId.toString()
            }
        }
    }

    private fun listSongKey(listId: String) =
        stringPreferencesKey("list_song_$listId")

    private companion object {
        val KEY_SONG_ID = longPreferencesKey("last_song_id")
        val KEY_POSITION = longPreferencesKey("last_position_ms")
    }
}
