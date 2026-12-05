package com.xingsen.rainmusic.ui.common

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.xingsen.rainmusic.data.model.Song

/**
 * 扫描时解析好的专辑封面表（albumId → Uri）。
 *
 * 行内封面不能只靠 `Song.albumArtUri`：自定义文件夹里的歌是合成 albumId，系统封面表里
 * 根本没有对应记录，拼出来的 Uri 必然加载失败——列表就会整片都是占位图。真正的封面可能
 * 来自 [com.xingsen.rainmusic.data.ArtworkResolver] 从内嵌图抽出来的缓存文件，只有这层
 * 才拿得到，所以用 CompositionLocal 下发，免得给每个用到 SongRow 的页面加参数。
 *
 * 默认空表：任何未提供值的预览/测试场景退回旧行为（用 song.albumArtUri）。
 */
val LocalSongCovers = compositionLocalOf<Map<Long, Uri?>> { emptyMap() }

/**
 * 单曲封面的统一取法：解析结果优先，其次系统 albumart。
 *
 * 不要在各页面直接写 `song.albumArtUri`——那会绕开内嵌图兜底，
 * 自定义文件夹里的歌（以及系统没抽封面的专辑）在播放页/迷你条上永远是占位图。
 */
@Composable
fun songCoverUri(song: Song): Any? =
    LocalSongCovers.current[song.albumId] ?: song.albumArtUri
