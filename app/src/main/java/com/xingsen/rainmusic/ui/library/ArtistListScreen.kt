package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.SortKeyUtil
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AlphabetIndex
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.TrackScroll
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/** 艺术家 Tab：搜索、共 N 位艺术家、艺术家列表（点头像进详情） */
@Composable
fun ArtistListScreen(
    library: LibraryViewModel,
    onSearchClick: () -> Unit,
    onArtistClick: (Artist) -> Unit,
    onOpenMediaSource: () -> Unit,
    modifier: Modifier = Modifier
) {
    val artists by library.artists.collectAsStateWithLifecycle()
    val mediaSource by library.mediaSource.collectAsStateWithLifecycle()

    // 三段排序（中文 → 其它语言 → #）：与专辑页、歌单页同一套口径。
    // 排序结果缓存在 ViewModel（F-04）：Tab 切换重建组合时不再重排一遍。
    val sorted = library.sortedArtists()
    // 字母 → 首个下标一次算好；拖拽时不再逐字母 O(n) 扫描
    val letterFirstIndex = remember(sorted) {
        SortKeyUtil.firstIndexByInitial(sorted) { it.initial }
    }

    val savedScroll = remember { library.scrollPositionFor("artists") }
    val listState = rememberLazyListState(savedScroll.first, savedScroll.second)
    val scope = rememberCoroutineScope()

    // 点字母 → 滚到该字母的第一行。与专辑页同一套口径：按 initial 匹配，
    // 找不到（这一页没有该字母）就什么都不做。
    fun jumpTo(letter: String) {
        val index = letterFirstIndex[letter] ?: return
        // 上游标准是瞬时跳转；气泡弹簧 / 震动 / 字母模糊替换才是索引条的动效
        scope.launch { listState.scrollToItem(index) }
    }

    // 把滚动方向与速度报给底栏（压缩 / 高光），见 ScrollSignal
    TrackScroll(listState)
    DisposableEffect(Unit) {
        onDispose {
            library.saveScrollPosition(
                "artists",
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        FloatingSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.gutter, vertical = 8.dp)
                .clickable(onClick = onSearchClick),
            shape = RoundedCornerShape(Radius.pill),
            shadow = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = AppIcons.search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Size.iconSmall)
                )
                Text(
                    text = stringResource(R.string.search_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .weight(1f)
                )
            }
        }

        if (sorted.isEmpty()) {
            LibraryEmptyState(
                hasSource = mediaSource.hasAnySource,
                onOpenMediaSource = onOpenMediaSource
            )
            return@Column
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.gutter, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.artists_count, sorted.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // 右侧让出 24dp 给字母索引条：条本身 20dp，留 4dp 间隙，
                // 艺术家名字不压到字母上（与歌曲页 / 专辑页同一口径）
                contentPadding = PaddingValues(
                    end = 24.dp,
                    bottom = LocalBottomInset.current + 8.dp
                )
            ) {
                items(sorted, key = { it.id }, contentType = { 0 }) { artist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = Size.songRowHeight)
                            // 与歌曲行同高同内边距（64dp / 上下 8dp）。原来用 56dp + 4dp，
                            // 圆形头像之间只隔 8dp，滚动时像一整块板；用户反馈"间隙较小"
                            .padding(horizontal = Space.gutter, vertical = 8.dp)
                            .clickable { onArtistClick(artist) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverImage(
                            uri = artist.coverUri,
                            kind = CoverKind.ARTIST,
                            contentDescription = null,
                            modifier = Modifier
                                .size(Size.songCover)
                                .clip(CircleShape)
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = artist.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.count_songs_short, artist.songCount) +
                                    " · " +
                                    stringResource(R.string.count_albums, artist.albumCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 字母索引条：与歌曲页 / 专辑页同一套标准组件（紧凑布局 + 跟手气泡）
            AlphabetIndex(
                onLetterSelected = { jumpTo(it) },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}
