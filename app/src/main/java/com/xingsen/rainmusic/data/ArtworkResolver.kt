package com.xingsen.rainmusic.data

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.util.LruCache
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * 专辑封面解析器：系统专辑封面表 → 音频内嵌图 → 放弃（走占位图）。
 *
 * 为什么要两层：`content://media/external/audio/albumart/<albumId>` 依赖 MediaProvider
 * 事先把封面抽出来存成缩略图。两条路径会拿不到：
 * 1. 自定义文件夹（SAF）里的歌没有 MediaStore 记录，albumId 是我们自己合成的，天然无此表项；
 * 2. 部分 ROM / 部分容器（如 FLAC）在媒体扫描时不会抽封面，表项存在性并不由我们控制。
 * 这两种情况下单靠 albumart 就是"所有封面都是占位图"，所以补一层内嵌图兜底：
 * 用 [MediaMetadataRetriever] 从文件里取 `embeddedPicture`，落盘到 `cacheDir/album_art`，
 * 之后按文件命中，第二次启动不再解码。
 *
 * 顺序不能反：albumart 是系统已缩好的小图，一次 open 就够；内嵌图往往几 MB，
 * Flac 还可能是 1000px 以上的 PNG，能省则省。
 */
class ArtworkResolver(context: Context) {

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val cacheDir = File(appContext.cacheDir, "album_art")

    /**
     * 「这张专辑的封面被用户改过」的标记目录。
     *
     * 有了标记就**优先解内嵌图、跳过系统封面表**：MediaProvider 的 albumart 缩略图是按
     * albumId 缓存的，改文件里的内嵌图不会让它失效——实测改完封面后系统表返回的仍是
     * 那张 633×633 的旧人像，而我们写进去的是新的渐变图。只要这个标记在，就说明
     * "系统表不可信，以文件为准"。
     *
     * 标记落盘而不仅存内存：进程重启后内存集合会丢，而系统缩略图不会自己变新。
     */
    private val editedDir = File(appContext.cacheDir, "album_art_edited")

    /**
     * 进程内记忆：key 是 albumId，value 是 Uri 或 [NO_ART]。
     * LruCache 存不了 null，而"确认没有封面"本身是要缓存的结论——否则每次扫描都要
     * 重新 open 一次 albumart 再解一次文件头。
     * 换成 LruCache（原先是无界 HashMap）：专辑多时内存不再随专辑数线性增长。
     */
    private val memory = LruCache<Long, Any>(CACHE_ENTRIES)

    /**
     * 「这张专辑在系统封面表里到底有没有可解码的封面」的落盘索引（F-07a）。
     *
     * 没有它时每次冷启动都要对每张专辑 `openInputStream` + `BitmapFactory` 只读一次尺寸
     * （见 [canRender]），几百张专辑就是几百次 IPC/解码。索引命中后直接跳过探测：
     * `true` 直接用系统 albumart Uri，`false` 直接走内嵌图兜底。
     *
     * 失效时机：
     * - [invalidate]（标签/封面被改写）移除该专辑；
     * - MediaLibraryWatcher 触发重扫时调用 [invalidateIndex] 全清（媒体库变了，结论可能过期）。
     */
    private val indexFile = File(appContext.cacheDir, "album_art_index")
    private val systemArtIndex = ConcurrentHashMap<Long, Boolean>()
    private var indexLoaded = false

    /**
     * 为每张专辑解析一个可用封面 Uri。
     *
     * 同一张专辑只取一首样本曲（封面是专辑级属性，逐首解等于重复劳动）；
     * 解不出来的专辑返回 null，由调用方落到对应占位图。
     *
     * ## 为什么最后统一裁剪、并且要加锁
     *
     * 以前每次写好一张内嵌图就立即按 mtime 淘汰最旧的文件：一次解析里靠前的专辑刚把
     * 缓存文件 Uri 记进结果，后面某张专辑写盘时就可能把这个文件删掉，结果里留下一条
     * **指向已删除文件的 Uri** —— 界面拿到它解码失败，封面就变占位图/空白（而且
     * `memory` 里还缓存着这条死 Uri，本进程内再解析也不会恢复）。
     * 现在：解析全程保护本次用到的文件，最后统一裁剪；若裁剪后仍超上限，就把被淘汰的
     * 专辑从结果与内存结论里一并摘掉（界面退回系统 albumart / 占位图，绝不交出死 Uri）。
     *
     * 加 [resolveMutex] 是因为刷新封面时旧任务被 `coverJob.cancel()` 取消后并不会立即停下
     * （循环里全是阻塞 IO，没有挂起点）：旧任务与新任务可能同时写同一张图的 `.tmp`、
     * 互相删对方的文件。现在循环里检查取消，且两个解析不会并发执行。
     */
    suspend fun resolveAll(
        songs: List<Song>,
        onProgress: ((Map<Long, Uri?>) -> Unit)? = null
    ): Map<Long, Uri?> = resolveMutex.withLock {
        withContext(Dispatchers.IO) {
            ensureIndexLoaded()
            val sample = LinkedHashMap<Long, Song>()
            for (song in songs) {
                if (!sample.containsKey(song.albumId)) sample[song.albumId] = song
            }

            val result = LinkedHashMap<Long, Uri?>(sample.size)
            val keepFiles = HashSet<File>()
            val pending = LinkedHashMap<Long, Uri?>()
            for ((albumId, song) in sample) {
                // 被取消就尽快退出：别让上一轮解析继续在后台写盘/裁剪，和本轮打架
                coroutineContext.ensureActive()
                val uri = resolveOne(albumId, song.uri)
                result[albumId] = uri
                if (onProgress != null) {
                    pending[albumId] = uri
                    // 每 16 张发布一批：冷启动时封面能早一点出现，而不是等全部专辑解析完
                    if (pending.size >= BATCH_SIZE) {
                        onProgress(pending.toMap())
                        pending.clear()
                    }
                }
                if (uri != null && uri.scheme == "file") {
                    uri.path?.let { File(it) }?.takeIf { it.exists() }?.let { keepFiles.add(it) }
                }
            }
            trimCache(keep = keepFiles, result = result)
            writeIndex()
            if (pending.isNotEmpty()) onProgress?.invoke(pending.toMap())
            result
        }
    }

    /** 读取某张专辑已解析好的封面（供进程内多个扫描实例共享内存结论） */
    fun peek(albumId: Long): Uri? = memory.get(albumId)?.let { if (it === NO_ART) null else it as Uri }

    /** 其余实例是否已确认该专辑"有/无"封面（区分"没有"与"没算过"） */
    fun isKnown(albumId: Long): Boolean = memory.get(albumId) != null

    /** 序列化「解析 + 裁剪」：刷新封面时旧任务被取消后可能还没停，不能两轮同时写缓存目录 */
    private val resolveMutex = Mutex()

    private fun resolveOne(albumId: Long, songUri: Uri): Uri? {
        memory.get(albumId)?.let { cached ->
            if (cached === NO_ART) return null
            val uri = cached as Uri
            // 内存结论也要校验：落盘文件可能已被容量回收删掉（或被清缓存），
            // 不校验就会把一条死 Uri 永久交出去
            if (isUsable(uri)) return uri
            memory.remove(albumId)
        }

        val preferEmbedded = editedMarker(albumId).exists()
        val resolved = if (preferEmbedded) {
            fromEmbeddedPicture(albumId, songUri) ?: fromSystemTable(albumId)
        } else {
            fromSystemTable(albumId) ?: fromEmbeddedPicture(albumId, songUri)
        }
        memory.put(albumId, resolved ?: NO_ART)
        if (resolved == null) Log.d(TAG, "no artwork for album=$albumId")
        return resolved
    }

    /** 本地缓存文件的 Uri 是否还指向一个非空文件；content:// 不做检查（交给 Coil 兜底） */
    private fun isUsable(uri: Uri): Boolean {
        if (uri.scheme != "file") return true
        val path = uri.path ?: return false
        val file = File(path)
        return file.isFile && file.length() > 0L
    }

    /** 系统专辑封面表；合成 ID 不必查（一定不存在），省一次异常 */
    private fun fromSystemTable(albumId: Long): Uri? {
        if (SyntheticId.isSynthetic(albumId)) {
            systemArtIndex[albumId] = false
            return null
        }
        when (systemArtIndex[albumId]) {
            // 已确证有图：直接用，跳过 canRender 的 open + 解尺寸
            true -> return systemArtUri(albumId)
            // 已确证没有：不必再探，直接交给内嵌图兜底
            false -> return null
            null -> Unit
        }
        val uri = systemArtUri(albumId)
        val renderable = canRender(uri)
        systemArtIndex[albumId] = renderable
        return if (renderable) uri else null
    }

    private fun systemArtUri(albumId: Long): Uri =
        Uri.withAppendedPath(ALBUM_ART_URI, albumId.toString())

    /**
     * 探测这张封面能不能真的解码出像素（只读图片头，不分配位图）。
     *
     * 只判断"能不能 open"不够：缺封面时有的 provider 会给出长度未知的空流，
     * 交给 Coil 还是解码失败、还是占位图——那这层兜底就白写了。
     * 用 `inJustDecodeBounds` 读一次尺寸，能拿到宽高才算数。
     */
    private fun canRender(uri: Uri): Boolean = try {
        resolver.openInputStream(uri)?.use { input ->
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(input, null, options)
            options.outWidth > 0 && options.outHeight > 0
        } ?: false
    } catch (e: Exception) {
        false
    }

    /**
     * 内嵌图兜底：解一次、**降采样后**落盘、之后直接命中文件。
     *
     * 以前把 `embeddedPicture` 原样 `writeBytes`：FLAC 内嵌图常见 1–5 MB、可能是 1000px+
     * 的 PNG，几百张专辑就是几十上百 MB 的 `cacheDir/album_art`（实机用户数据 103 MB 的主因）。
     * 现在：
     *  1. 用 `inSampleSize` 以 2 的幂跳到不超过 2×[MAX_EDGE] 的位图（避免把原图整张解到内存再缩）；
     *  2. 精确缩到最长边 ≤ [MAX_EDGE]（对齐 MetadataEditor.MAX_COVER_EDGE=1080；播放页封面
     *     在 1080p 机型上最大约 936px，列表 48dp 更小 → 观感无差）；
     *  3. 编码成 JPEG q=92（不透明）/ PNG（有透明通道时，避免黑底）落盘。
     *  4. 顺手做一次缓存目录容量回收（[MAX_CACHE_BYTES]），按 mtime 淘汰最旧的。
     * 若解码失败（罕见损坏图）退回流式解码/原图写入，保持"有图可用"。
     */
    private fun fromEmbeddedPicture(albumId: Long, songUri: Uri): Uri? {
        val file = cacheFile(albumId)
        if (file.exists() && file.length() > 0L) return versionedUri(file)

        val bytes = extractEmbeddedPicture(songUri) ?: return null
        return runCatching {
            cacheDir.mkdirs()
            val downsized = downsampleToFile(bytes, file)
            if (!downsized) file.writeBytes(bytes)
            // 容量裁剪统一放到 resolveAll 结束时做（见 resolveAll 的说明）：
            // 这里当场裁会删掉本轮前几张专辑刚解析好的文件，让发布出去的 Uri 变死链
            if (file.length() > 0L) versionedUri(file) else null
        }.getOrElse {
            runCatching { file.delete() }
            Log.w(TAG, "write artwork failed for album=$albumId", it)
            null
        }
    }

    /**
     * 把内嵌图字节降采样写进 [out]；成功返回 true。
     * 用 `inSampleSize` 两段式解码：先只读边界 → 选 2 的幂采样率把 ~2×MAX_EDGE 的位图解出来
     * → 再精确缩到 MAX_EDGE 以内 → 压成 JPEG/PNG。峰值内存 ≈ 采样后的位图，而非原图大小。
     */
    private fun downsampleToFile(bytes: ByteArray, out: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return false

        var sample = 1
        while (maxOf(srcW / (sample * 2), srcH / (sample * 2)) >= MAX_EDGE) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false
        val targetW = decoded.width
        val targetH = decoded.height
        val maxEdge = maxOf(targetW, targetH)
        val output: android.graphics.Bitmap = if (maxEdge > MAX_EDGE) {
            val scale = MAX_EDGE.toFloat() / maxEdge
            val w = (targetW * scale).toInt().coerceAtLeast(1)
            val h = (targetH * scale).toInt().coerceAtLeast(1)
            android.graphics.Bitmap.createScaledBitmap(decoded, w, h, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        // 唯一临时文件名：刷新封面时新旧两轮解析（或多实例）不该抢同一个 .tmp
        val tmp = File(out.parentFile, "${out.name}.${System.nanoTime()}.tmp")
        return runCatching {
            tmp.outputStream().use { stream ->
                // 有透明通道且源是 PNG 样式的图保持 PNG（JPEG 会把透明压成黑底）
                val hasAlpha = output.hasAlpha() && bounds.outMimeType?.contains("png", ignoreCase = true) == true
                val format = if (hasAlpha) android.graphics.Bitmap.CompressFormat.PNG
                else android.graphics.Bitmap.CompressFormat.JPEG
                val quality = if (hasAlpha) 100 else 92
                output.compress(format, quality, stream)
            }
            output.recycle()
            if (tmp.length() > 0L && tmp.renameTo(out)) {
                true
            } else {
                tmp.delete()
                false
            }
        }.getOrElse { e ->
            runCatching { output.recycle() }
            runCatching { tmp.delete() }
            Log.w(TAG, "downsample artwork failed", e)
            false
        }
    }

    /**
     * 缓存目录容量上限回收：按 mtime 淘汰最旧的文件直到总量 ≤ [MAX_CACHE_BYTES]。
     * 只动本类管理的内嵌图缓存（album_art），不碰其它目录。
     *
     * 分两步：
     * 1. 先淘汰本轮 [keep] 之外的文件（已不在曲库里的专辑、残留的 .tmp）；
     * 2. 若仍超上限，才从 [keep] 里按最旧的删，并把对应专辑从 [result] 与 `memory`
     *    里摘掉 —— 保证调用方拿到的结果里没有任何一条指向被删文件的 Uri。
     *    如果只删文件不改结果，界面就会拿到死链、封面显示空白。
     */
    private fun trimCache(keep: Set<File>, result: LinkedHashMap<Long, Uri?>) {
        val files = cacheDir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_CACHE_BYTES) return
        val oldestFirst = files.sortedBy { it.lastModified() }

        for (f in oldestFirst) {
            if (total <= MAX_CACHE_BYTES) break
            if (f in keep) continue
            val len = f.length()
            if (f.delete()) total -= len
        }
        if (total <= MAX_CACHE_BYTES) return

        for (f in oldestFirst) {
            if (total <= MAX_CACHE_BYTES) break
            if (f !in keep) continue
            val len = f.length()
            if (f.delete()) {
                total -= len
                val albumId = albumIdOf(f) ?: continue
                result.remove(albumId)
                memory.remove(albumId)
            }
        }
    }

    /** 从缓存文件名反查 albumId（`a<id>` / `s<id>`，见 [cacheFile]） */
    private fun albumIdOf(file: File): Long? {
        val name = file.name
        if (name.length < 2) return null
        val prefix = name[0]
        if (prefix != 'a' && prefix != 's') return null
        return name.substring(1).toLongOrNull()
    }

    private fun extractEmbeddedPicture(songUri: Uri): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, songUri)
            retriever.embeddedPicture
        } catch (e: Exception) {
            // 单个文件读不出封面是常态（无标签、损坏、容器不支持），不打扰用户
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** 合成 ID 加前缀，避免与真实 albumId 撞文件名 */
    private fun cacheFile(albumId: Long): File =
        File(cacheDir, if (SyntheticId.isSynthetic(albumId)) "s$albumId" else "a$albumId")

    /**
     * 标签被改写后让这张专辑的封面重新解析：清掉内存结论 + 删掉落盘的内嵌图。
     *
     * 少了这一步，"换了封面但列表还是老图"会一直留着——两层缓存都是按 albumId 命中的，
     * 换封面并不改变 albumId，所以任何一层不清就等于白改。
     */
    @Synchronized
    fun invalidate(albumId: Long) {
        memory.remove(albumId)
        cacheFile(albumId).delete()
        // 索引里的"系统表有无封面"同样要作废：换封面后结论可能已经变了
        ensureIndexLoaded()
        systemArtIndex.remove(albumId)
        writeIndex()
        runCatching {
            editedDir.mkdirs()
            editedMarker(albumId).createNewFile()
        }
    }

    /** 媒体库整体变化（新增/删除/改标签）后调用：下次解析全部重新探测系统封面表 */
    @Synchronized
    fun invalidateIndex() {
        systemArtIndex.clear()
        indexLoaded = true
        runCatching { indexFile.delete() }
    }

    @Synchronized
    private fun ensureIndexLoaded() {
        if (indexLoaded) return
        indexLoaded = true
        runCatching {
            if (!indexFile.isFile) return@runCatching
            indexFile.forEachLine { line ->
                val sep = line.indexOf(' ')
                if (sep <= 0) return@forEachLine
                val id = line.substring(0, sep).toLongOrNull() ?: return@forEachLine
                val hasArt = line.substring(sep + 1).trim() == "1"
                systemArtIndex[id] = hasArt
            }
        }
    }

    /**
     * 写回索引。用临时文件 + rename，避免进程被杀时留下半行 JSON/文本。
     * 只有几 KB，一次全量写比增量维护更不容易和并发解析打架。
     */
    @Synchronized
    private fun writeIndex() {
        runCatching {
            indexFile.parentFile?.mkdirs()
            val tmp = File(indexFile.parentFile, "${indexFile.name}.${System.nanoTime()}.tmp")
            val text = buildString(systemArtIndex.size * 8) {
                for ((id, hasArt) in systemArtIndex) {
                    append(id).append(' ').append(if (hasArt) '1' else '0').append('\n')
                }
            }
            tmp.writeText(text)
            if (!tmp.renameTo(indexFile)) {
                indexFile.delete()
                if (!tmp.renameTo(indexFile)) tmp.delete()
            }
        }.onFailure { Log.w(TAG, "write artwork index failed", it) }
    }

    /**
     * 缓存文件的 Uri 末尾挂一个 mtime 版本参数。
     *
     * 只换内容不换 Uri，Coil 的磁盘缓存会原样把旧图吐回来（同一个 `file://` 路径）。
     * 挂参数后 key 变了、文件读取仍按 path 走，等于只换缓存键不换语义。
     */
    private fun versionedUri(file: File): Uri =
        Uri.fromFile(file).buildUpon()
            .appendQueryParameter("v", file.lastModified().toString())
            .build()

    private fun editedMarker(albumId: Long): File =
        File(editedDir, if (SyntheticId.isSynthetic(albumId)) "s$albumId" else "a$albumId")

    private companion object {
        val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
        const val TAG = "RainArtwork"

        /** null 的替身：HashMap 允许 null 值，但这里要区分"没算过"与"算过没有" */
        val NO_ART = Any()

        /** 内存 LRU 条目上限：Uri 很小，足够覆盖多轮扫描的专辑数 */
        const val CACHE_ENTRIES = 512

        /** 最长边上限：与 MetadataEditor.MAX_COVER_EDGE 同一约定（1080px 覆盖播放页 936px） */
        const val MAX_EDGE = 1080

        /** `cacheDir/album_art` 总容量上限（超出按 mtime 淘汰最旧的） */
        const val MAX_CACHE_BYTES = 32L * 1024 * 1024

        /** 封面分批发布的批大小：16 张一次，冷启动时封面更早出现 */
        const val BATCH_SIZE = 16
    }
}
