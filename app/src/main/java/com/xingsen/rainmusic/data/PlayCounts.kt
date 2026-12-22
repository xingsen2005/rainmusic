package com.xingsen.rainmusic.data

/**
 * 播放次数的纯编解码 / 分桶（T-MEM-06）。
 *
 * 抽成独立对象只为一件事：**迁移的正确性能被测**。旧版本把全表存成一个 CSV 串
 * （`id:count,id:count`），新版本按 [BUCKET_SIZE] 首一桶分开存；升级时用户的历史计数
 * 必须一个不丢、不自增两次。这段逻辑一旦出错就是静默丢数据，而它本身与 DataStore 无关，
 * 没理由把测试卡在 Android 依赖上。
 */
internal object PlayCounts {

    /** 每桶 id 数：一次落盘只重写 1 个桶（最多 [BUCKET_SIZE] 项 / ~1 KB） */
    const val BUCKET_SIZE = 64L

    /** 桶号：连续 id 落在同一桶，于是"同时播过的相邻曲目"往往共桶、一次写完 */
    fun bucketOf(id: Long): Int = (id / BUCKET_SIZE).toInt()

    /** 解码 `id:count,...`；脏项跳过，重复 id 累加，非正计数忽略 */
    fun decode(raw: String?, into: MutableMap<Long, Int> = HashMap()): MutableMap<Long, Int> {
        if (raw.isNullOrBlank()) return into
        for (entry in raw.split(',')) {
            val sep = entry.indexOf(':')
            if (sep <= 0) continue
            val id = entry.substring(0, sep).trim().toLongOrNull() ?: continue
            val count = entry.substring(sep + 1).trim().toIntOrNull() ?: continue
            if (count > 0) into[id] = (into[id] ?: 0) + count
        }
        return into
    }

    /** 编码成 `id:count,...`；键序不稳定没关系，解码是按 id 合并的 */
    fun encode(counts: Map<Long, Int>): String =
        counts.entries.joinToString(",") { "${it.key}:${it.value}" }
}
