package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.HiddenSongsRepository
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.animateListItem
import com.xingsen.rainmusic.ui.common.EmptyState
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.TrackScroll
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/**
 * 隐藏歌曲：被隐藏的歌曲不会出现在任何列表 / 统计 / 搜索里，只在这里可见，可逐首或全部恢复。
 *
 * 数据源用扫描原集 [LibraryViewModel.allSongs] 而不是可见集——
 * 隐藏之后歌曲就不在可见集里了，拿可见集过滤只会得到永远空白的页面。
 */
@Composable
fun HiddenSongsScreen(
    library: LibraryViewModel,
    hidden: HiddenSongsRepository,
    controller: PlaybackController,
    onSongMore: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    val allSongs by library.allSongs.collectAsStateWithLifecycle()
    val hiddenIds by library.hiddenIds.collectAsStateWithLifecycle()
    val list = remember(allSongs, hiddenIds) {
        allSongs.filter { it.id in hiddenIds }.sortedBy { it.sortKey }
    }

    val listState = rememberLazyListState()
    // 把滚动方向与速度报给底栏（压缩 / 高光），见 ScrollSignal
    TrackScroll(listState)
    val queueState = controller.queue.collectAsStateWithLifecycle()
    // 只投影出 playingId / isPlaying：播放中 queue 每 500ms 更新（positionMs），
    // 直接订阅整份快照会让整页 + 每行跟着重组（见 SongListScreen 同款注释）。
    val playingIdState = remember { derivedStateOf { queueState.value.currentSong()?.id } }
    val playingId = playingIdState.value
    val audioPlayingState = remember { derivedStateOf { queueState.value.isPlaying } }
    val audioPlaying = audioPlayingState.value
    val scope = rememberCoroutineScope()

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Space.gutter, end = Space.gutter, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.tab_hidden),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (list.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.hidden_restore_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable { scope.launch { hidden.clear() } }
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }
        }

        if (list.isEmpty()) {
            EmptyState(
                message = stringResource(R.string.hidden_empty),
                hint = stringResource(R.string.hidden_empty_hint),
                icon = AppIcons.hiddenSongsOn
            )
        } else {
            Text(
                text = stringResource(R.string.songs_count, list.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Space.gutter, bottom = 4.dp)
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    end = 20.dp,
                    bottom = LocalBottomInset.current + 8.dp
                )
            ) {
                itemsIndexed(list, key = { _, song -> song.id }, contentType = { _, _ -> 0 }) { index, song ->
                    SongRow(
                        modifier = animateListItem(index),
                        song = song,
                        onClick = { controller.play(list, index) },
                        onMoreClick = { onSongMore(song) },
                        isPlaying = song.id == playingId,
                        // 暂停时跳动条要停：isPlaying 表示"当前是这一首"，不是"正在出声"
                        audioActive = audioPlaying,
                    )
                }
            }
        }
    }
}
