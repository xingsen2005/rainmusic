package com.xingsen.rainmusic.ui.common

import com.xingsen.rainmusic.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
import dev.chrisbanes.haze.HazeState
import com.xingsen.rainmusic.ui.theme.Elevation

/**
 * 迷你播放器：详情页底部显示（封面 / 曲名 / 艺术家 / 播放键 / 下一曲）。
 *
 * 与底部导航同在 BottomCenter，同样用 [FloatingSurface] 做毛玻璃，
 * 让"列表内容在播放条背后滚动"的观感在两个位置保持一致。
 */
@Composable
fun MiniPlayer(
    controller: PlaybackController,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null
) {
    val queue by controller.queue.collectAsStateWithLifecycle()
    val song: Song? = queue.currentSong()
    if (song == null) return

    FloatingSurface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = Space.gutter,
                end = Space.gutter,
                bottom = Size.bottomBarMargin
            )
            .clickable(onClick = onOpenPlayer),
        shape = RoundedCornerShape(Radius.card),
        hazeState = hazeState,
        shadow = Elevation.panel
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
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
                    .padding(horizontal = Space.block)
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.displayArtist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { controller.togglePlayPause() }) {
                Icon(
                    imageVector = if (queue.isPlaying) AppIcons.pause else AppIcons.play,
                    contentDescription = stringResource(if (queue.isPlaying) R.string.action_pause else R.string.action_play),
                    modifier = Modifier.size(Size.iconNormal)
                )
            }
            // 暂停键右边放「下一曲」而不是「队列」：详情页底部的迷你条是一条快捷入口，
            // 用户在这里最常做的是"这首不想听，换一首"，而队列页在播放页里已经有一份，
            // 原来那个图标点了也没有任何反应（onClick 是空的）。
            IconButton(onClick = { controller.next() }) {
                Icon(
                    imageVector = AppIcons.next,
                    contentDescription = stringResource(R.string.action_next),
                    modifier = Modifier.size(Size.iconNormal)
                )
            }
        }
    }
}