package com.xingsen.rainmusic.data.model

import android.net.Uri

/** 专辑领域模型：由扫描到的歌曲按 albumId 分组聚合。 */
data class Album(
    val id: Long,
    val name: String,
    val artist: String,
    val songCount: Int,
    val totalDurationMs: Long,
    val year: Int,
    val coverUri: Uri?,
    val sortKey: String,
    val initial: String
) {
    val displayName: String get() = name.ifBlank { Song.UNKNOWN_ALBUM }
    val displayArtist: String get() = artist.ifBlank { Song.UNKNOWN_ARTIST }
}
