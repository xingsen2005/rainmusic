package com.xingsen.rainmusic.data.model

import android.net.Uri

/** 艺术家领域模型：由扫描到的歌曲按 artistId 分组聚合。 */
data class Artist(
    val id: Long,
    val name: String,
    val albumCount: Int,
    val songCount: Int,
    val coverUri: Uri?,
    val sortKey: String,
    val initial: String
) {
    val displayName: String get() = name.ifBlank { Song.UNKNOWN_ARTIST }
}
