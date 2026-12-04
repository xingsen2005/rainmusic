package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.xingsen.rainmusic.ui.common.InfoCard
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.SectionTitle
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel

/** 每块最多展示多少条，避免"从未播放"这种长尾把页面撑到几千行 */
private const val STAT_LIMIT = 6

/**
 * 统计数据：最多播放 / 从未播放 / 最爱艺术家 / 最爱专辑 / 最爱流派。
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
    modifier: Modifier = Modifier
) {
    val songs by library.songs.collectAsStateWithLifecycle()
    val albums by library.albums.collectAsStateWithLifecycle()
    val artists by library.artists.collectAsStateWithLifecycle()
    val counts by stats.playCounts.collectAsStateWithLifecycle(initialValue = emptyMap())

    val mostPlayed = remember(songs, counts) {
        songs.filter { (counts[it.id] ?: 0) > 0 }
            .sortedByDescending { counts[it.id] ?: 0 }
            .take(STAT_LIMIT)
    }
    val neverPlayed = remember(songs, counts) {
        songs.filter { (counts[it.id] ?: 0) == 0 }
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

    // 流派排行要查 MediaStore 成员表，代价比前四项高，单独异步算一次
    var topGenres by remember { mutableStateOf<List<Pair<Genre, Int>>>(emptyList()) }
    LaunchedEffect(counts, songs.size) {
        topGenres = library.genrePlayTotals(counts).take(STAT_LIMIT)
    }

    // 用"可见歌曲的播放总次数"而不是"统计表非空"：播放过的歌被隐藏后，
    // 统计表仍然非空，但页面上每一块都是空的——那还不如直接给空态
    val totalPlays = remember(songs, counts) { songs.sumOf { counts[it.id] ?: 0 } }
    val hasAnyPlay = totalPlays > 0

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomInset.current + 8.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.tab_stats),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(
                    start = Space.gutter,
                    end = Space.gutter,
                    top = 8.dp
                )
            )
        }

        if (!hasAnyPlay) {
            item {
                EmptyState(
                    message = stringResource(R.string.stats_empty),
                    hint = stringResource(R.string.stats_empty_hint)
                )
            }
        } else {
            item { SectionTitle(stringResource(R.string.stats_most_played)) }
            item {
                InfoCard {
                    if (mostPlayed.isEmpty()) {
                        StatHint(stringResource(R.string.stats_empty))
                    } else {
                        mostPlayed.forEachIndexed { index, song ->
                            StatSongRow(
                                rank = index + 1,
                                song = song,
                                count = counts[song.id] ?: 0,
                                onClick = { controller.play(mostPlayed, index) },
                                onLongClick = { onSongMore(song) }
                            )
                            if (index != mostPlayed.lastIndex) StatDivider()
                        }
                    }
                }
            }

            item {
                SectionTitle(
                    text = stringResource(R.string.stats_never_played),
                    trailing = stringResource(R.string.songs_count, neverPlayed.size)
                )
            }
            item {
                InfoCard {
                    if (neverPlayed.isEmpty()) {
                        StatHint(stringResource(R.string.stats_never_played_none))
                    } else {
                        val preview = neverPlayed.take(STAT_LIMIT)
                        preview.forEachIndexed { index, song ->
                            StatSongRow(
                                rank = index + 1,
                                song = song,
                                count = 0,
                                onClick = { controller.play(neverPlayed, index) },
                                onLongClick = { onSongMore(song) }
                            )
                            if (index != preview.lastIndex) StatDivider()
                        }
                    }
                }
            }

            item { SectionTitle(stringResource(R.string.stats_top_artists)) }
            item {
                InfoCard {
                    if (topArtists.isEmpty()) {
                        StatHint(stringResource(R.string.stats_empty))
                    } else {
                        topArtists.forEachIndexed { index, (artist, total) ->
                            StatTextRow(
                                rank = index + 1,
                                title = artist.name,
                                subtitle = stringResource(R.string.songs_count, artist.songCount),
                                value = stringResource(R.string.stats_play_times, total),
                                onClick = { onArtistClick(artist) }
                            )
                            if (index != topArtists.lastIndex) StatDivider()
                        }
                    }
                }
            }

            item { SectionTitle(stringResource(R.string.stats_top_albums)) }
            item {
                InfoCard {
                    if (topAlbums.isEmpty()) {
                        StatHint(stringResource(R.string.stats_empty))
                    } else {
                        topAlbums.forEachIndexed { index, (album, total) ->
                            StatTextRow(
                                rank = index + 1,
                                title = album.displayName,
                                subtitle = album.displayArtist,
                                value = stringResource(R.string.stats_play_times, total),
                                onClick = { onAlbumClick(album) }
                            )
                            if (index != topAlbums.lastIndex) StatDivider()
                        }
                    }
                }
            }

            item { SectionTitle(stringResource(R.string.stats_top_genres)) }
            item {
                InfoCard {
                    if (topGenres.isEmpty()) {
                        StatHint(stringResource(R.string.stats_empty))
                    } else {
                        topGenres.forEachIndexed { index, (genre, total) ->
                            StatTextRow(
                                rank = index + 1,
                                title = genre.name,
                                subtitle = stringResource(R.string.songs_count, genre.songCount),
                                value = stringResource(R.string.stats_play_times, total),
                                onClick = { onGenreClick(genre) }
                            )
                            if (index != topGenres.lastIndex) StatDivider()
                        }
                    }
                }
            }
        }
    }
}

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
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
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
