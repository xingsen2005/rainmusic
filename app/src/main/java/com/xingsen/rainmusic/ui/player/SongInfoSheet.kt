package com.xingsen.rainmusic.ui.player

import com.xingsen.rainmusic.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.ui.theme.DividerColor
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.FileInfoReader
import com.xingsen.rainmusic.util.LocalizedDate
import com.xingsen.rainmusic.util.TimeFormatter

/**
 * 歌曲信息弹窗。
 *
 * 上一版是「标签在上、值在下」的单列堆叠：10 个字段要占 20 行，在 6.7 寸屏上要滚很久，
 * 而且标签和值之间只有 1dp，视觉上分不清谁属于谁。改成两列键值表：
 * 左列固定 100dp 标签（弱色），右列值（强色），每行 44dp，10 个字段一屏放得下。
 *
 * 缺失字段（无码率、无年份、文件不可读）**整行不渲染**，不再输出占位破折号 ——
 * 一排 "—" 既没有信息量，又让页面显得像没做完。
 *
 * 码率、采样率、位深由 [FileInfoReader] 按需读取（MIUI 的 MediaStore 无 samplerate 列）。
 */
@Composable
fun SongInfoSheet(song: Song, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val reader = remember { FileInfoReader(context) }
    var info by remember { mutableStateOf<com.xingsen.rainmusic.util.AudioFileInfo?>(null) }

    LaunchedEffect(song.id) {
        info = reader.read(song)
    }

    // 创建时间：按当前语言的日期骨架格式化（原来把带 %1$d 占位符的资源当模式用，
    // 屏幕上显示的是 "%1$4 年%2$4 月 %1$4 日"）
    val createdDate: String? = remember(song.dateAddedSec) {
        if (song.dateAddedSec > 0) LocalizedDate.format(song.dateAddedSec * 1000) else null
    }
    // 发行时间：MediaStore 的 YEAR 标签，读不到就是 0 → 显示 "—"（用户要求这一项常在）
    val unknown = stringResource(R.string.value_unknown)
    val releaseYear = song.year.takeIf { it > 0 }?.toString() ?: unknown

    val rows = buildList<Pair<String, String?>> {
        add(stringResource(R.string.songinfo_title) to song.title)
        add(stringResource(R.string.songinfo_artist) to song.displayArtist)
        add(stringResource(R.string.songinfo_album) to song.displayAlbum)
        add(stringResource(R.string.songinfo_created) to createdDate)
        add(stringResource(R.string.songinfo_release_year) to releaseYear)
        add(stringResource(R.string.songinfo_duration) to TimeFormatter.duration(song.durationMs))
        add(stringResource(R.string.songinfo_bitrate) to info?.bitrateKbps?.let { "$it kbps" })
        add(stringResource(R.string.songinfo_sample_rate) to info?.sampleRateHz?.let { "$it Hz" })
        add(stringResource(R.string.songinfo_bit_depth) to info?.bitDepth?.let { "$it bit" })
        add(stringResource(R.string.songinfo_size) to if (song.sizeBytes > 0) TimeFormatter.fileSize(song.sizeBytes) else null)
        add(stringResource(R.string.songinfo_format) to (info?.formatName ?: song.mimeType.ifBlank { null }))
    }.filter { !it.second.isNullOrBlank() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = Space.gutter, end = Space.gutter, top = 4.dp, bottom = 28.dp)
    ) {
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) {
                HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .padding(vertical = 11.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 16.dp)
                )
                Text(
                    text = value.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}