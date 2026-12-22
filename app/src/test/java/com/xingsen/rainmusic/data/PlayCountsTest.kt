package com.xingsen.rainmusic.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 播放次数分桶的编解码与迁移口径（T-MEM-06）。
 *
 * 这组测试守的是"静默丢数据"：旧版本用单键 CSV 存全表，新版本按桶分键。
 * 迁移一旦算错（漏并旧值 / 把增量加两遍 / 桶号算错），界面上不会报错，
 * 只会让用户的播放次数凭空消失或翻倍。
 */
class PlayCountsTest {

    @Test
    fun `解码旧版单键 CSV`() {
        val map = PlayCounts.decode("1:12,2:5,300:1")
        assertEquals(mapOf(1L to 12, 2L to 5, 300L to 1), map)
    }

    @Test
    fun `脏项被跳过而不是整串失败`() {
        val map = PlayCounts.decode("1:3,bad,:7,4:,5:-1,6:0,7:2")
        assertEquals(mapOf(1L to 3, 7L to 2), map)
    }

    @Test
    fun `空串与 null 都是空表`() {
        assertEquals(emptyMap<Long, Int>(), PlayCounts.decode(null))
        assertEquals(emptyMap<Long, Int>(), PlayCounts.decode(""))
        assertEquals(emptyMap<Long, Int>(), PlayCounts.decode("  "))
    }

    @Test
    fun `重复 id 累加`() {
        assertEquals(mapOf(1L to 5), PlayCounts.decode("1:2,1:3"))
    }

    @Test
    fun `编解码往返一致`() {
        val map = mapOf(1L to 1, 64L to 9, 128L to 100)
        assertEquals(map, PlayCounts.decode(PlayCounts.encode(map)))
    }

    @Test
    fun `旧值并进已有增量时不会覆盖`() {
        // 升级后第一次 flush：bucket 里可能已经有新增计数，旧 CSV 的旧值必须累加而不是覆盖
        val into = PlayCounts.decode("1:2")
        PlayCounts.decode("1:10,2:4", into)
        assertEquals(mapOf(1L to 12, 2L to 4), into)
    }

    @Test
    fun `桶号按每 64 首连续切分`() {
        assertEquals(0, PlayCounts.bucketOf(0))
        assertEquals(0, PlayCounts.bucketOf(63))
        assertEquals(1, PlayCounts.bucketOf(64))
        assertEquals(1, PlayCounts.bucketOf(127))
        assertEquals(2, PlayCounts.bucketOf(128))
    }

    @Test
    fun `同桶的 64 个 id 落在同一个桶号`() {
        // 桶 0 = id 0..63；id 64 已经属于桶 1
        val ids = (0L..63L)
        assertEquals(1, ids.map { PlayCounts.bucketOf(it) }.distinct().size)
        assertEquals(listOf(0, 1), listOf(PlayCounts.bucketOf(63), PlayCounts.bucketOf(64)))
    }

    @Test
    fun `大 id 不会因整除溢出成负桶号`() {
        // MediaStore id 常见 1e5 量级；桶号必须非负，否则键名里出现减号
        assertEquals(1562, PlayCounts.bucketOf(100_000L))
    }
}
