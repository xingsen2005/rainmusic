package com.xingsen.rainmusic.ui.common

import com.xingsen.rainmusic.R
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind

/**
 * 歌曲列表行：封面 + 标题 + "艺术家 · 专辑" + 三点菜单。
 *
 * 密度（2026-12-05 二次调整）：行高 64dp、封面 48dp、上下各 8dp 呼吸。
 * 56dp 时封面上下只剩 4dp，连续十几行会连成一条"贴图带"——一屏仍是 9–10 行，
 * 但每行有了明确的边界。
 *
 * **不用分隔线**（用户明确要求）：631 首的长列表里，一条条横线反而像表格；
 * 靠 8dp 留白 + 64dp 行高已经能把相邻两行分开。
 *
 * 多选（[selectionMode] / [selected]）：右侧永远占 48dp，三点按钮与勾选框互换位置，
 * 进多选时行内容不位移；选中行铺一层 10% 主色底，比"只换一个勾"更容易扫读。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    /** 这一行是**当前曲目**（不是"正在出声"）——标题染色与封面指示都由它决定 */
    isPlaying: Boolean = false,
    /** 播放器是否真的在出声。false 时跳动条停下来，只保留静止三条 */
    audioActive: Boolean = true,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Size.songRowHeight)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                    else Color.Transparent
                )
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = Space.gutter, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (index != null) {
                Text(
                    text = index.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }
            Box(modifier = Modifier.size(Size.songCover)) {
                CoverImage(
                    // 优先用扫描期解析好的封面（含内嵌图兜底），拿不到再退回系统 albumart
                    uri = songCoverUri(song),
                    kind = CoverKind.SONG,
                    contentDescription = null,
                    modifier = Modifier
                        .size(Size.songCover)
                        .clip(RoundedCornerShape(Radius.cover))
                )
                if (isPlaying) {
                    // 播放态盖一层暗底 + 跳动条：标题染色只能"读"，跳动条是余光就能看到的。
                    // 暗底只取 22%：32% 时封面整体发黑，长列表里看着像封面加载失败。
                    // 暂停时跳动条停住（active = false），但暗底保留——"当前是这一首"
                    // 这个信息与"此刻有没有出声"是两件事。
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(Radius.cover))
                            .background(Color.Black.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        EqualizerBars(height = 14.dp, active = audioActive)
                    }
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    // 正在播放的曲目以主色高亮（与设计稿一致，也用于点击后即时反馈）
                    color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${song.displayArtist} · ${song.displayAlbum}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selectionMode) {
                // 与三点按钮同尺寸的占位，进/出多选时行内容零位移
                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(
                            imageVector = AppIcons.check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        )
                    }
                }
            } else {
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
    }
}