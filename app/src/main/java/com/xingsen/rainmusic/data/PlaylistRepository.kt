package com.xingsen.rainmusic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.random.Random

private val Context.playlistDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "playlists")

/**
 * 自建列表的持久化。
 *
 * 整份列表序列化成一个字符串键（而不是每个列表一个键）：列表要保序，DataStore 的
 * stringSet 无序；而列表数量是十几条的量级，整存整取不会有性能问题。
 *
 * 写入一律"读-改-写"整份：并发两个入口（歌曲更多操作、列表下拉）改同一份数据时，
 * DataStore 的 edit 是串行的，不会丢更新。
 */
class PlaylistRepository(private val context: Context) {

    val playlists: Flow<List<Playlist>> = context.playlistDataStore.data
        .map { it[KEY_LIST] }.map { Playlist.decode(it) }

    suspend fun current(): List<Playlist> = playlists.first()

    /**
     * 新建列表。名称为空或与已有列表重名时返回 null，由调用方提示。
     *
     * 重名判断不区分大小写与首尾空格：用户看到的是两个一模一样的名字，
     * 分不清哪个是哪个，等于没做成。
     */
    suspend fun create(rawName: String): Playlist? {
        val name = rawName.trim()
        if (name.isEmpty()) return null
        var created: Playlist? = null
        context.playlistDataStore.edit { prefs ->
            val list = Playlist.decode(prefs[KEY_LIST]).toMutableList()
            if (list.any { it.name.equals(name, ignoreCase = true) }) return@edit
            val playlist = Playlist(id = newId(), name = name)
            list += playlist
            prefs[KEY_LIST] = Playlist.encode(list)
            created = playlist
        }
        return created
    }

    suspend fun remove(id: String) {
        context.playlistDataStore.edit { prefs ->
            val list = Playlist.decode(prefs[KEY_LIST]).filterNot { it.id == id }
            prefs[KEY_LIST] = Playlist.encode(list)
        }
    }

    /**
     * 加歌。返回是否真的加进去了——已存在时不重复添加（同一首歌在一个列表里出现两次
     * 没有任何意义），调用方据此给不同的提示。
     */
    suspend fun addSong(id: String, songId: Long): Boolean {
        var added = false
        context.playlistDataStore.edit { prefs ->
            val list = Playlist.decode(prefs[KEY_LIST]).toMutableList()
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) return@edit
            val target = list[index]
            if (target.songIds.contains(songId)) return@edit
            list[index] = target.copy(songIds = target.songIds + songId)
            prefs[KEY_LIST] = Playlist.encode(list)
            added = true
        }
        return added
    }

    suspend fun removeSong(id: String, songId: Long) {
        context.playlistDataStore.edit { prefs ->
            val list = Playlist.decode(prefs[KEY_LIST]).toMutableList()
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) return@edit
            val target = list[index]
            list[index] = target.copy(songIds = target.songIds - songId)
            prefs[KEY_LIST] = Playlist.encode(list)
        }
    }

    /**
     * id 用时间戳 + 随机后缀，而不是自增序号：自增要靠"当前最大值 +1"，
     * 两个入口并发新建时可能拿到同一个号；乱序 id 对人类也不可见，没有可读性损失。
     */
    private fun newId(): String =
        System.currentTimeMillis().toString(36) + "-" + Random.nextInt(0, 0x10000).toString(16)

    private companion object {
        val KEY_LIST = stringPreferencesKey("playlists_json")
    }
}
