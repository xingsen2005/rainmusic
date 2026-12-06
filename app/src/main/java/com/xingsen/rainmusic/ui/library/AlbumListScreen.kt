package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
    // 否则点 "#" 会跳到页首、点 "A" 却落在中日韩专辑之后
    val sorted = remember(albums) {
        albums.sortedWith(
            compareBy<Album> { SortKeyUtil.tierOf(it.displayName).ordinal }
                .thenBy { SortKeyUtil.secondaryKey(it.displayName) }
                .thenBy { it.displayName.lowercase() }
        )
    }
    val savedScroll = remember { library.scrollPositionFor("albums") }
    val gridState = rememberLazyGridState(savedScroll.first, savedScroll.second)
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
        val index = SortKeyUtil.tieredTargetIndex(
            items = sorted,
            letter = letter,
            current = gridState.firstVisibleItemIndex * 2,
            initialOf = { it.initial },
            nameOf = { it.displayName }
        )
        if (index >= 0) scope.launch { gridState.animateScrollToItem(index / 2) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SearchBarRow(onSearchClick = onSearchClick)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .topAreaDoubleTap { scope.launch { gridState.animateScrollToItem(0) } }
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
                    items(sorted) { album ->
                        AlbumCard(album = album, onClick = { onAlbumClick(album) })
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
