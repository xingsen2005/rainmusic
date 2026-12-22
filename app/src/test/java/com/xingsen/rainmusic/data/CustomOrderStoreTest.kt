package com.xingsen.rainmusic.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * `custom_order` 分块存储（T-MEM-05）的行为测试。
 *
 * 关键不变量：
 * - 存进去什么、读回来就是什么（顺序是数据本身，不能被分块打乱）；
 * - 变短时尾部块必须删掉，否则会被读回来（用户删掉一部分歌之后顺序"复活"）；
 * - 块号排序按数值（`10` 不能排在 `2` 前面）；
 * - 内容没变的块不重写（这是"写盘量与曲库规模解耦"的根据）。
 */
class CustomOrderStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = CustomOrderStore(File(tmp.root, "custom_order"))

    @Test
    fun `空存储读出空表`() = runBlocking {
        assertEquals(emptyList<Long>(), store().apply { load() }.order.value)
    }

    @Test
    fun `写入后重新打开能原序读回`() = runBlocking {
        val ids = (1L..1500L).map { it * 7 }
        store().save(ids)
        val reopened = store().apply { load() }
        assertEquals(ids, reopened.order.value)
    }

    @Test
    fun `变短时尾部块被删除`() = runBlocking {
        store().save((1L..1500L).toList())
        store().save((1L..10L).toList())
        assertEquals((1L..10L).toList(), store().apply { load() }.order.value)
    }

    @Test
    fun `清空后不留块文件`() = runBlocking {
        val dir = File(tmp.root, "custom_order")
        CustomOrderStore(dir).save((1L..300L).toList())
        assertTrue(dir.listFiles()!!.isNotEmpty())
        CustomOrderStore(dir).clear()
        assertFalse(dir.listFiles()!!.any { it.name.endsWith(".bin") })
    }

    @Test
    fun `块文件按数值排序而不是字符串排序`() = runBlocking {
        val dir = File(tmp.root, "custom_order")
        // 512 首/块 → 12 块，块名 0..11；字符串排序会把 10 排到 2 前面
        CustomOrderStore(dir).save((1L..6000L).toList())
        val names = dir.listFiles()!!.map { it.name }.sorted()
        assertTrue(names.contains("11.bin"))
        assertEquals((1L..6000L).toList(), CustomOrderStore(dir).apply { load() }.order.value)
    }

    @Test
    fun `内容未变的块不会被重写`() = runBlocking {
        val dir = File(tmp.root, "custom_order")
        val ids = (1L..2000L).toList()
        // 必须用同一个实例：跨进程/跨实例比对"旧内容"要么重新读一遍盘，
        // 要么就得接受首次 save 全量重写（进程内只发生一次，不值得为它加读盘）
        val store = CustomOrderStore(dir)
        store.save(ids)
        val untouched = File(dir, "0.bin")
        val before = untouched.lastModified()
        val firstBytes = untouched.readBytes()
        // 只改最后一块（第 3 块起）：第 0 块应原封不动
        Thread.sleep(1100)
        store.save(ids.dropLast(1) + 999_999L)
        assertEquals(before, untouched.lastModified())
        assertTrue(firstBytes.contentEquals(untouched.readBytes()))
    }

    @Test
    fun `块文件是小端 long 连续排列`() = runBlocking {
        val dir = File(tmp.root, "custom_order")
        CustomOrderStore(dir).save(listOf(0x0102030405060708L, 2L))
        val buffer = ByteBuffer.wrap(File(dir, "0.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x0102030405060708L, buffer.long)
        assertEquals(2L, buffer.long)
        assertEquals(16, File(dir, "0.bin").length().toInt())
    }

    @Test
    fun `半截块文件不会让读取崩掉`() = runBlocking {
        val dir = File(tmp.root, "custom_order")
        dir.mkdirs()
        // 8 字节头 + 3 字节尾巴：只能读出一个 long
        File(dir, "0.bin").writeBytes(
            ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(42L).put(byteArrayOf(1, 2, 3)).array()
        )
        assertEquals(listOf(42L), CustomOrderStore(dir).apply { load() }.order.value)
    }
}
