package com.xingsen.rainmusic.data.model

import android.net.Uri

/**
 * 歌曲领域模型：所有音频事实来自 MediaStore，不保存裸文件路径。
 * URI 采用 content:// 形式，跨版本可用且无需存储权限读文件本体。
 */
data class Song(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val artistId: Long,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val year: Int,
    val track: Int,
    val mimeType: String,
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    val bitDepth: Int?,
    val sortKey: String,
    val initial: String
) {
    /** 无艺术家/专辑名时的展示兜底 */
    val displayArtist: String get() = artist.ifBlank { UNKNOWN_ARTIST }
    val displayAlbum: String get() = album.ifBlank { UNKNOWN_ALBUM }

    /** 专辑封面 content Uri（加载失败由 CoverImage 兜底） */
    val albumArtUri: Uri? get() = if (albumId > 0) {
        Uri.withAppendedPath(Uri.parse("content://media/external/audio/albumart"), albumId.toString())
    } else null

    companion object {
        const val UNKNOWN_ARTIST = "未知艺术家"
        const val UNKNOWN_ALBUM = "未知专辑"
    }
}
