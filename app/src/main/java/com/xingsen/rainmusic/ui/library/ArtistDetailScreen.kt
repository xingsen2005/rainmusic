package com.xingsen.rainmusic.ui.library

import com.xingsen.rainmusic.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.theme.DividerColor
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.viewmodel.LibraryViewModel

/** 热门歌曲展示条数（暂无播放次数统计，按曲名序取前 N 首） */
private const val HOT_SONG_LIMIT = 5

/** 艺术家详情：头像 + 名字 + 统计 / 热门歌曲 / 专辑列表 */
@Composable
fun ArtistDetailScreen(
    artist: Artist,
    library: LibraryViewModel,
    controller: PlaybackController,
    onBack: () -> Unit,
    onAlbumClick: (Album) -> Unit,
    onSongMore: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    val albums by library.albums.collectAsStateWithLifecycle()
    val songs by library.songs.collectAsStateWithLifecycle()
    // 用 artistId 精确聚合，避免重名/合作曲目的艺术家字符串不一致导致漏专辑
    val artistAlbums = remember(albums, songs, artist.id) {
        val albumIds = songs.filter { it.artistId == artist.id }.map { it.albumId }.toSet()
        albums.filter { it.id in albumIds }.sortedBy { it.sortKey }
    }
    val hotSongs = remember(songs, artist.id) {
        songs.filter { it.artistId == artist.id }
            .sortedBy { it.sortKey }
            .take(HOT_SONG_LIMIT)
    }
    val queue by controller.queue.collectAsStateWithLifecycle()
    val playingId = queue.currentSong()?.id

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomInset.current + 8.dp)
    ) {
        item {
            FloatingSurface(
                modifier = Modifier
                    .padding(start = Space.gutter, top = 4.dp)
                    .size(Size.backButton)
                    .clickable(onClick = onBack),
                shape = CircleShape,
                shadow = 4.dp
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.back,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(Size.iconNormal)
                    )
                }
            }
        }
        item {
            // 头像 + 右侧名字与统计：横向排布比"居中头像 + 居中名字"更省纵向空间，
            // 也让名字能占满剩余宽度（长乐队名不会被挤成两行居中）。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Space.gutter, end = Space.gutter, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverImage(
                    uri = artist.coverUri,
                    kind = CoverKind.ARTIST,
                    contentDescription = null,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp)
                ) {
                    Text(
                        text = artist.displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.count_songs, artist.songCount) + " · " + stringResource(R.string.count_albums, artistAlbums.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        if (hotSongs.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.section_hot_songs)) }
            itemsIndexed(hotSongs, key = { _, song -> "hot-${song.id}" }) { index, song ->
                SongRow(
                    song = song,
                    onClick = { controller.play(hotSongs, index) },
                    onMoreClick = { onSongMore(song) },
                    isPlaying = song.id == playingId
                )
            }
        }
        if (artistAlbums.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.section_albums)) }
            items(artistAlbums, key = { it.id }) { album ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Size.rowMinHeight)
                        .padding(horizontal = Space.gutter, vertical = 4.dp)
                        .clickable { onAlbumClick(album) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverImage(
                        uri = album.coverUri,
                        kind = CoverKind.ALBUM,
                        contentDescription = null,
                        modifier = Modifier
                            .size(Size.songCover)
                            .clip(RoundedCornerShape(Radius.cover))
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = album.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.count_songs_short, album.songCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** 分区标题：弱色小标题 + 细分隔线，把长列表切成可扫读的段落 */
@Composable
private fun SectionHeader(title: String) {
    // 必须包一层 Column：LazyColumn 的 item 槽位只接受一个可组合内容，
    // 直接并列 Text + Divider 会被叠在同一个原点。
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = Space.gutter,
                end = Space.gutter,
                top = 16.dp,
                bottom = 8.dp
            )
        )
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = Space.gutter),
            thickness = 0.5.dp,
            color = DividerColor
        )
    }
}