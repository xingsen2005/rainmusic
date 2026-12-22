package com.xingsen.rainmusic.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 用户自建列表。
 *
 * 只存歌曲 id，不存歌曲快照——和隐藏歌曲同一套理由：文件被删/被移走后脏 id 自然失效，
 * 不需要清理逻辑；代价是展示时必须与当前扫描结果求交集，找不到的歌不显示。
 *
 * 系统里没有"默认列表"这条记录：它就是"全部可见歌曲"。默认列表不可移除、不可重命名，
 * 名称由 `R.string.default_list` 提供，所以这里用 [DEFAULT_ID] 做占位标识，
 * 存储层永远不会写下它。
 */
data class Playlist(
    val id: String,
    val name: String,
    val songIds: List<Long> = emptyList()
) {
    val isDefault: Boolean get() = id == DEFAULT_ID

    companion object {
        const val DEFAULT_ID = "default"

        /** 单条列表的存储形态：一个列表一个键，改一首歌只重写这一条（T-MEM-06） */
        fun encodeOne(playlist: Playlist): String {
            val ids = JSONArray()
            playlist.songIds.forEach { ids.put(it) }
            return JSONObject()
                .put("id", playlist.id)
                .put("name", playlist.name)
                .put("songIds", ids)
                .toString()
        }

        fun decodeOne(raw: String?): Playlist? {
            if (raw.isNullOrBlank()) return null
            return runCatching { parse(JSONObject(raw)) }.getOrNull()
        }

        /** 旧版整份数组的存储形态：只用于迁移，新数据按 [encodeOne] 存 */
        fun encode(list: List<Playlist>): String {
            val array = JSONArray()
            list.forEach { array.put(JSONObject(encodeOne(it))) }
            return array.toString()
        }

        /** 脏数据跳过单条，不让一条坏记录把整份列表吞掉 */
        fun decode(raw: String?): List<Playlist> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        parse(item)?.let(::add)
                    }
                }
            }.getOrDefault(emptyList())
        }

        private fun parse(item: JSONObject): Playlist? {
            val id = item.optString("id")
            val name = item.optString("name")
            if (id.isBlank() || name.isBlank() || id == DEFAULT_ID) return null
            val ids = item.optJSONArray("songIds")
            val songIds = buildList {
                if (ids != null) {
                    for (i in 0 until ids.length()) {
                        val value = ids.optLong(i, 0L)
                        if (value != 0L) add(value)
                    }
                }
            }
            return Playlist(id = id, name = name, songIds = songIds)
        }
    }
}
