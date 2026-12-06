package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.ArtistRow
import com.xingsen.rainmusic.ui.common.EmptyState
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.SearchBar
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import com.xingsen.rainmusic.ui.theme.Elevation

/** 搜索页：实时过滤歌曲/专辑/艺术家；空结果显示"没有搜索结果" */
@Composable
fun SearchScreen(
    library: LibraryViewModel,
    controller: PlaybackController,
    onBack: () -> Unit,
    onAlbumClick: (Album) -> Unit,
    onArtistClick: (Artist) -> Unit,
    onSongMore: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    val songs by library.songs.collectAsStateWithLifecycle()
    val albums by library.albums.collectAsStateWithLifecycle()
    val artists by library.artists.collectAsStateWithLifecycle()

    val keyword = query.trim()
    val matchedSongs = remember(keyword, songs) {
        if (keyword.isEmpty()) emptyList()
        else songs.filter {
            it.title.contains(keyword, true) ||
                it.artist.contains(keyword, true) ||
                it.album.contains(keyword, true)
        }
    }
    val matchedAlbums = remember(keyword, albums) {
        if (keyword.isEmpty()) emptyList()
        else albums.filter { it.name.contains(keyword, true) || it.artist.contains(keyword, true) }
    }
    val matchedArtists = remember(keyword, artists) {
        if (keyword.isEmpty()) emptyList()
        else artists.filter { it.name.contains(keyword, true) }
    }
    val hasResult = matchedSongs.isNotEmpty() || matchedAlbums.isNotEmpty() || matchedArtists.isNotEmpty()
    val queue by controller.queue.collectAsStateWithLifecycle()
    val playingId = queue.currentSong()?.id

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = Space.gutter, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 原型：白色圆形返回按钮
            com.xingsen.rainmusic.ui.common.FloatingSurface(
                modifier = Modifier
                    .size(Size.backButton)
                    .clickable(onClick = onBack),
                shape = androidx.compose.foundation.shape.CircleShape,
                shadow = Elevation.card
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.back,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(Size.iconSmall)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            SearchBar(query = query, onQueryChange = { query = it }, modifier = Modifier.weight(1f))
        }

        // 刚进入搜索页（还没输入）不该显示"没有搜索结果"，那是错误命题；
        // 空查询给引导态，有查询但无命中才给否定态。
        if (keyword.isEmpty()) {
            EmptyState(
                message = stringResource(R.string.search_prompt),
                hint = stringResource(R.string.search_prompt_hint),
                topAligned = true,
                icon = AppIcons.search
            )
        } else if (!hasResult) {
            EmptyState(
                message = stringResource(R.string.no_search_result),
                hint = stringResource(R.string.no_search_result_hint),
                topAligned = true
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = LocalBottomInset.current + 8.dp)
            ) {
                if (matchedSongs.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.section_songs)) }
                    items(matchedSongs, key = { it.id }) { song ->
                        SongRow(
                            song = song,
                            onClick = { controller.play(matchedSongs, matchedSongs.indexOf(song)) },
                            onMoreClick = { onSongMore(song) },
                            isPlaying = song.id == playingId,
                            // 暂停时跳动条要停：isPlaying 表示"当前是这一首"，不是"正在出声"
                            audioActive = queue.isPlaying,
                        )
                    }
                }
                if (matchedAlbums.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.section_albums)) }
                    items(matchedAlbums, key = { "album-${it.id}" }) { album ->
                        AlbumResultRow(album = album, onClick = { onAlbumClick(album) })
                    }
                }
                if (matchedArtists.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.section_artists)) }
                    items(matchedArtists, key = { "artist-${it.id}" }) { artist ->
                        ArtistRow(artist = artist, onClick = { onArtistClick(artist) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = Space.gutter, top = 12.dp, bottom = 4.dp)
    )
}

/** 搜索结果中的专辑行：小封面 + 名称 + 艺术家（列表更省空间，避免键盘遮挡） */
@Composable
private fun AlbumResultRow(album: Album, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable(onClick = onClick)
            .padding(start = Space.gutter, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverImage(
            uri = album.coverUri,
            kind = CoverKind.ALBUM,
            contentDescription = null,
            modifier = Modifier
                .size(Size.songCover)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.cover))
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
                text = album.displayArtist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
