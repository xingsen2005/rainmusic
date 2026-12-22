package com.xingsen.rainmusic.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.data.model.Genre
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.common.EmptyState
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.TabHorizontalPadding
import com.xingsen.rainmusic.ui.common.TrackedLazyColumn
import com.xingsen.rainmusic.ui.common.TrackedLazyColumn
import com.xingsen.rainmusic.ui.common.UnderlineTabs
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/**
 * 每个榜单最多展示多少条。
 *
 * 2026-12-06 从 6 抬到 100（用户要求）：统计页改成标签页之后，一个页面只放一个榜单，
 * 纵向空间全给它，6 条的时代是"五个榜单一页纵向排下来"的产物，现在没有那个约束了。
 */
private const val STAT_LIMIT = 100

/** 统计页的五个标签，顺序即展示顺序 */
private enum class StatTab(@param:StringRes val labelRes: Int) {
    MOST_PLAYED(R.string.stats_most_played),
    NEVER_PLAYED(R.string.stats_never_played),
    TOP_ARTISTS(R.string.stats_top_artists),
    TOP_ALBUMS(R.string.stats_top_albums),
    TOP_GENRES(R.string.stats_top_genres)
}

/**
 * 统计数据：最多播放 / 从未播放 / 最爱艺术家 / 最爱专辑 / 最爱流派。
 *
 * 原来五项纵向排在一页里，每项只截 6 条——五个 `InfoCard` 叠下来，
 * 想看清"第 7 名是谁"必须换页面。现在改成标签页左右切换，一页一个榜单、最多 100 条。
 *
 * 全部由「播放次数表 × 当前可见歌曲」现算，不额外持久化汇总结果——
 * 隐藏一首歌或删一个文件后，排行应该立刻跟着变，而不是留着一份过期的 Top N。
 */
@Composable
fun StatsScreen(
    library: LibraryViewModel,
    stats: com.xingsen.rainmusic.data.PlayStatsRepository,
    controller: PlaybackController,
    onSongMore: (Song) -> Unit,
    onAlbumClick: (Album) -> Unit,
    onArtistClick: (Artist) -> Unit,
    onGenreClick: (Genre) -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by library.songs.collectAsStateWithLifecycle()
    val albums by library.albums.collectAsStateWithLifecycle()
    val artists by library.artists.collectAsStateWithLifecycle()
    // 流派排行要查 MediaStore 成员表，必须等流派扫描完才有东西可算
    val genres by library.genres.collectAsStateWithLifecycle()
    // 流派清单懒加载（F-07c）：进入统计页时才扫，冷启动不占 IO
    LaunchedEffect(Unit) { library.ensureGenresLoaded() }
    val counts by stats.playCounts.collectAsStateWithLifecycle(initialValue = emptyMap())

    val mostPlayed = remember(songs, counts) {
        songs.filter { (counts[it.id] ?: 0) > 0 }
            .sortedByDescending { counts[it.id] ?: 0 }
            .take(STAT_LIMIT)
    }
    val neverPlayed = remember(songs, counts) {
        songs.filter { (counts[it.id] ?: 0) == 0 }.take(STAT_LIMIT)
    }
    val topArtists = remember(artists, songs, counts) {
        if (counts.isEmpty()) emptyList() else {
            val byArtist = songs.groupBy { it.artistId }
            artists.map { artist ->
                artist to (byArtist[artist.id]?.sumOf { counts[it.id] ?: 0 } ?: 0)
            }.filter { it.second > 0 }
                .sortedByDescending { it.second }
                .take(STAT_LIMIT)
        }
    }
    val topAlbums = remember(albums, songs, counts) {
        if (counts.isEmpty()) emptyList() else {
            val byAlbum = songs.groupBy { it.albumId }
            albums.map { album ->
                album to (byAlbum[album.id]?.sumOf { counts[it.id] ?: 0 } ?: 0)
            }.filter { it.second > 0 }
                .sortedByDescending { it.second }
                .take(STAT_LIMIT)
        }
    }

    // 流派排行要查 MediaStore 成员表，代价比前四项高，单独异步算一次。
    // 依赖里必须带 genres.size：播放次数从 DataStore 读得比流派扫描快，
    // 只在 counts 上挂 key 时，流派还没扫完就已经算过一次（结果空），之后不会再重算——
    // 表现就是"最爱流派"永远显示"还没有播放记录"。
    var topGenres by remember { mutableStateOf<List<Pair<Genre, Int>>>(emptyList()) }
    LaunchedEffect(counts, songs.size, genres.size) {
        topGenres = library.genrePlayTotals(counts).take(STAT_LIMIT)
    }

    // 用"可见歌曲的播放总次数"而不是"统计表非空"：播放过的歌被隐藏后，
    // 统计表仍然非空，但页面上每一块都是空的——那还不如直接给空态
    val totalPlays = remember(songs, counts) { songs.sumOf { counts[it.id] ?: 0 } }
    val hasAnyPlay = totalPlays > 0

    val tabs = StatTab.entries
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val scope = rememberCoroutineScope()

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.tab_stats),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(
                start = Space.gutter,
                end = Space.gutter,
                top = 8.dp,
                bottom = 2.dp
            )
        )

        if (!hasAnyPlay) {
            EmptyState(
                message = stringResource(R.string.stats_empty),
                hint = stringResource(R.string.stats_empty_hint)
            )
            return@Column
        }

        UnderlineTabs(
            titles = tabs.map { stringResource(it.labelRes) },
            selectedIndex = pagerState.currentPage,
            onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } },
            fraction = pagerState.currentPage + pagerState.currentPageOffsetFraction,
            modifier = Modifier.padding(horizontal = Space.gutter - TabHorizontalPadding)
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1
        ) { page ->
            when (tabs[page]) {
                StatTab.MOST_PLAYED -> SongStatPage(
                    songs = mostPlayed,
                    emptyText = stringResource(R.string.stats_empty),
                    countOf = { counts[it.id] ?: 0 },
                    onPlay = { index ->
                        controller.play(mostPlayed, index)
                        onOpenPlayer()
                    },
                    onSongMore = onSongMore
                )

                StatTab.NEVER_PLAYED -> SongStatPage(
                    songs = neverPlayed,
                    emptyText = stringResource(R.string.stats_never_played_none),
                    countOf = { 0 },
                    onPlay = { index ->
                        controller.play(neverPlayed, index)
                        onOpenPlayer()
                    },
                    onSongMore = onSongMore
                )

                StatTab.TOP_ARTISTS -> TextStatPage(
                    rows = topArtists.map { (artist, total) ->
                        StatText(
                            title = artist.displayName,
                            subtitle = stringResource(R.string.songs_count, artist.songCount),
                            value = stringResource(R.string.stats_play_times, total),
                            onClick = { onArtistClick(artist) }
                        )
                    },
                    emptyText = stringResource(R.string.stats_empty)
                )

                StatTab.TOP_ALBUMS -> TextStatPage(
                    rows = topAlbums.map { (album, total) ->
                        StatText(
                            title = album.displayName,
                            subtitle = album.displayArtist,
                            value = stringResource(R.string.stats_play_times, total),
                            onClick = { onAlbumClick(album) }
                        )
                    },
                    emptyText = stringResource(R.string.stats_empty)
                )

                StatTab.TOP_GENRES -> TextStatPage(
                    rows = topGenres.map { (genre, total) ->
                        StatText(
                            title = genre.name,
                            subtitle = stringResource(R.string.songs_count, genre.songCount),
                            value = stringResource(R.string.stats_play_times, total),
                            onClick = { onGenreClick(genre) }
                        )
                    },
                    emptyText = stringResource(R.string.stats_empty)
                )
            }
        }
    }
}

/** 歌曲榜单页：最多播放 / 从未播放共用 */
@Composable
private fun SongStatPage(
    songs: List<Song>,
    emptyText: String,
    countOf: (Song) -> Int,
    onPlay: (Int) -> Unit,
    onSongMore: (Song) -> Unit
) {
    if (songs.isEmpty()) {
        StatHintPage(emptyText)
        return
    }
    TrackedLazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomInset.current + 8.dp)
    ) {
        itemsIndexed(songs, key = { _, song -> song.id }, contentType = { _, _ -> 0 }) { index, song ->
            StatSongRow(
                rank = index + 1,
                song = song,
                count = countOf(song),
                onClick = { onPlay(index) },
                onLongClick = { onSongMore(song) }
            )
            if (index != songs.lastIndex) StatDivider()
        }
    }
}

/** 文本榜单页：艺术家 / 专辑 / 流派共用 */
@Composable
private fun TextStatPage(rows: List<StatText>, emptyText: String) {
    if (rows.isEmpty()) {
        StatHintPage(emptyText)
        return
    }
    TrackedLazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomInset.current + 8.dp)
    ) {
        itemsIndexed(rows, key = { index, _ -> index }, contentType = { _, _ -> 0 }) { index, row ->
            StatTextRow(
                rank = index + 1,
                title = row.title,
                subtitle = row.subtitle,
                value = row.value,
                onClick = row.onClick
            )
            if (index != rows.lastIndex) StatDivider()
        }
    }
}

/** 榜单为空时的单页提示，保留底部让位，避免内容贴到导航胶囊下面 */
@Composable
private fun StatHintPage(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = LocalBottomInset.current),
        contentAlignment = Alignment.TopStart
    ) {
        StatHint(text)
    }
}

private data class StatText(
    val title: String,
    val subtitle: String,
    val value: String,
    val onClick: () -> Unit
)

@Composable
private fun StatDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 44.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
private fun StatHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StatSongRow(
    rank: Int,
    song: Song,
    count: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(28.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.displayArtist,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (count > 0) {
            Text(
                text = stringResource(R.string.stats_play_times, count),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun StatTextRow(
    rank: Int,
    title: String,
    subtitle: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(28.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
