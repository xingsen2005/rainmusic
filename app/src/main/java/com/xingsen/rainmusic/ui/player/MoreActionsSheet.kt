package com.xingsen.rainmusic.ui.player

import com.xingsen.rainmusic.R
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind

/**
 * 更多操作底部弹窗（原型：白色底 + 歌曲卡片 + 菜单卡片 + 圆形关闭按钮）。
 *
 * 覆盖：下一首播放 / 艺术家 / 专辑 / 歌曲信息 / 定时停止 / 隐藏歌曲。
 * 「添加至歌单」「永久删除」依赖歌单模型与二次确认流程，属后续阶段。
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
    onToggleHidden: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSongInfo by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 弹层底色用页面底色，让内部的白色卡片真正"浮"起来；
        // 若同用白色，卡片只能靠 0.5dp 描边辨认，就是典型的卡中卡。
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)
    ) {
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
                        uri = song.albumArtUri,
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
                    ActionItem(stringResource(R.string.action_play_next), AppIcons.playlistPlay, neutral) {
                        controller.playNext(song); onDismiss()
                    }
                    ActionItem(stringResource(R.string.label_artist, song.displayArtist), AppIcons.artistsOn, neutral, onArtistClick)
                    ActionItem(stringResource(R.string.label_album, song.displayAlbum), AppIcons.albumsOn, neutral, onAlbumClick)
                    ActionItem(stringResource(R.string.sheet_song_info), AppIcons.info, neutral) { showSongInfo = true }
                    ActionItem(stringResource(R.string.sheet_sleep_timer), AppIcons.timer, neutral) { showSleepTimer = true }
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
                }
            }
        }
    }
}

/** 弹窗头部：标题 + 圆形关闭按钮 */
@Composable
private fun SheetHeader(title: String, onClose: () -> Unit) {
    Row(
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