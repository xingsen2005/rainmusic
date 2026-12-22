package com.xingsen.rainmusic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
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
 *
 * 存储按 `id / 64` 分桶（[BUCKET_PREFIX] + 桶号，每桶最多 64 个 id 的 StringSet，T-MEM-06）：
 * 隐藏/取消隐藏只重写**一个**桶，而不是把整个隐藏集合重新序列化一遍。
 * 全选隐藏是一次事务写若干桶，与以前一次写全集同量级，但不再随曲库增长线性变差。
 */
class HiddenSongsRepository(private val context: Context) {

    val hiddenIds: Flow<Set<Long>> = context.hiddenSongsDataStore.data.map { prefs ->
        val result = HashSet<Long>()
        for ((key, value) in prefs.asMap()) {
            if (!key.name.startsWith(BUCKET_PREFIX)) continue
            @Suppress("UNCHECKED_CAST")
            val set = value as? Set<String> ?: continue
            for (raw in set) raw.toLongOrNull()?.let(result::add)
        }
        // 迁移尚未发生前（升级后第一次读），旧键仍是唯一数据源
        for (raw in prefs[LEGACY_HIDDEN] ?: emptySet()) raw.toLongOrNull()?.let(result::add)
        result
    }

    suspend fun isHidden(id: Long): Boolean =
        hiddenIds.first().contains(id)

    suspend fun hide(id: Long) {
        context.hiddenSongsDataStore.edit { prefs ->
            migrateLegacy(prefs)
            val key = bucketKey(bucketOf(id))
            prefs[key] = ((prefs[key] ?: emptySet()) + id.toString())
        }
    }

    /**
     * 批量隐藏：**一次** DataStore 事务写完全部 id。
     *
     * 必须批量：`edit` 每调用一次就落一次盘，而 [hiddenIds] 的每次新值又会驱动
     * `LibraryViewModel.rebuild()` + 列表全量重组。逐首调用等于「N 次 IO + N 轮重组」，
     * 实测全选 579 首隐藏要 15 秒以上，期间计数一路 631 → 579 → 436 → 0 地掉。
     * 一次事务之后只有一次发射，列表直接收敛到最终状态。
     */
    suspend fun hideAll(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        context.hiddenSongsDataStore.edit { prefs ->
            migrateLegacy(prefs)
            val byBucket = HashMap<Int, MutableSet<String>>()
            for (id in ids) byBucket.getOrPut(bucketOf(id)) { HashSet() } += id.toString()
            for ((bucket, values) in byBucket) {
                val key = bucketKey(bucket)
                prefs[key] = (prefs[key] ?: emptySet()) + values
            }
        }
    }

    suspend fun unhide(id: Long) {
        context.hiddenSongsDataStore.edit { prefs ->
            migrateLegacy(prefs)
            val key = bucketKey(bucketOf(id))
            val next = (prefs[key] ?: emptySet()) - id.toString()
            if (next.isEmpty()) prefs.remove(key) else prefs[key] = next
        }
    }

    /** 一次性恢复全部隐藏歌曲（隐藏页顶部入口） */
    suspend fun clear() {
        context.hiddenSongsDataStore.edit { prefs -> removeAll(prefs) }
    }

    /**
     * 旧版「一个键装全集」→ 分桶（T-MEM-06 的一次性迁移）。
     *
     * 必须**就地搬完再删旧键**：只删不搬会把用户已有的隐藏列表清空。
     * 迁移与调用方的写入在同一次 `edit` 事务里，中途被杀进程也不会留下半截状态。
     */
    private fun migrateLegacy(prefs: MutablePreferences) {
        val legacy = prefs[LEGACY_HIDDEN] ?: return
        prefs.remove(LEGACY_HIDDEN)
        val byBucket = HashMap<Int, MutableSet<String>>()
        for (raw in legacy) {
            val id = raw.toLongOrNull() ?: continue
            byBucket.getOrPut(bucketOf(id)) { HashSet() } += raw
        }
        for ((bucket, values) in byBucket) {
            val key = bucketKey(bucket)
            prefs[key] = (prefs[key] ?: emptySet()) + values
        }
    }

    private fun removeAll(prefs: MutablePreferences) {
        val keys = prefs.asMap().keys.filter { it.name.startsWith(BUCKET_PREFIX) }
        for (key in keys) prefs.remove(key)
        prefs.remove(LEGACY_HIDDEN)
    }

    private fun bucketOf(id: Long): Int = (id / BUCKET_SIZE).toInt()

    private fun bucketKey(bucket: Int) = stringSetPreferencesKey(BUCKET_PREFIX + bucket)

    private companion object {
        const val BUCKET_SIZE = 64L
        /** 与旧的 `hidden_song_ids` 前缀**不能**重叠，否则旧键会被误当成一个桶读进来 */
        const val BUCKET_PREFIX = "hidden_ids_"
        /** 旧版单键全集；命中时只迁移一次，之后不再出现 */
        val LEGACY_HIDDEN = stringSetPreferencesKey("hidden_song_ids")
    }
}
