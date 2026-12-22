package com.xingsen.rainmusic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.playStatsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "play_stats")

/**
 * 播放次数统计。
 *
 * 存储是「分桶的 `id:count` 串」：按 `PlayCounts.bucketOf` 把曲库切成若干桶，
 * 每个桶一个字符串键（[BUCKET_PREFIX] + 桶号），桶内仍是 `id:count,id:count`。
 *
 * 为什么不一个键存全表（旧方案）：旧方案每次落盘都要
 * `decode(整串) → 改一项 → encode(整串)`，写盘字节量 = 曲库规模。
 * 2 万首歌约 250 KB，播一首就重写 250 KB，切歌时有可见写盘延迟（T-MEM-06）。
 * 为什么不「每首歌一个键」：DataStore 的键是 protobuf map，几千个键的
 * key 字符串与 map 开销比数据本身还大，读盘也要遍历全部键。
 * 分桶是两边折中：**一次落盘只重写被碰到的那几个桶**（通常 1 个，
 * 写盘字节量与曲库规模解耦），而键的数量只有曲库/64 个，读路径仍是一次遍历。
 *
 * 计数上限没做裁剪：单桶 64 首约 1KB，远不到需要压缩的规模。
 */
class PlayStatsRepository(private val context: Context) {

    /**
     * 待落盘的增量计数（T-MEM-06）。
     *
     * 内存里只攒增量，200ms 内的多次计数合并成一次 `edit`（见 [scheduleFlush]）；
     * 读路径 [playCounts] 以磁盘为准，界面/排行观感不变。
     */
    private val pending = HashMap<Long, Int>()
    private val pendingLock = Any()
    private var scheduleJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val playCounts: Flow<Map<Long, Int>> = context.playStatsDataStore.data.map { prefs ->
        decodeAll(prefs)
    }

    /** 播放一次；同一首歌在同一次连续播放里只应调用一次（调用方负责去重） */
    suspend fun recordPlay(songId: Long) {
        synchronized(pendingLock) { pending[songId] = (pending[songId] ?: 0) + 1 }
        scheduleFlush()
    }

    /** 攒批落盘：200ms 内的多次计数合并成一次 edit（一次 fsync） */
    private fun scheduleFlush() {
        synchronized(pendingLock) {
            if (scheduleJob?.isActive == true) return
            scheduleJob = scope.launch {
                delay(FLUSH_DEBOUNCE_MS)
                flush()
            }
        }
    }

    suspend fun flush() {
        val delta = synchronized(pendingLock) {
            if (pending.isEmpty()) return
            val copy = HashMap(pending)
            pending.clear()
            copy
        }
        context.playStatsDataStore.edit { prefs -> applyCounts(prefs, delta) }
    }

    suspend fun clear() {
        synchronized(pendingLock) { pending.clear() }
        context.playStatsDataStore.edit { prefs ->
            val keys = prefs.asMap().keys.filter { it.name.startsWith(BUCKET_PREFIX) }
            for (key in keys) prefs.remove(key)
            prefs.remove(LEGACY_COUNTS)
        }
    }

    /**
     * 把一批增量写进对应的桶：**只重写被碰到的桶**。
     *
     * 顺带做旧格式迁移：旧版单键 CSV（[LEGACY_COUNTS]）里的历史计数会并进来，
     * 然后删掉旧键。迁移放在同一次 `edit` 事务里，所以不会出现"旧键删了、新桶没写"的破窗。
     */
    private fun applyCounts(prefs: MutablePreferences, add: Map<Long, Int>) {
        val delta = HashMap<Long, Int>(add.size)
        for ((id, value) in add) delta[id] = (delta[id] ?: 0) + value

        val legacy = prefs[LEGACY_COUNTS]
        if (legacy != null) PlayCounts.decode(legacy, delta)
        if (delta.isEmpty()) {
            if (legacy != null) prefs.remove(LEGACY_COUNTS)
            return
        }

        val byBucket = HashMap<Int, MutableMap<Long, Int>>()
        for ((id, value) in delta) byBucket.getOrPut(PlayCounts.bucketOf(id)) { HashMap() }[id] = value
        for ((bucket, values) in byBucket) {
            val key = bucketKey(bucket)
            val counts = PlayCounts.decode(prefs[key])
            for ((id, value) in values) counts[id] = (counts[id] ?: 0) + value
            prefs[key] = PlayCounts.encode(counts)
        }
        if (legacy != null) prefs.remove(LEGACY_COUNTS)
    }

    private fun decodeAll(prefs: Preferences): Map<Long, Int> {
        val result = HashMap<Long, Int>()
        for ((key, value) in prefs.asMap()) {
            if (!key.name.startsWith(BUCKET_PREFIX)) continue
            PlayCounts.decode(value as? String, result)
        }
        // 迁移尚未发生前（升级后第一次读），旧键仍是数据源之一。旧键名 `play_counts`
        // 与新前缀 `play_counts_` 重叠，所以不能指望"新桶为空"来判断，直接并进来
        PlayCounts.decode(prefs[LEGACY_COUNTS], result)
        return result
    }

    private fun bucketKey(bucket: Int) = stringPreferencesKey(BUCKET_PREFIX + bucket)

    companion object {
        private const val BUCKET_PREFIX = "play_counts_"
        /** 旧版单键全表；只读一次做迁移，之后删除 */
        private val LEGACY_COUNTS = stringPreferencesKey("play_counts")
        /** 攒批窗口：200ms 内的播放计数合并成一次写盘 */
        private const val FLUSH_DEBOUNCE_MS = 200L
    }
}
