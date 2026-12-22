package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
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
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.common.TabHorizontalPadding
import com.xingsen.rainmusic.ui.common.UnderlineTabs
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/**
 * 流派页：每个流派一个标签，左右滑动切流派。
 *
 * 原来是一行一个流派的列表，点进去再开一个详情页——用户反馈"不易操作"：
 * 看三个流派之间来回比较，要进出详情页三次。改成标签页后左右一滑就换，
 * 也没有"进入/返回"的层级要维护。
 *
 * 歌曲集合按标签**懒加载**：`songsOfGenre` 要查 MediaStore 成员表，
 * 几十个流派一次性全查会在进页面时卡一下；进来只看当前标签，滑到哪儿才查哪儿。
 */
@Composable
fun GenreListScreen(
    library: LibraryViewModel,
    controller: PlaybackController,
    onSongMore: (Song) -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val genres by library.genres.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // 流派清单改为进入本页时再扫（F-07c），不再占冷启动路径
    LaunchedEffect(Unit) { library.ensureGenresLoaded() }

    // genre.id → 已排好序的歌曲。用 Long 作键而不是下标：流派集合会随扫描变化
    val songsByGenre = remember { mutableStateMapOf<Long, List<Song>>() }
    val loading = remember { mutableStateMapOf<Long, Boolean>() }

    val pagerState = rememberPagerState(pageCount = { genres.size })

    // 流派集合变短时（重新扫描）当前页可能越界，回到第一页
    LaunchedEffect(genres.size) {
        if (genres.isNotEmpty() && pagerState.currentPage > genres.lastIndex) {
            pagerState.scrollToPage(0)
        }
    }

    // 只加载"当前页 + 左右各一页"，滑过去时大概率已经准备好了
    LaunchedEffect(pagerState, genres) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            val pages = listOf(page - 1, page, page + 1)
                .filter { it in genres.indices }
            pages.forEach { index ->
                val genre = genres[index]
                if (songsByGenre.containsKey(genre.id) || loading[genre.id] == true) return@forEach
                loading[genre.id] = true
                scope.launch {
                    songsByGenre[genre.id] = library.songsOfGenre(genre.id)
                        .sortedWith(
                            SortKeyUtil.byNameUsingSortKey(nameOf = { it.title }, sortKeyOf = { it.sortKey })
                        )
                    loading[genre.id] = false
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Space.gutter, end = Space.gutter, top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.tab_genres),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.genres_count, genres.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (genres.isEmpty()) {
            EmptyState(
                message = stringResource(R.string.genres_empty),
                hint = stringResource(R.string.genres_empty_hint),
                icon = AppIcons.genresOn
            )
            return@Column
        }

        UnderlineTabs(
            titles = genres.map { it.name },
            selectedIndex = pagerState.currentPage,
            onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } },
            fraction = pagerState.currentPage + pagerState.currentPageOffsetFraction,
            modifier = Modifier.padding(horizontal = Space.gutter - TabHorizontalPadding)
        )

        val queueState = controller.queue.collectAsStateWithLifecycle()
        // 只投影出 playingId / isPlaying，避免 500ms 的 positionMs 更新驱动整页重组
        val playingIdState = remember { derivedStateOf { queueState.value.currentSong()?.id } }
        val playingId = playingIdState.value
        val audioPlayingState = remember { derivedStateOf { queueState.value.isPlaying } }
        val audioPlaying = audioPlayingState.value

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            // 预取一页，滑动时不会先看到空白
            beyondViewportPageCount = 1
        ) { page ->
            val genre = genres[page]
            val songs = songsByGenre[genre.id]
            when {
                songs == null -> Box(modifier = Modifier.fillMaxSize())
                songs.isEmpty() -> EmptyState(
                    message = stringResource(R.string.genres_empty),
                    hint = stringResource(R.string.genres_empty_hint)
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = LocalBottomInset.current + 8.dp
                    )
                ) {
                    itemsIndexed(songs, key = { _, song -> song.id }, contentType = { _, _ -> 0 }) { index, song ->
                        SongRow(
                            song = song,
                            onClick = {
                                controller.play(songs, index)
                                // 与歌单页一致：点歌即进播放页
                                onOpenPlayer()
                            },
                            onMoreClick = { onSongMore(song) },
                            isPlaying = song.id == playingId,
                            audioActive = audioPlaying
                        )
                    }
                }
            }
        }
    }
}
