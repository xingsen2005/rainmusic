package com.xingsen.rainmusic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.playStatsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "play_stats")

/**
 * 播放次数统计。
 *
 * 存成一行一个 `id:count` 的字符串而不是 N 个 Preferences 键：
 * DataStore 的键是 protobuf map，几百个 id 各占一个键反而更大、读盘更慢，
 * 而且删除媒体后要逐个清理。字符串编码只用一个键，读写都是一次 map 操作。
 *
 * 计数上限没做裁剪：631 首歌约 8KB，远不到需要压缩的规模；
 * 真要爆了再换成"只保留 top N + 其余丢弃"的策略。
 */
class PlayStatsRepository(private val context: Context) {

    val playCounts: Flow<Map<Long, Int>> = context.playStatsDataStore.data.map { prefs ->
        decode(prefs[KEY_COUNTS])
    }

    /** 播放一次；同一首歌在同一次连续播放里只应调用一次（调用方负责去重） */
    suspend fun recordPlay(songId: Long) {
        context.playStatsDataStore.edit { prefs ->
            val counts = decode(prefs[KEY_COUNTS]).toMutableMap()
            counts[songId] = (counts[songId] ?: 0) + 1
            prefs[KEY_COUNTS] = encode(counts)
        }
    }

    suspend fun clear() {
        context.playStatsDataStore.edit { it.remove(KEY_COUNTS) }
    }

    private fun decode(raw: String?): Map<Long, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = HashMap<Long, Int>()
        for (entry in raw.split(',')) {
            val sep = entry.indexOf(':')
            if (sep <= 0) continue
            val id = entry.substring(0, sep).toLongOrNull() ?: continue
            val count = entry.substring(sep + 1).toIntOrNull() ?: continue
            if (count > 0) result[id] = count
        }
        return result
    }

    private fun encode(counts: Map<Long, Int>): String =
        counts.entries.joinToString(",") { "${it.key}:${it.value}" }

    companion object {
        private val KEY_COUNTS = stringPreferencesKey("play_counts")
    }
}
