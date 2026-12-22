package com.xingsen.rainmusic.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 「自定义排序」顺序表的持久化（T-MEM-05）。
 *
 * 为什么不放 DataStore：DataStore 的每次 `edit` 都**整份文件重写**（protobuf 全量序列化 +
 * atomic rename + fsync）。这张表随曲库线性增长（2 万首 ≈ 160 KB 的 long），放在 `settings`
 * 里意味着拨一个开关、改一次主题都要连带重写它，而它自己每次拖拽也要整份重写。
 *
 * 这里按 [CHUNK] 首一块、每块一个独立小文件（`custom_order/<i>.bin`，纯小端 long）：
 * - 拖一次只重写**内容真正变化的那几块**（跨度小就是 1–2 块，约 4 KB），
 *   写盘字节量与曲库规模解耦；
 * - 读是一次顺序读（2 万首 40 块，几百微秒），只在启动时做一次；
 * - 写块用「临时文件 + rename」，单块写失败不会留下半截数据。
 *
 * 顺序就是索引顺序，不需要额外的元数据；块文件缺失只会少读一段（脏数据容忍）。
 */
internal class CustomOrderStore(private val dir: File) {

    constructor(context: Context) : this(File(context.filesDir, DIR_NAME))

    private val mutex = Mutex()

    private val _order = MutableStateFlow<List<Long>>(emptyList())
    val order: StateFlow<List<Long>> = _order.asStateFlow()

    private var loaded = false

    /** 读出整张顺序表；重复调用只读一次盘 */
    suspend fun load() {
        mutex.withLock {
            if (loaded) return
            val stored = withContext(Dispatchers.IO) { readAll() }
            loaded = true
            _order.value = stored
        }
    }

    /** 全量覆盖（幂等）：只重写内容变化的分块 */
    suspend fun save(ids: List<Long>) {
        mutex.withLock {
            withContext(Dispatchers.IO) { writeAll(ids) }
            loaded = true
            _order.value = ids
        }
    }

    /** 恢复默认：清掉全部分块 */
    suspend fun clear() = save(emptyList())

    // ---------- 磁盘 ----------

    private fun readAll(): List<Long> {
        if (!dir.isDirectory) return emptyList()
        val files = chunkFiles()
        if (files.isEmpty()) return emptyList()
        val out = ArrayList<Long>(files.size * CHUNK)
        for (file in files) readChunk(file, out)
        return out
    }

    private fun writeAll(ids: List<Long>) {
        dir.mkdirs()
        val existing = chunkFiles().associateBy { it.name }
        if (ids.isEmpty()) {
            for (file in existing.values) file.delete()
            return
        }
        val previous = _order.value
        val keep = HashSet<String>(ids.size / CHUNK + 1)
        var index = 0
        var offset = 0
        while (offset < ids.size) {
            val end = minOf(offset + CHUNK, ids.size)
            val name = chunkName(index)
            keep += name
            // 内容没变的块直接跳过：拖拽通常只影响相邻的一两块。
            // 比对用的是内存里的旧顺序（不是重新读磁盘），而且先比长度再逐项比 id。
            val unchanged = existing[name] != null && sameRange(previous, ids, offset, end)
            if (!unchanged) writeAtomic(File(dir, name), encode(ids, offset, end))
            offset = end
            index++
        }
        // 曲库变小 / 顺序表变短时，多出来的尾部块必须删掉，否则会被读回来
        for ((name, file) in existing) if (name !in keep) file.delete()
    }

    private fun sameRange(previous: List<Long>, next: List<Long>, from: Int, to: Int): Boolean {
        if (previous.size < to) return false
        for (index in from until to) if (previous[index] != next[index]) return false
        return true
    }

    /** 按文件名里的序号排序，而不是按文件名做字符串比较（否则 10 会排在 2 前面） */
    private fun chunkFiles(): List<File> {
        val files = dir.listFiles { file -> file.isFile && file.name.endsWith(SUFFIX) }
        if (files.isNullOrEmpty()) return emptyList()
        return files.sortedBy { file ->
            file.name.removeSuffix(SUFFIX).toIntOrNull() ?: Int.MAX_VALUE
        }
    }

    private fun readChunk(file: File, into: MutableList<Long>) {
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return
        if (bytes.size < 8) return
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        while (buffer.remaining() >= 8) into += buffer.long
    }

    private fun encode(ids: List<Long>, from: Int, to: Int): ByteArray {
        val buffer = ByteBuffer.allocate((to - from) * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (index in from until to) buffer.putLong(ids[index])
        return buffer.array()
    }

    /** 临时文件 + rename：避免写到一半被杀进程留下半截块 */
    private fun writeAtomic(target: File, bytes: ByteArray) {
        val temp = File(target.parentFile, target.name + TMP_SUFFIX)
        runCatching {
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
        }.onFailure { temp.delete() }
    }

    private fun chunkName(index: Int): String = index.toString() + SUFFIX

    private companion object {
        const val DIR_NAME = "custom_order"
        const val SUFFIX = ".bin"
        const val TMP_SUFFIX = ".tmp"
        /** 每块 512 首 ≈ 4 KB：既让单块写入足够小，也不至于让块数量爆炸 */
        const val CHUNK = 512
    }
}
