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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.data.SortKeyUtil
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.common.TabHorizontalPadding
import com.xingsen.rainmusic.ui.common.UnderlineTabs
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import com.xingsen.rainmusic.ui.theme.Elevation
import kotlinx.coroutines.launch

/**
 * 艺术家详情：头像 + 名字 + 统计，下面是「全部歌曲 / 专辑」两个标签页。
 *
 * 原来是单列长页——歌曲几十首时专辑被挤到很下面，想看这个艺术家出过哪几张唱片
 * 得一路划过去。拆成标签页后两件事各占一屏，左右滑就切。
 *
 * 第一页不再是「热门歌曲」：应用里没有可靠的"热门"口径（播放次数只统计本机，
 * 冷门曲目永远进不了前 5），截断到 5 首反而让人以为这个艺术家只有 5 首。
 */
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
    val artistSongs = remember(songs, artist.id) {
        songs.filter { it.artistId == artist.id }
            .sortedWith(
                compareBy<Song> { SortKeyUtil.tierOf(it.title).ordinal }
                    .thenBy { SortKeyUtil.secondaryKey(it.title) }
                    .thenBy { it.title.lowercase() }
            )
    }
    val queue by controller.queue.collectAsStateWithLifecycle()
    val playingId = queue.currentSong()?.id

    // 没有专辑时不留一个永远空白的标签页
    val tabTitles = remember(artistAlbums.isEmpty()) {
        if (artistAlbums.isEmpty()) {
            listOf(R.string.section_all_songs)
        } else {
            listOf(R.string.section_all_songs, R.string.section_albums)
        }
    }
    val pagerState = rememberPagerState(pageCount = { tabTitles.size })
    val scope = rememberCoroutineScope()

    Column(modifier = modifier.fillMaxSize()) {
        FloatingSurface(
            modifier = Modifier
                .padding(start = Space.gutter, top = 4.dp)
                .size(Size.backButton)
                .clickable(onClick = onBack),
            shape = CircleShape,
            shadow = Elevation.card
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

        // 头像 + 右侧名字与统计：横向排布比"居中头像 + 居中名字"更省纵向空间，
        // 也让名字能占满剩余宽度（长乐队名不会被挤成两行居中）。
        // 改标签页后这块必须钉在 pager 外面：页内滚动时头像名字跟着滚走，
        // 切页时就不知道自己在看谁。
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
                    text = stringResource(R.string.count_songs, artist.songCount) + " · " +
                        stringResource(R.string.count_albums, artistAlbums.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        UnderlineTabs(
            titles = tabTitles.map { stringResource(it) },
            selectedIndex = pagerState.currentPage,
            onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } },
            fraction = pagerState.currentPage + pagerState.currentPageOffsetFraction,
            modifier = Modifier.padding(horizontal = Space.gutter - TabHorizontalPadding)
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            beyondViewportPageCount = 1
        ) { page ->
            when (page) {
                0 -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = LocalBottomInset.current + 8.dp
                    )
                ) {
                    itemsIndexed(artistSongs, key = { _, song -> song.id }) { index, song ->
                        SongRow(
                            song = song,
                            onClick = { controller.play(artistSongs, index) },
                            onMoreClick = { onSongMore(song) },
                            isPlaying = song.id == playingId,
                            // 暂停时跳动条要停：isPlaying 表示"当前是这一首"，不是"正在出声"
                            audioActive = queue.isPlaying,
                        )
                    }
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = LocalBottomInset.current + 8.dp
                    )
                ) {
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
                                    text = stringResource(
                                        R.string.count_songs_short,
                                        album.songCount
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
