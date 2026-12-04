package com.xingsen.rainmusic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.hiddenSongsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "hidden_songs")

/**
 * 隐藏歌曲集合。
 *
 * 只存 MediaStore id 的字符串集合，不存歌曲快照：媒体库变化（用户删了文件）时
 * 脏 id 自然失效，不需要清理逻辑；代价是「隐藏歌曲」页必须和当前扫描结果求交集，
 * 找不到对应歌曲的 id 就不展示。
 */
class HiddenSongsRepository(private val context: Context) {

    val hiddenIds: Flow<Set<Long>> = context.hiddenSongsDataStore.data.map { prefs ->
        (prefs[KEY_HIDDEN] ?: emptySet()).mapNotNull { it.toLongOrNull() }.toSet()
    }

    suspend fun isHidden(id: Long): Boolean =
        hiddenIds.first().contains(id)

    suspend fun hide(id: Long) {
        context.hiddenSongsDataStore.edit { prefs ->
            prefs[KEY_HIDDEN] = (prefs[KEY_HIDDEN] ?: emptySet()) + id.toString()
        }
    }

    suspend fun unhide(id: Long) {
        context.hiddenSongsDataStore.edit { prefs ->
            prefs[KEY_HIDDEN] = (prefs[KEY_HIDDEN] ?: emptySet()) - id.toString()
        }
    }

    /** 一次性恢复全部隐藏歌曲（隐藏页顶部入口） */
    suspend fun clear() {
        context.hiddenSongsDataStore.edit { it.remove(KEY_HIDDEN) }
    }

    companion object {
        private val KEY_HIDDEN = stringSetPreferencesKey("hidden_song_ids")
    }
}
