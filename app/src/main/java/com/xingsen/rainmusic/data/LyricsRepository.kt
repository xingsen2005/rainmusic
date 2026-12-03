package com.xingsen.rainmusic.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

/** 一行歌词：timeMs 为 0 表示歌曲元信息行 */
data class LyricLine(val timeMs: Long, val text: String)

/** 歌词仓库：仅本地来源，无网络请求（用户确认） */
class LyricsRepository(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    /**
     * 读取歌词：
     * 1) 用户通过 SAF 选定的 Uri（API ≥33 自动读 .lrc 的替代方案）优先；
     * 2) 音频内嵌 ID3v2 USLT；
     * 3) API ≤32 同目录同名 .lrc 文件。
     *
     * 解析失败或无歌词时返回空列表，上层显示"暂无本地歌词"。
     */
    suspend fun load(song: Song, externalLyricsUri: Uri? = null): List<LyricLine> =
        withContext(Dispatchers.IO) {
            externalLyricsUri?.let { readLrc(it) }?.takeIf { it.isNotEmpty() }?.let { return@withContext it }

            readEmbeddedUslt(song.uri)?.takeIf { it.isNotEmpty() }?.let { return@withContext it }

            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                readSiblingLrc(song)?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
            }

            emptyList()
        }

    /** SAF 选定歌词 Uri 后调用，持久化访问权限（T04 UI 调用） */
    fun persistSafPermission(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // 某些选择器不授予持久化权限，本次会话内仍可读
        }
    }

    private fun readEmbeddedUslt(audioUri: Uri): List<LyricLine>? {
        return try {
            resolver.openInputStream(audioUri)?.use { input ->
                val bytes = input.readBytes()
                parseId3v2Uslt(bytes)?.let { parseLrc(it) }
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 解析 ID3v2.3/2.4 的 USLT（Unsynchronised Lyrics/Text Transcription）帧。
     * 只取第一个 USLT 帧的文本内容；编码 0=ISO-8859-1, 1=UTF-16, 2=UTF-16BE, 3=UTF-8。
     */
    private fun parseId3v2Uslt(bytes: ByteArray): String? {
        if (bytes.size < 10) return null
        if (bytes[0] != 'I'.code.toByte() || bytes[1] != 'D'.code.toByte() || bytes[2] != '3'.code.toByte()) return null

        val major = bytes[3].toInt() and 0xFF
        if (major == 0xFF) return null

        // synchsafe integer: 7 bit per byte
        fun synchsafe(b: ByteArray, offset: Int): Int {
            var result = 0
            for (i in 0 until 4) result = (result shl 7) or (b[offset + i].toInt() and 0x7F)
            return result
        }

        val tagSize = synchsafe(bytes, 6)
        var pos = 10
        val end = (10 + tagSize).coerceAtMost(bytes.size)
        val headerSize = if (major == 2) 6 else 10

        while (pos + headerSize <= end) {
            val id = String(bytes, pos, 3, Charsets.ISO_8859_1)
            if (id == "USLT") {
                val frameSize = if (major == 2) {
                    ((bytes[pos + 3].toInt() and 0xFF) shl 16) or
                        ((bytes[pos + 4].toInt() and 0xFF) shl 8) or
                        (bytes[pos + 5].toInt() and 0xFF)
                } else {
                    synchsafe(bytes, pos + 4)
                }
                val dataStart = pos + headerSize
                val dataEnd = (dataStart + frameSize).coerceAtMost(end)
                if (dataStart >= dataEnd) return null

                val encoding = bytes[dataStart].toInt() and 0xFF
                // USLT 结构：encoding(1) + language(3) + description(terminator) + lyrics
                var textStart = dataStart + 4
                val charset = when (encoding) {
                    0 -> Charsets.ISO_8859_1
                    1, 2 -> Charsets.UTF_16LE
                    3 -> Charsets.UTF_8
                    else -> Charsets.UTF_8
                }
                val terminator = if (encoding == 1 || encoding == 2) 2 else 1
                while (textStart + terminator <= dataEnd) {
                    if ((0 until terminator).all { bytes[textStart + it] == 0.toByte() }) {
                        textStart += terminator
                        break
                    }
                    textStart++
                }
                if (textStart >= dataEnd) return null
                return String(bytes, textStart, dataEnd - textStart, charset)
            }
            if (id[0] == '\u0000') break // padding
            val frameSize = if (major == 2) {
                ((bytes[pos + 3].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 4].toInt() and 0xFF) shl 8) or
                    (bytes[pos + 5].toInt() and 0xFF)
            } else {
                synchsafe(bytes, pos + 4)
            }
            if (frameSize <= 0) break
            pos += headerSize + frameSize
        }
        return null
    }

    private fun readSiblingLrc(song: Song): List<LyricLine>? {
        return try {
            val cursor = resolver.query(
                Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.id.toString()),
                arrayOf(MediaStore.Audio.Media.DATA),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(MediaStore.Audio.Media.DATA)
                    if (idx >= 0) c.getString(idx) else null
                } else null
            }
            val path = cursor ?: return null
            val lrcFile = java.io.File(path.substringBeforeLast('.') + ".lrc")
            if (!lrcFile.exists()) return null
            parseLrc(lrcFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    private fun readLrc(uri: Uri): List<LyricLine>? {
        return try {
            resolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                    parseLrc(lines.joinToString("\n"))
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /** LRC 解析：[mm:ss.xx]或[mm:ss:xx] 多时间戳 + 文本，按时间升序 */
    fun parseLrc(raw: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        val timeTag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]")

        for (line in raw.lineSequence()) {
            val matches = timeTag.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.substring(matches.last().range.endInclusive + 1).trim()
            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: continue
                val sec = match.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = match.groupValues[3]
                val frac = when {
                    fracRaw.isEmpty() -> 0L
                    fracRaw.length == 1 -> fracRaw.toLong() * 100
                    fracRaw.length == 2 -> fracRaw.toLong() * 10
                    else -> fracRaw.take(3).toLong()
                }
                result += LyricLine(min * 60_000 + sec * 1000 + frac, text)
            }
        }
        return result.sortedBy { it.timeMs }
    }
}
