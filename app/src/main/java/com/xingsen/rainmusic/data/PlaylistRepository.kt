package com.xingsen.rainmusic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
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
 * **一个列表一个键**（[ITEM_PREFIX] + 列表 id，值为该列表的 JSON 对象），
 * 而不是整份列表打成一个 JSON 数组（T-MEM-06）：加一首歌只重写所属的那一条，
 * 写盘字节量与「歌曲数最多的那个列表」同阶，不再随列表数量增长。
 *
 * 顺序靠 [KEY_ORDER]（id 的 CSV）显式保存，因为 Preferences 里的键集合是 protobuf map，
 * 遍历顺序不稳定；列表数量是十几条的量级，这个顺序串很短。
 *
 * 写入一律 read-modify-write 单条，DataStore 的 `edit` 是串行的，并发入口不会丢更新。
 */
class PlaylistRepository(private val context: Context) {

    val playlists: Flow<List<Playlist>> = context.playlistDataStore.data.map { prefs ->
        readAll(prefs)
    }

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
            migrateLegacy(prefs)
            val existing = readAll(prefs)
            if (existing.any { it.name.equals(name, ignoreCase = true) }) return@edit
            val playlist = Playlist(id = newId(), name = name)
            prefs[itemKey(playlist.id)] = Playlist.encodeOne(playlist)
            prefs[KEY_ORDER] = (existing.map { it.id } + playlist.id).joinToString(",")
            created = playlist
        }
        return created
    }

    suspend fun remove(id: String) {
        context.playlistDataStore.edit { prefs ->
            migrateLegacy(prefs)
            prefs.remove(itemKey(id))
            val order = orderOf(prefs).filterNot { it == id }
            if (order.isEmpty()) prefs.remove(KEY_ORDER) else prefs[KEY_ORDER] = order.joinToString(",")
        }
    }

    /**
     * 加歌。返回是否真的加进去了——已存在时不重复添加（同一首歌在一个列表里出现两次
     * 没有任何意义），调用方据此给不同的提示。
     */
    suspend fun addSong(id: String, songId: Long): Boolean {
        var added = false
        context.playlistDataStore.edit { prefs ->
            migrateLegacy(prefs)
            val key = itemKey(id)
            val target = Playlist.decodeOne(prefs[key]) ?: return@edit
            if (target.songIds.contains(songId)) return@edit
            prefs[key] = Playlist.encodeOne(target.copy(songIds = target.songIds + songId))
            added = true
        }
        return added
    }

    suspend fun removeSong(id: String, songId: Long) {
        context.playlistDataStore.edit { prefs ->
            migrateLegacy(prefs)
            val key = itemKey(id)
            val target = Playlist.decodeOne(prefs[key]) ?: return@edit
            prefs[key] = Playlist.encodeOne(target.copy(songIds = target.songIds - songId))
        }
    }

    /**
     * 读出全部列表：顺序由 [KEY_ORDER] 决定，新键里没登记顺序的（理论上不该出现）排在后面。
     * 旧版整份 JSON（[LEGACY_LIST]）只在 [KEY_ORDER] 与新键都不存在时兜底，用于升级后的首次读取。
     */
    private fun readAll(prefs: Preferences): List<Playlist> {
        val items = HashMap<String, Playlist>()
        for ((key, value) in prefs.asMap()) {
            if (!key.name.startsWith(ITEM_PREFIX)) continue
            val playlist = Playlist.decodeOne(value as? String) ?: continue
            items[playlist.id] = playlist
        }
        if (items.isEmpty()) return Playlist.decode(prefs[LEGACY_LIST])
        val order = orderOf(prefs)
        if (order.isEmpty()) return items.values.sortedBy { it.id }
        return buildList(items.size) {
            for (id in order) items.remove(id)?.let(::add)
            addAll(items.values.sortedBy { it.id })
        }
    }

    private fun orderOf(prefs: Preferences): List<String> {
        val raw = prefs[KEY_ORDER] ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split(',').filter { it.isNotBlank() }
    }

    /**
     * 旧版整份 JSON → 一列表一个键（T-MEM-06 的一次性迁移）。
     *
     * 只在新键为空、旧键存在时执行：迁移完就删旧键，之后所有写路径都不再碰它。
     * 迁移与调用方的写入在同一次 `edit` 事务里，不会出现"旧键删了、新键没写"的破窗。
     */
    private fun migrateLegacy(prefs: MutablePreferences) {
        val raw = prefs[LEGACY_LIST] ?: return
        prefs.remove(LEGACY_LIST)
        if (prefs[KEY_ORDER] != null) return
        val legacy = Playlist.decode(raw)
        if (legacy.isEmpty()) return
        for (playlist in legacy) prefs[itemKey(playlist.id)] = Playlist.encodeOne(playlist)
        prefs[KEY_ORDER] = legacy.map { it.id }.joinToString(",")
    }

    private fun itemKey(id: String) = stringPreferencesKey(ITEM_PREFIX + id)

    /**
     * id 用时间戳 + 随机后缀，而不是自增序号：自增要靠"当前最大值 +1"，
     * 两个入口并发新建时可能拿到同一个号；乱序 id 对人类也不可见，没有可读性损失。
     */
    private fun newId(): String =
        System.currentTimeMillis().toString(36) + "-" + Random.nextInt(0, 0x10000).toString(16)

    private companion object {
        const val ITEM_PREFIX = "playlist_"
        val KEY_ORDER = stringPreferencesKey("playlist_order")
        /** 旧版整份 JSON 数组；只读一次做兜底，写新键后自然失效 */
        val LEGACY_LIST = stringPreferencesKey("playlists_json")
    }
}
