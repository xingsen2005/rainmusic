package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AlphabetIndex
import com.xingsen.rainmusic.ui.common.ArtistRow
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.gesture.topAreaDoubleTap
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/** 艺术家 Tab：圆形头像列表、单曲数、字母索引、搜索 */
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
    val sorted = remember(artists) { artists.sortedBy { it.sortKey } }
    val savedScroll = remember { library.scrollPositionFor("artists") }
    val listState = rememberLazyListState(savedScroll.first, savedScroll.second)
    DisposableEffect(Unit) {
        onDispose {
            library.saveScrollPosition(
                "artists",
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }
    val scope = rememberCoroutineScope()

    fun jumpTo(letter: String) {
        val index = sorted.indexOfFirst { it.initial == letter }
        if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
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
        Text(
            text = stringResource(R.string.artists_count, artists.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .topAreaDoubleTap { scope.launch { listState.animateScrollToItem(0) } }
                .padding(horizontal = Space.gutter, vertical = 10.dp)
        )

        if (sorted.isEmpty()) {
            LibraryEmptyState(
                hasSource = mediaSource.hasAnySource,
                onOpenMediaSource = onOpenMediaSource
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(end = 20.dp, bottom = LocalBottomInset.current + 8.dp)
                ) {
                    items(sorted, key = { it.id }) { artist ->
                        ArtistRow(artist = artist, onClick = { onArtistClick(artist) })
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
