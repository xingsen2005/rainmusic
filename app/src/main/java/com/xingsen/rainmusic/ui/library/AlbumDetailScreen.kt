package com.xingsen.rainmusic.ui.library

import com.xingsen.rainmusic.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.util.TimeFormatter
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import com.xingsen.rainmusic.ui.theme.Elevation

/** 专辑详情：封面 / 名称 / 艺术家 / 播放全部 / 随机播放 / 统计 / 歌曲列表 */
@Composable
fun AlbumDetailScreen(
    album: Album,
    library: LibraryViewModel,
    controller: PlaybackController,
    onBack: () -> Unit,
    onSongMore: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by library.songs.collectAsStateWithLifecycle()
    val albumSongs = remember(songs, album.id) {
        songs.filter { it.albumId == album.id }.sortedBy { it.track }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomInset.current + 8.dp)
    ) {
        item {
            // 原型：白色圆形返回按钮（带轻微阴影），非裸图标
            FloatingSurface(
                modifier = Modifier
                    .padding(start = Space.gutter, top = 4.dp)
                    .size(Size.backButton)
                    .clickable(onClick = onBack),
                shape = CircleShape,
                shadow = Elevation.card
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.back,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(Size.iconSmall)
                    )
                }
            }
        }
        item {
            // 封面与下方所有内容共用同一条 16dp 栅格：左缘对齐比"封面 48dp 内缩、文字 16dp"
            // 更整齐，也让封面成为页面的视觉主体。
            CoverImage(
                uri = album.coverUri,
                kind = CoverKind.ALBUM,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.gutter)
                    .padding(top = 8.dp)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(Radius.coverLarge))
            )
        }
        item {
            // 专辑名 / 艺术家 / 统计三项居中：封面是整页唯一的视觉主体，
            // 标题左对齐时和封面左缘形成一条硬边，下方又只有两行短文字，重心偏左很明显
            Text(
                text = album.displayName,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Space.gutter, end = Space.gutter, top = 16.dp)
            )
            Text(
                text = album.displayArtist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Space.gutter, end = Space.gutter, top = 2.dp)
            )
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.gutter, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(Space.block)
            ) {
                Button(
                    onClick = { if (albumSongs.isNotEmpty()) controller.play(albumSongs, 0) },
                    modifier = Modifier
                        .weight(1f)
                        .height(Size.buttonHeight),
                    shape = RoundedCornerShape(Radius.button),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.play,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.album_play_all),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (albumSongs.isNotEmpty()) {
                            controller.play(albumSongs.shuffled(), 0)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(Size.buttonHeight),
                    shape = RoundedCornerShape(Radius.button),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.shuffle,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.play_mode_shuffle),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
        item {
            // 三项固定显示（歌曲 / 总时长 / 发行时间）。发行时间优先用专辑聚合时带上的年份，
            // 没有就退到专辑内任意一首歌的 YEAR 标签——同一张碟的曲目年份基本一致，
            // 取第一首非 0 的值就够，不必为它单独扫一遍文件。
            // 真的一年都读不到时显示 "—"：这一项是用户主动要求新增的，空着会让人以为界面没做完。
            val releaseYear = remember(album.id, album.year, albumSongs) {
                album.year.takeIf { it > 0 }
                    ?: albumSongs.firstNotNullOfOrNull { it.year.takeIf { y -> y > 0 } }
            }
            val unknown = stringResource(R.string.value_unknown)
            val stats = buildList {
                add(albumSongs.size.toString() to stringResource(R.string.album_songs))
                add(
                    (if (album.totalDurationMs > 0) TimeFormatter.duration(album.totalDurationMs) else unknown)
                        to stringResource(R.string.album_total_duration)
                )
                // 用户口径统一叫「发行时间」：原来这里叫「发行年份」，与歌曲信息里新增的
                // 「发行时间」同一个值两个名字，看起来像两个不同的字段
                add((releaseYear?.toString() ?: unknown) to stringResource(R.string.songinfo_release_year))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Space.gutter, end = Space.gutter, top = 4.dp, bottom = 12.dp),
                // 统计跟着标题一起居中：三项之间留 24dp 太紧，用 SpaceEvenly 均匀铺开，
                // 既能居中，也不会因为某一项文字长就偏到一边
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                stats.forEach { (value, label) -> StatText(value, label) }
            }
        }
        itemsIndexed(albumSongs, key = { _, song -> song.id }) { index, song ->
            AlbumSongRow(
                index = index + 1,
                song = song,
                onClick = { controller.play(albumSongs, index) },
                onMoreClick = { onSongMore(song) }
            )
        }
    }
}

/** 专辑内歌曲行：序号 + 标题/艺术家 + 三点（原型无封面缩略图） */
@Composable
private fun AlbumSongRow(
    index: Int,
    song: Song,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable(onClick = onClick)
            .padding(start = Space.gutter, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = index.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(28.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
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
        IconButton(onClick = onMoreClick, modifier = Modifier.size(44.dp)) {
            Icon(
                imageVector = AppIcons.more,
                contentDescription = stringResource(R.string.action_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Size.iconSmall)
            )
        }
    }
}

@Composable
private fun StatText(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}