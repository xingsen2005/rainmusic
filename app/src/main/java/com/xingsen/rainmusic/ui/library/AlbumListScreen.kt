package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.SortKeyUtil
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AlbumCard
import com.xingsen.rainmusic.ui.common.AlphabetIndex
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.gesture.topAreaDoubleTap
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.TrackScroll
import com.xingsen.rainmusic.ui.common.glideToItem
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/** 专辑 Tab：搜索、共 N 个专辑、双列网格、字母索引 */
@Composable
fun AlbumListScreen(
    library: LibraryViewModel,
    onSearchClick: () -> Unit,
    onAlbumClick: (Album) -> Unit,
    onOpenMediaSource: () -> Unit,
    modifier: Modifier = Modifier
) {
    val albums by library.albums.collectAsStateWithLifecycle()
    val mediaSource by library.mediaSource.collectAsStateWithLifecycle()
    // 三段排序（中文 → 其它语言 → #）必须与右侧索引条 A-Z/# 同序，
    // 否则点 "#" 会跳到页首、点 "A" 却落在中日韩专辑之后。
    // 排序结果缓存在 ViewModel（F-04）：Tab 切换重建组合时不再重排一遍。
    val sorted = library.sortedAlbums()
    // 字母 → 首个下标一次算好；拖拽时不再逐字母 O(n) 扫描
    val letterFirstIndex = remember(sorted) {
        SortKeyUtil.firstIndexByInitial(sorted) { it.initial }
    }
    val savedScroll = remember { library.scrollPositionFor("albums") }
    val gridState = rememberLazyGridState(savedScroll.first, savedScroll.second)
    val density = LocalDensity.current
    DisposableEffect(Unit) {
        onDispose {
            library.saveScrollPosition(
                "albums",
                gridState.firstVisibleItemIndex,
                gridState.firstVisibleItemScrollOffset
            )
        }
    }
    val scope = rememberCoroutineScope()

    fun jumpTo(letter: String) {
        val index = letterFirstIndex[letter] ?: return
        // 上游标准是瞬时跳转；网格每行 2 张，下标要除以 2
        scope.launch { gridState.scrollToItem(index / 2) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SearchBarRow(onSearchClick = onSearchClick)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .topAreaDoubleTap { scope.launch { gridState.glideToItem(0, density) } }
                .padding(horizontal = Space.gutter, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.albums_count, albums.size),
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
                Box(Modifier.width(Space.block))
                Icon(
                    imageVector = AppIcons.viewGrid,
                    contentDescription = stringResource(R.string.action_grid_view),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Size.iconSmall)
                )
            }
        }

        if (sorted.isEmpty()) {
            LibraryEmptyState(
                hasSource = mediaSource.hasAnySource,
                onOpenMediaSource = onOpenMediaSource
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                // 专辑网格滚动时同步滚动信号 → 底栏玻璃走运动档（与歌单列表同一降档通道）
                TrackScroll(gridState)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    // 底部让位给胶囊导航，网格可滚到胶囊背后
                    contentPadding = PaddingValues(
                        start = Space.gutter,
                        end = Space.gutter + 12.dp,
                        top = 4.dp,
                        bottom = LocalBottomInset.current + 8.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(Space.cardGap),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(sorted, key = { it.id }, contentType = { 0 }) { album ->
                        AlbumCard(album = album, onClick = { onAlbumClick(album) })
                    }
                }
                // 字母索引条：紧凑布局（标准宽度 20dp），整条竖直居中。
                // 气泡向左溢出到网格上方，不占网格的位置（网格右侧已让出 Space.gutter + 12dp）。
                AlphabetIndex(
                    onLetterSelected = { jumpTo(it) },
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        }
    }
}

@Composable
private fun SearchBarRow(onSearchClick: () -> Unit) {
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
}
