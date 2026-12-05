package com.xingsen.rainmusic.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.Playlist
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.songCoverUri
import com.xingsen.rainmusic.ui.theme.DangerText
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind

/**
 * 更多操作底部弹窗（原型：白色底 + 歌曲卡片 + 菜单卡片 + 圆形关闭按钮）。
 *
 * 条目顺序（固定 9 项 + 1 项条件项）：
 * 添加至歌单 / 下一首播放 / 艺术家 / 专辑 / 歌曲信息 / 定时停止 / 分享 / 隐藏歌曲 / 永久删除。
 * 「从该列表中移除」只在当前停在自建列表里时插在「添加至歌单」之后——
 * 两者同属歌单操作，拆开会让用户以为它们是两件事。
 *
 * 「定时」用的是原型里的「定时停止」，不是「定时关闭」：它停止的是播放，不是关闭应用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreActionsSheet(
    song: Song,
    controller: PlaybackController,
    timer: SleepTimerController,
    onDismiss: () -> Unit,
    onArtistClick: () -> Unit,
    onAlbumClick: () -> Unit,
    isHidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    /** 自建列表（不含默认列表）；为空时「添加至歌单」只给「新建列表」一条路 */
    playlists: List<Playlist> = emptyList(),
    /** 列表页当前选中的列表 id：只有在自建列表里才出现「从该列表中移除」 */
    currentPlaylistId: String = Playlist.DEFAULT_ID,
    onAddToPlaylist: (Playlist) -> Unit = {},
    onCreatePlaylistAndAdd: (String) -> Unit = {},
    onRemoveFromCurrentPlaylist: () -> Unit = {},
    onShare: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSongInfo by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    val currentPlaylist = playlists.firstOrNull { it.id == currentPlaylistId }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 弹层底色用页面底色，让内部的白色卡片真正"浮"起来；
        // 若同用白色，卡片只能靠 0.5dp 描边辨认，就是典型的卡中卡。
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)
    ) {
        // 新建列表的名称输入框：挂在最外层，弹窗本身是独立窗口，不会被 sheet 内容切换影响
        if (showCreateDialog) {
            AlertDialog(
                onDismissRequest = { showCreateDialog = false },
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
                            onCreatePlaylistAndAdd(name)
                            onDismiss()
                        }
                    ) { Text(stringResource(R.string.action_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateDialog = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        // 永久删除的二次确认：系统确认弹窗（Android 11+）说的是"允许此应用删除"，措辞偏技术，
        // 这里先用用户能读懂的话把后果讲清楚，再交给系统去要权限
        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text(stringResource(R.string.delete_forever_title)) },
                text = { Text(stringResource(R.string.delete_forever_message, song.title)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDeleteConfirm = false
                            onDelete()
                            onDismiss()
                        }
                    ) {
                        Text(stringResource(R.string.action_delete), color = DangerText)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        if (showSongInfo) {
            SheetHeader(title = stringResource(R.string.sheet_song_info), onClose = onDismiss)
            SongInfoSheet(song = song)
            return@ModalBottomSheet
        }
        if (showSleepTimer) {
            SheetHeader(title = stringResource(R.string.sheet_sleep_timer), onClose = onDismiss)
            SleepTimerSheet(timer = timer, onDismiss = onDismiss)
            return@ModalBottomSheet
        }
        if (showPlaylistPicker) {
            SheetHeader(title = stringResource(R.string.playlist_add_to), onClose = onDismiss)
            PlaylistPicker(
                playlists = playlists,
                onPick = { playlist ->
                    onAddToPlaylist(playlist)
                    onDismiss()
                },
                onCreate = {
                    newName = ""
                    showCreateDialog = true
                }
            )
            return@ModalBottomSheet
        }

        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            SheetHeader(title = stringResource(R.string.sheet_more_actions), onClose = onDismiss)

            // 歌曲卡片
            FloatingSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.gutter, vertical = 6.dp),
                shape = RoundedCornerShape(Radius.card),
                shadow = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverImage(
                        uri = songCoverUri(song),
                        kind = CoverKind.SONG,
                        contentDescription = null,
                        modifier = Modifier
                            .size(Size.songCover)
                            .clip(RoundedCornerShape(Radius.cover))
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp)
                    ) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${song.displayArtist} · ${song.displayAlbum}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 菜单卡片
            FloatingSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.gutter, vertical = 4.dp),
                shape = RoundedCornerShape(Radius.card),
                shadow = 2.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    // 图标统一中性色：菜单里只有"破坏性操作"才配用红色，
                    // 上一版给每个菜单项配一个品牌色（青/橙/橘红）会把普通操作误读成警告。
                    val neutral = MaterialTheme.colorScheme.onSurfaceVariant

                    ActionItem(stringResource(R.string.playlist_add_to), AppIcons.playlistAdd, neutral) {
                        showPlaylistPicker = true
                    }
                    // 只有"当前正停在这个自建列表里"才有移除的意义：
                    // 默认列表是全部歌曲，没有"移除"这个动作
                    if (currentPlaylist != null) {
                        ActionItem(
                            label = stringResource(R.string.playlist_remove_from),
                            icon = AppIcons.playlistRemove,
                            tint = neutral
                        ) {
                            onRemoveFromCurrentPlaylist()
                            onDismiss()
                        }
                    }
                    ActionItem(stringResource(R.string.action_play_next), AppIcons.playlistPlay, neutral) {
                        controller.playNext(song); onDismiss()
                    }
                    ActionItem(stringResource(R.string.label_artist, song.displayArtist), AppIcons.artistsOn, neutral, onArtistClick)
                    ActionItem(stringResource(R.string.label_album, song.displayAlbum), AppIcons.albumsOn, neutral, onAlbumClick)
                    ActionItem(stringResource(R.string.sheet_song_info), AppIcons.info, neutral) { showSongInfo = true }
                    ActionItem(stringResource(R.string.sheet_sleep_timer), AppIcons.timer, neutral) { showSleepTimer = true }
                    ActionItem(stringResource(R.string.action_share), AppIcons.share, neutral) {
                        onShare()
                        onDismiss()
                    }
                    // 隐藏是"从所有列表里消失"，不是删除；图标刻意用 visibility 而不是垃圾桶
                    ActionItem(
                        label = stringResource(
                            if (isHidden) R.string.action_unhide_song else R.string.action_hide_song
                        ),
                        icon = if (isHidden) AppIcons.hiddenSongsOn else AppIcons.hiddenSongs,
                        tint = neutral
                    ) {
                        onToggleHidden()
                        onDismiss()
                    }
                    // 菜单里唯一一项红色：删掉的是文件本体，不可恢复
                    ActionItem(
                        label = stringResource(R.string.action_delete_forever),
                        icon = AppIcons.deleteForever,
                        tint = DangerText
                    ) { showDeleteConfirm = true }
                }
            }
        }
    }
}

/**
 * 歌单选择列表：只列自建列表，末项固定「新建列表」。
 *
 * 默认列表不出现在这里——它就是全部歌曲，往"全部"里"添加"没有意义。
 */
@Composable
private fun PlaylistPicker(
    playlists: List<Playlist>,
    onPick: (Playlist) -> Unit,
    onCreate: () -> Unit
) {
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        FloatingSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.gutter, vertical = 4.dp),
            shape = RoundedCornerShape(Radius.card),
            shadow = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                playlists.forEach { playlist ->
                    ActionItem(playlist.name, AppIcons.playlistPlay, neutral) { onPick(playlist) }
                }
                ActionItem(stringResource(R.string.playlist_new), AppIcons.add, neutral, onCreate)
            }
        }
    }
}

/** 弹窗头部：标题 + 圆形关闭按钮 */
@Composable
private fun SheetHeader(title: String, onClose: () -> Unit) {    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Space.gutter, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.close,
                contentDescription = stringResource(R.string.action_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Size.iconSmall)
            )
        }
    }
}

@Composable
private fun ActionItem(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(Size.iconSmall)
        )
        Text(
            text = label,
            modifier = Modifier.padding(start = 14.dp),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}