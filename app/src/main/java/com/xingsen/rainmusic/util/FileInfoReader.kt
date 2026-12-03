package com.xingsen.rainmusic.util

import android.content.ContentResolver
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.xingsen.rainmusic.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 音频技术信息：码率 / 采样率 / 位深（歌曲信息弹窗使用） */
data class AudioFileInfo(
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    val bitDepth: Int?,
    val formatName: String?
)

class FileInfoReader(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    suspend fun read(song: Song): AudioFileInfo = withContext(Dispatchers.IO) {
        var bitrate = song.bitrateKbps
        var sampleRate = song.sampleRateHz
        var bitDepth: Int? = null

        // 1) MediaMetadataRetriever 兜底码率/采样率
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, song.uri)
            if (bitrate == null || bitrate <= 0) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toIntOrNull()?.let { bitrate = it / 1000 }
            }
            if (sampleRate == null || sampleRate <= 0) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull()?.let { sampleRate = it }
            }
            retriever.release()
        } catch (_: Exception) {
            // 文件损坏或格式不支持时返回部分信息
        }

        // 2) MediaExtractor 读取 PCM 编码（位深）
        try {
            val extractor = MediaExtractor()
            extractor.setDataSource(context, song.uri, emptyMap())
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    if (sampleRate == null || sampleRate <= 0) {
                        sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    // AudioFormat.ENCODING_PCM_* 为 API 21+，24/32bit 为 API 26+；
                    // 使用数值常量避免 minSdk 24 上的 lint NewApi 报错。
                    bitDepth = when (format.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                        3 -> 8    // ENCODING_PCM_8BIT
                        2 -> 16   // ENCODING_PCM_16BIT
                        21 -> 24  // ENCODING_PCM_24BIT (API 26+)
                        22 -> 32  // ENCODING_PCM_32BIT (API 26+)
                        else -> null
                    }
                    break
                }
            }
            extractor.release()
        } catch (_: Exception) {
            // KEY_PCM_ENCODING 在压缩音频上可能不存在
        }

        // 3) MediaStore 未给出码率时按文件大小与时长估算
        if ((bitrate == null || bitrate <= 0) && song.durationMs > 0 && song.sizeBytes > 0) {
            bitrate = (song.sizeBytes * 8L / song.durationMs).toInt()
        }

        AudioFileInfo(
            bitrateKbps = bitrate?.takeIf { it > 0 },
            sampleRateHz = sampleRate?.takeIf { it > 0 },
            bitDepth = bitDepth,
            formatName = song.mimeType.substringAfter('/').uppercase().ifBlank { null }
        )
    }
}
