package com.xingsen.rainmusic.ui.library

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.Playlist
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
    onOpenMediaSource: () -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by library.songs.collectAsStateWithLifecycle()
    val displaySongs by library.displaySongs.collectAsStateWithLifecycle()
    val playlists by library.playlists.collectAsStateWithLifecycle()
    val selectedPlaylistId by library.selectedPlaylistId.collectAsStateWithLifecycle()
    val mediaSource by library.mediaSource.collectAsStateWithLifecycle()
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
    val context = LocalContext.current
    // 默认列表按拼音排序；自建列表保持用户添加的顺序——顺序本身就是用户表达的一部分
    val sorted = remember(displaySongs, selectedPlaylistId) {
        if (selectedPlaylistId == Playlist.DEFAULT_ID) displaySongs.sortedBy { it.sortKey }
        else displaySongs
    }
    // 正在播放的曲目在列表中以主色高亮：点击行只播放不跳页，靠高亮给出即时反馈
    val queue by controller.queue.collectAsStateWithLifecycle()
    val playingId = queue.currentSong()?.id

    // 选择器展开态与两个对话框
    var expanded by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var removeTarget by remember { mutableStateOf<Playlist?>(null) }

    val currentPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId }
    val currentName = currentPlaylist?.name ?: stringResource(R.string.default_list)

    // 按字母索引跳转：找到首个匹配项
    fun jumpTo(letter: String) {
        val index = sorted.indexOfFirst { it.initial == letter }
        if (index >= 0) {
            scope.launch { listState.animateScrollToItem(index) }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 顶部：列表选择器（点击展开成清单）+ 搜索
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 顶部区域双击 → 按手势绑定返回列表顶部（不消费点击，搜索与选择器照常可用）
                .topAreaDoubleTap { scope.launch { listState.animateScrollToItem(0) } }
                .padding(start = Space.gutter, end = Space.gutter, top = 8.dp, bottom = 4.dp),
            // 展开后卡片会变高，搜索按钮必须贴住标题行而不是被垂直居中到卡片中段
            verticalAlignment = Alignment.Top
        ) {
            FloatingSurface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(Radius.card),
                shadow = 0.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expanded = !expanded }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = currentName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (expanded) AppIcons.chevronUp else AppIcons.chevronDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(Size.iconNormal)
                        )
                    }

                    if (expanded) {
                        // 默认列表永远排第一且没有「移除」——它是"全部歌曲"的别名，删不掉
                        PlaylistOption(
                            name = stringResource(R.string.default_list),
                            selected = selectedPlaylistId == Playlist.DEFAULT_ID,
                            onClick = {
                                library.selectPlaylist(Playlist.DEFAULT_ID)
                                expanded = false
                            }
                        )
                        playlists.forEach { playlist ->
                            PlaylistOption(
                                name = playlist.name,
                                selected = selectedPlaylistId == playlist.id,
                                onClick = {
                                    library.selectPlaylist(playlist.id)
                                    expanded = false
                                },
                                onRemove = { removeTarget = playlist }
                            )
                        }
                        // 末项永远是「新建列表」
                        PlaylistOption(
                            name = stringResource(R.string.playlist_new),
                            selected = false,
                            showAddIcon = true,
                            onClick = {
                                expanded = false
                                newName = ""
                                showCreateDialog = true
                            }
                        )
                    }
                }
            }
            IconButton(
                onClick = onSearchClick,
                modifier = Modifier.padding(top = 2.dp)
            ) {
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
                text = stringResource(R.string.songs_count, sorted.size),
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
            // 自建列表为空 ≠ 媒体库为空：这时提示"没有找到本地音乐"会让人以为歌都没了
            if (selectedPlaylistId != Playlist.DEFAULT_ID && songs.isNotEmpty()) {
                EmptyState(
                    message = stringResource(R.string.playlist_empty),
                    hint = stringResource(R.string.playlist_empty_hint),
                    icon = AppIcons.playlistPlay
                )
            } else {
                LibraryEmptyState(
                    hasSource = mediaSource.hasAnySource,
                    onOpenMediaSource = onOpenMediaSource
                )
            }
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

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false; newName = "" },
            title = { Text(stringResource(R.string.playlist_new)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.playlist_name_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName
                        showCreateDialog = false
                        newName = ""
                        scope.launch {
                            val created = library.createPlaylist(name)
                            val message = if (created == null) {
                                context.getString(R.string.playlist_name_exists)
                            } else {
                                context.getString(R.string.playlist_created, created.name)
                            }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    }
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false; newName = "" }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text(stringResource(R.string.playlist_remove_title)) },
            text = { Text(stringResource(R.string.playlist_remove_message, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        removeTarget = null
                        scope.launch {
                            library.removePlaylist(target.id)
                            Toast.makeText(
                                context,
                                context.getString(R.string.playlist_removed, target.name),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

/**
 * 选择器里的一行。
 *
 * 「移除」只出现在自建列表上：默认列表是"全部歌曲"的别名，没有可移除的对象。
 * 点击整行=切换，点「移除」只弹确认不切换，所以两个 clickable 必须分开挂。
 */
@Composable
private fun PlaylistOption(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    showAddIcon: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (onRemove != null) {
            Text(
                text = stringResource(R.string.media_source_remove),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .clip(RoundedCornerShape(Radius.small))
                    .clickable(onClick = onRemove)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        if (showAddIcon) {
            Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AppIcons.add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Size.iconNormal)
                )
            }
        }
    }
}
