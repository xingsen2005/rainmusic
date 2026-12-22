package com.xingsen.rainmusic.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** 歌词加载结果。只有这三个状态，UI 不需要再猜"空"到底是什么意思。 */
sealed interface LyricsLoadState {
    data object Loading : LyricsLoadState
    data class Ready(val lyrics: SyncedLyrics) : LyricsLoadState
    data class Failed(val reason: LyricsFailure) : LyricsLoadState
}

/** 失败原因。用于文案与是否值得重试，不把异常对象漏到 UI 层。 */
enum class LyricsFailure {
    /** 没有歌曲（空队列） */
    NoSong,

    /** 来源里没有找到歌词文本 */
    NoSource,

    /** 有文本但不是可识别的歌词格式 */
    Malformed,

    /** 读盘/SAF/媒体库查询出错，重试有意义 */
    ReadError
}

/**
 * 歌词仓库：只读本地来源，无网络。
 *
 * 职责边界：
 * - 本类只负责**找到原文并解码**，不自己解析歌词格式；
 * - 格式识别与建模交给 [LyricsParser]（`lyrics-core` 的 `AutoParser`）；
 * - 渲染层拿到的只有一份 [SyncedLyrics]，不存在"库版 / 降级版"两套数据。
 *
 * 取词顺序（第一个拿到可用原文的来源胜出）：
 * 1. 用户显式选定的歌词文件（SAF Uri）；
 * 2. 音频内嵌的 ID3 USLT；
 * 3. 同目录同名 `.lrc`（需要「访问所有文件」，或歌曲本身来自一棵已授权的 SAF 树）。
 *
 * 每个来源独立 `runCatching`：一个来源坏了就试下一个，绝不让一次权限异常把整条链打断。
 * 「访问所有文件」只挡住第 3 条——内嵌歌词和 SAF 选中的文件本来就是可读的，
 * 旧实现在入口处一刀切返回空，导致"给了歌词的歌在没权限时也不显示"。
 */
class LyricsRepository(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    suspend fun load(song: Song?, externalLyricsUri: Uri? = null): LyricsLoadState =
        withContext(Dispatchers.IO) {
            if (song == null) return@withContext LyricsLoadState.Failed(LyricsFailure.NoSong)

            val raw = externalLyricsUri?.let(::readUri)
                ?: readEmbeddedUslt(song.uri)
                ?: readSiblingLrc(song)

            if (raw == null) return@withContext LyricsLoadState.Failed(LyricsFailure.NoSource)
            val lyrics = LyricsParser.parse(raw)
                ?: return@withContext LyricsLoadState.Failed(LyricsFailure.Malformed)
            return@withContext LyricsLoadState.Ready(lyrics)
        }

    /** SAF 选定歌词文件后调用，尽量把读取权限持久化下来 */
    fun persistSafPermission(uri: Uri) {
        runCatching {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    // ---------- 原文读取 ----------

    /** 读一个 Uri 指向的文本文件；编码交给 [LyricsText] */
    private fun readUri(uri: Uri): String? = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            val bytes = input.readLimited(MAX_LRC_BYTES)
            LyricsText.decode(bytes).takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    /** 同目录同名 `.lrc`：先普通文件（全盘访问），再歌曲自带的 SAF 树 */
    private fun readSiblingLrc(song: Song): String? {
        if (ExtraPermissions.hasAllFilesAccess()) {
            mediaPathOf(song)?.let { path ->
                val audio = if (File(path).isAbsolute) {
                    File(path)
                } else {
                    File(Environment.getExternalStorageDirectory(), path)
                }
                val lrc = audio.parentFile?.resolve("${audio.nameWithoutExtension}.lrc")
                if (lrc?.isFile == true) {
                    runCatching {
                        lrc.inputStream().use { input ->
                            LyricsText.decode(input.readLimited(MAX_LRC_BYTES)).takeIf { it.isNotBlank() }
                        }
                    }.getOrNull()?.let { return it }
                }
            }
        }
        return readFromSongTree(song)
    }

    /** 歌曲就在 SAF 树里：换扩展名得到同一棵树下的兄弟 `.lrc` */
    private fun readFromSongTree(song: Song): String? {
        if (!song.uri.toString().contains("/tree/")) return null
        val docId = runCatching { DocumentsContract.getDocumentId(song.uri) }.getOrNull() ?: return null
        val lrcId = docId.substringBeforeLast('.', docId)
        if (lrcId == docId) return null
        val uri = runCatching { DocumentsContract.buildDocumentUriUsingTree(song.uri, "$lrcId.lrc") }
            .getOrNull() ?: return null
        return readUri(uri)
    }

    /**
     * 媒体库里这首歌的相对路径 /DATA：
     * Q 以下给绝对路径，Q 以上给 `RELATIVE_PATH + DISPLAY_NAME`。
     * 任何异常都当"没找到"——调用方还有 SAF 树那条路。
     */
    private fun mediaPathOf(song: Song): String? = runCatching {
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.buildUpon()
            .appendPath(song.id.toString())
            .build()
        val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.DISPLAY_NAME)
        } else {
            arrayOf(MediaStore.Audio.Media.DATA)
        }
        resolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val dir = cursor.getString(0).orEmpty().trimEnd('/')
                val name = cursor.getString(1).orEmpty()
                if (name.isBlank()) null else if (dir.isBlank()) name else "$dir/$name"
            } else {
                cursor.getString(0)
            }
        }
    }.getOrNull()

    // ---------- 内嵌 USLT ----------

    /**
     * 只读标签头声明的那一段：一首 30MB 的 FLAC 不该为了确认"没有 USLT"而整首读进内存。
     * 非 ID3 文件（FLAC/OGG/MP4）前几个字节不是 "ID3"，立刻放弃。
     */
    private fun readEmbeddedUslt(audioUri: Uri): String? = runCatching {
        resolver.openInputStream(audioUri)?.use { input ->
            val header = ByteArray(ID3_HEADER_SIZE)
            if (input.readFully(header) < ID3_HEADER_SIZE) return@use null
            if (!header.isId3Header()) return@use null

            val tagSize = header.synchsafe(ID3_SIZE_OFFSET)
            if (tagSize <= 0 || tagSize > MAX_ID3_BYTES) return@use null

            val tag = ByteArray(ID3_HEADER_SIZE + tagSize)
            header.copyInto(tag)
            if (input.readFully(tag, ID3_HEADER_SIZE, tagSize) < tagSize) return@use null
            parseId3Uslt(tag)?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    /**
     * ID3v2.2/2.3/2.4 的 USLT：encoding(1) + language(3) + description(终止符) + lyrics。
     * 只取第一个 USLT 帧。v2.2 帧 ID 三字节（ULT）、帧长三字节；v2.3/2.4 四字节。
     */
    private fun parseId3Uslt(tag: ByteArray): String? {
        if (!tag.isId3Header()) return null
        val version = tag[3].toInt() and 0xFF
        if (version == 0xFF) return null

        val frameHeaderSize = if (version == 2) 6 else 10
        val frameIdSize = if (version == 2) 3 else 4
        val targetId = if (version == 2) "ULT" else "USLT"
        val tagEnd = (ID3_HEADER_SIZE + tag.synchsafe(ID3_SIZE_OFFSET)).coerceAtMost(tag.size)

        var pos = ID3_HEADER_SIZE
        while (pos + frameHeaderSize <= tagEnd) {
            val id = String(tag, pos, frameIdSize, Charsets.ISO_8859_1)
            val frameSize = if (version == 2) {
                ((tag[pos + 3].toInt() and 0xFF) shl 16) or
                    ((tag[pos + 4].toInt() and 0xFF) shl 8) or
                    (tag[pos + 5].toInt() and 0xFF)
            } else {
                tag.synchsafe(pos + 4)
            }
            if (frameSize <= 0 || id[0] == '\u0000') break

            val dataStart = pos + frameHeaderSize
            val dataEnd = (dataStart + frameSize).coerceAtMost(tagEnd)
            if (id == targetId && dataStart < dataEnd) {
                return decodeUsltText(tag, dataStart, dataEnd)
            }
            pos = dataEnd
        }
        return null
    }

    private fun decodeUsltText(tag: ByteArray, from: Int, end: Int): String? {
        val encoding = tag[from].toInt() and 0xFF
        val charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1, 2 -> StandardUtf16Le
            3 -> Charsets.UTF_8
            else -> Charsets.UTF_8
        }
        val terminatorSize = if (encoding == 1 || encoding == 2) 2 else 1
        var textStart = from + 4 // encoding(1) + language(3)
        while (textStart + terminatorSize <= end) {
            if ((0 until terminatorSize).all { tag[textStart + it] == 0.toByte() }) {
                return String(tag, textStart + terminatorSize, end - textStart - terminatorSize, charset)
            }
            textStart++
        }
        return null
    }

    private fun ByteArray.isId3Header(): Boolean =
        size >= ID3_HEADER_SIZE &&
            this[0] == 'I'.code.toByte() &&
            this[1] == 'D'.code.toByte() &&
            this[2] == '3'.code.toByte()

    /** ID3 的 synchsafe 整数：每字节只用低 7 位 */
    private fun ByteArray.synchsafe(offset: Int): Int {
        var value = 0
        for (i in 0 until 4) {
            if (offset + i >= size) return 0
            value = (value shl 7) or (this[offset + i].toInt() and 0x7F)
        }
        return value
    }

    private companion object {
        const val ID3_HEADER_SIZE = 10
        const val ID3_SIZE_OFFSET = 6
        const val MAX_ID3_BYTES = 12 * 1024 * 1024
        const val MAX_LRC_BYTES = 2 * 1024 * 1024
        val StandardUtf16Le = Charsets.UTF_16LE
    }
}

/** 尽可能读满 [limit] 字节；读不够返回已读部分，不抛异常 */
private fun InputStream.readLimited(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    var total = 0
    while (total < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - total))
        if (count < 0) break
        out.write(buffer, 0, count)
        total += count
    }
    return out.toByteArray()
}

/** 按绝对 offset 读满 [length]；返回实际读到的字节数 */
private fun InputStream.readFully(target: ByteArray, offset: Int, length: Int): Int {
    var done = 0
    while (done < length) {
        val count = read(target, offset + done, length - done)
        if (count < 0) break
        done += count
    }
    return done
}

private fun InputStream.readFully(target: ByteArray): Int = readFully(target, 0, target.size)
