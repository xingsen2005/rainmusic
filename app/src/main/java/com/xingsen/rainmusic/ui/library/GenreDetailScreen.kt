package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.SortKeyUtil
import com.xingsen.rainmusic.data.model.Genre
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.EmptyState
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import com.xingsen.rainmusic.ui.theme.Elevation

/**
 * 流派详情：该流派下的歌曲列表。
 *
 * 歌曲集合由 ViewModel 现查（MediaStore Genres.Members ∩ 可见歌曲），
 * 不在进入页面时缓存到全局状态：流派成员关系可能随文件变化，
 * 每次进入重查比维护一份容易过期的缓存更稳。
 */
@Composable
fun GenreDetailScreen(
    genre: Genre,
    library: LibraryViewModel,
    controller: PlaybackController,
    onBack: () -> Unit,
    onSongMore: (Song) -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    var songs by remember(genre.id) { mutableStateOf<List<Song>>(emptyList()) }
    var loaded by remember(genre.id) { mutableStateOf(false) }

    LaunchedEffect(genre.id) {
        songs = library.songsOfGenre(genre.id).sortedWith(
            compareBy<Song> { SortKeyUtil.tierOf(it.title).ordinal }
                .thenBy { SortKeyUtil.secondaryKey(it.title) }
                .thenBy { it.title.lowercase() }
        )
        loaded = true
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
        }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.gutter, vertical = 12.dp)
            ) {
                Text(
                    text = genre.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.songs_count, songs.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (songs.isEmpty() && loaded) {
            item {
                EmptyState(
                    message = stringResource(R.string.genres_empty),
                    hint = stringResource(R.string.genres_empty_hint)
                )
            }
        }
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            SongRow(
                song = song,
                onClick = {
                    controller.play(songs, index)
                    onOpenPlayer()
                },
                onMoreClick = { onSongMore(song) },
                isPlaying = song.id == playingId,
                // 暂停时跳动条要停：isPlaying 表示"当前是这一首"，不是"正在出声"
                audioActive = queue.isPlaying,
            )
        }
    }
}
