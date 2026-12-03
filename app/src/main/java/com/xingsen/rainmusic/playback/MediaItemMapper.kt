package com.xingsen.rainmusic.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.xingsen.rainmusic.data.model.Song

/** 歌曲 ↔ Media3 MediaItem 映射。mediaId 使用歌曲 id，UI 通过 id 回查本地库。 */
object MediaItemMapper {

    fun toMediaItem(song: Song): MediaItem = MediaItem.Builder()
        .setMediaId(song.id.toString())
        .setUri(song.uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.displayArtist)
                .setAlbumTitle(song.displayAlbum)
                .setArtworkUri(songArtworkUri(song))
                .build()
        )
        .build()

    /** 歌曲封面走专辑 artwork content Uri；加载失败由 UI 的 CoverLoader 兜底 */
    private fun songArtworkUri(song: Song): android.net.Uri? =
        if (song.albumId > 0) {
            android.net.Uri.withAppendedPath(
                android.net.Uri.parse("content://media/external/audio/albumart"),
                song.albumId.toString()
            )
        } else {
            null
        }
}
