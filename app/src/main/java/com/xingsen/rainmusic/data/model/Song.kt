package com.xingsen.rainmusic.data.model

import android.net.Uri
import androidx.compose.runtime.Immutable

/**
 * 歌曲领域模型：所有音频事实来自 MediaStore，不保存裸文件路径。
 * URI 采用 content:// 形式，跨版本可用且无需存储权限读文件本体。
 *
 * T-MEM-07：标注 `@Immutable`——字段全是 val（Uri 按对象引用），Compose 编译器此前会把
 * 含 Uri 的 Song 判为不稳定，导致列表行跳过（[rowTag] 版本戳）失效、任何无关重组都带动
 * 整屏行重组。标上后只有入参真的变化的那些行会重组。
 */
@Immutable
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
    val initial: String,
    /**
     * 行重排用的"版本戳"：默认 0，仅拖拽重排移动到的行会被改写（见 SongDragState）。
     * 不参与排序/展示，只让被移动的那几行 SongRow 因入参变化而重组，其余行可跳过。
     */
    val rowTag: Int = 0
) {
    /** 无艺术家/专辑名时的展示兜底 */
    val displayArtist: String get() = artist.ifBlank { UNKNOWN_ARTIST }
    val displayAlbum: String get() = album.ifBlank { UNKNOWN_ALBUM }

    /**
     * 专辑封面 content Uri（加载失败由 CoverImage 兜底）。
     *
     * 由 getter 改成构造期算一次的 val：原先每次访问都新建两个 Uri 对象，
     * 而 `LocalSongCovers` 未命中时（自定义文件夹的合成 albumId 必然未命中）
     * 每次组合都拿到新实例 → Coil 的 AsyncImage 以 model 为缓存键 → 请求重建、闪占位图。
     * 值与原 getter 逐字符一致。
     */
    val albumArtUri: Uri? = if (albumId > 0) {
        Uri.withAppendedPath(Uri.parse("content://media/external/audio/albumart"), albumId.toString())
    } else null

    companion object {
        const val UNKNOWN_ARTIST = "未知艺术家"
        const val UNKNOWN_ALBUM = "未知专辑"
    }
}
