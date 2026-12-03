package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AlphabetIndex
import com.xingsen.rainmusic.ui.common.EmptyState
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.gesture.topAreaDoubleTap
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/** 播放列表页：默认列表下拉、搜索、共 N 首、排序、字母索引、点按播放 */
@Composable
fun SongListScreen(
    library: LibraryViewModel,
    controller: PlaybackController,
    onSearchClick: () -> Unit,
    onSongMore: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by library.songs.collectAsStateWithLifecycle()
    // Tab 间切换会销毁组合，滚动位置从 ViewModel 恢复并在离开时回写
    val savedScroll = remember { library.scrollPositionFor("songs") }
    val listState = rememberLazyListState(savedScroll.first, savedScroll.second)
    DisposableEffect(Unit) {
        onDispose {
            library.saveScrollPosition(
                "songs",
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }
    val scope = rememberCoroutineScope()
    val sorted = remember(songs) { songs.sortedBy { it.sortKey } }
    // 正在播放的曲目在列表中以主色高亮：点击行只播放不跳页，靠高亮给出即时反馈
    val queue by controller.queue.collectAsStateWithLifecycle()
    val playingId = queue.currentSong()?.id

    // 按字母索引跳转：找到首个匹配项
    fun jumpTo(letter: String) {
        val index = sorted.indexOfFirst { it.initial == letter }
        if (index >= 0) {
            scope.launch { listState.animateScrollToItem(index) }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 顶部：默认列表选择器 + 搜索
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 顶部区域双击 → 按手势绑定返回列表顶部（不消费点击，搜索与选择器照常可用）
                .topAreaDoubleTap { scope.launch { listState.animateScrollToItem(0) } }
                .padding(start = Space.gutter, end = Space.gutter, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FloatingSurface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(Radius.card),
                shadow = 0.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.default_list),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Icon(
                        imageVector = AppIcons.chevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Size.iconNormal)
                    )
                }
            }
            IconButton(onClick = onSearchClick) {
                Icon(
                    imageVector = AppIcons.search,
                    contentDescription = stringResource(R.string.action_search),
                    modifier = Modifier.size(Size.iconNormal)
                )
            }
        }

        // 数量 + 排序 / 视图切换
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .topAreaDoubleTap { scope.launch { listState.animateScrollToItem(0) } }
                .padding(horizontal = Space.gutter, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.songs_count, songs.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = AppIcons.sort,
                    contentDescription = stringResource(R.string.action_sort),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Size.iconSmall)
                )
                Box(Modifier.width(16.dp))
                Icon(
                    imageVector = AppIcons.viewList,
                    contentDescription = stringResource(R.string.action_list_view),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Size.iconSmall)
                )
            }
        }

        if (sorted.isEmpty()) {
            EmptyState(
                message = stringResource(R.string.no_local_music),
                hint = stringResource(R.string.no_local_music_hint)
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    // 底部留出胶囊高度：内容会滚到胶囊背后被毛玻璃糊住；
                    // 右侧留出 20dp 给字母索引，避免三点菜单与字母贴在一起
                    contentPadding = PaddingValues(end = 20.dp, bottom = LocalBottomInset.current + 8.dp)
                ) {
                    itemsIndexed(sorted, key = { _, song -> song.id }) { index, song ->
                        SongRow(
                            song = song,
                            onClick = { controller.play(sorted, index) },
                            onMoreClick = { onSongMore(song) },
                            isPlaying = song.id == playingId
                        )
                    }
                }
                AlphabetIndex(
                    onLetterSelected = { jumpTo(it) },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(20.dp)
                )
            }
        }
    }
}
