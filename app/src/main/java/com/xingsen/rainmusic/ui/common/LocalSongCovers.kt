package com.xingsen.rainmusic.ui.common

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
 *
 * 下发的是 `State<Map>` 而不是裸 Map（F-07b / F-08）：
 * 原来用 `staticCompositionLocalOf<Map>`，封面表一换整个 Provider 以下**整棵组合**失效，
 * 冷启动封面到位时会卡一下。现在 Provider 的值是一个稳定的 State 对象，只有真正读
 * `value` 的 `songCoverUri` 才会失效；每个行再用 `derivedStateOf` 把失效范围收窄到
 * "这首歌的封面真的变了"的那几行。
 */
val LocalSongCovers = compositionLocalOf<State<Map<Long, Uri?>>> {
    mutableStateOf(emptyMap())
}

/**
 * 单曲封面的统一取法：解析结果优先，其次系统 albumart。
 *
 * 不要在各页面直接写 `song.albumArtUri`——那会绕开内嵌图兜底，
 * 自定义文件夹里的歌（以及系统没抽封面的专辑）在播放页/迷你条上永远是占位图。
 */
@Composable
fun songCoverUri(song: Song): Any? {
    val covers = LocalSongCovers.current
    // 每行只订阅"自己这张专辑"的结论：表变化时，URI 没变的行不会被判为失效
    val uri by remember(song.albumId, song.albumArtUri) {
        derivedStateOf { covers.value[song.albumId] ?: song.albumArtUri }
    }
    return uri
}
