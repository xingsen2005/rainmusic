package com.xingsen.rainmusic.ui.player

import com.xingsen.rainmusic.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.data.tag.MetadataEditor
import com.xingsen.rainmusic.data.tag.formatLabel
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AppButton
import com.xingsen.rainmusic.ui.common.AppButtonSize
import com.xingsen.rainmusic.ui.common.AppButtonVariant
import com.xingsen.rainmusic.ui.common.sheetContentInset
import com.xingsen.rainmusic.ui.common.trackVerticalScroll
import com.xingsen.rainmusic.ui.theme.DividerColor
import com.xingsen.rainmusic.util.FileInfoReader
import com.xingsen.rainmusic.util.LocalizedDate
import com.xingsen.rainmusic.util.TimeFormatter
import androidx.compose.ui.platform.LocalContext

/**
 * 歌曲信息弹窗。
 *
 * 上一版是「标签在上、值在下」的单列堆叠：10 个字段要占 20 行，在 6.7 寸屏上要滚很久，
 * 而且标签和值之间只有 1dp，视觉上分不清谁属于谁。改成两列键值表：
 * 左列固定 100dp 标签（弱色），右列值（强色），每行 44dp。
 *
 * 缺失字段（无码率、无年份、文件不可读）**整行不渲染**，不再输出占位破折号 ——
 * 一排 "—" 既没有信息量，又让页面显得像没做完。两个例外是「发行时间」与「流派」：
 * 这两项是用户点名要常在的，缺失时显示 "—"。
 *
 * 码率、采样率、位深、流派由 [FileInfoReader] 按需读取（MIUI 的 MediaStore 无 samplerate 列，
 * 也没有把流派挂在 Audio.Media 上）。
 */
@Composable
fun SongInfoSheet(
    song: Song,
    modifier: Modifier = Modifier,
    onEditMetadata: () -> Unit = {}
) {
    val context = LocalContext.current
    val reader = remember { FileInfoReader(context) }
    val editor = remember { MetadataEditor(context) }
    var info by remember { mutableStateOf<com.xingsen.rainmusic.util.AudioFileInfo?>(null) }

    // 能否写标签由容器决定（MP3 / FLAC 可写，M4A / OGG / WAV 不可），是纯字符串判断，不必进协程
    val editableFormat: String? = remember(song.id) { editor.editableFormatOf(song) }

    LaunchedEffect(song.id) {
        info = reader.read(song)
    }

    // 创建时间：按当前语言的日期骨架格式化（原来把带 %1$d 占位符的资源当模式用，
    // 屏幕上显示的是 "%1$4 年%2$4 月 %1$4 日"）
    val createdDate: String? = remember(song.dateAddedSec) {
        if (song.dateAddedSec > 0) LocalizedDate.format(song.dateAddedSec * 1000) else null
    }
    // 发行时间 / 流派：读不到就显示 "—"（这两项用户要求常在）
    val unknown = stringResource(R.string.value_unknown)
    val releaseYear = song.year.takeIf { it > 0 }?.toString() ?: unknown
    val genre = info?.genre ?: unknown

    val rows = buildList<Pair<String, String?>> {
        add(stringResource(R.string.songinfo_title) to song.title)
        add(stringResource(R.string.songinfo_artist) to song.displayArtist)
        add(stringResource(R.string.songinfo_album) to song.displayAlbum)
        add(stringResource(R.string.songinfo_genre) to genre)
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
            .trackVerticalScroll()
            // 左右边跟面板顶栏按钮的外沿对齐（悬浮面板的同心内缩），不再用页面栅格
            .padding(start = sheetContentInset(), end = sheetContentInset(), top = 4.dp, bottom = 12.dp)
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

        Spacer(Modifier.height(18.dp))
        if (editableFormat != null) {
            EditMetadataButton(onClick = onEditMetadata)
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.edit_meta_scope_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            // 不可写的容器不装死：按钮位置换成一句解释，用户点不动也知道为什么
            Text(
                text = stringResource(R.string.edit_meta_unsupported, song.formatLabel()),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * 「编辑元数据」主按钮：走全项目统一的 [AppButton]（44dp / `Radius.button` / 统一下压反馈）。
 *
 * 改造前是一段手写的 56dp 圆角行（`background(primary)` + `shapes.medium` + 自带 `pressScale`），
 * 高度比项目里其它按钮高一档（56 vs 44），和同页的 A-B 循环、定时停止按钮摆在一起时明显不齐。
 */
@Composable
private fun EditMetadataButton(onClick: () -> Unit) {
    AppButton(
        text = stringResource(R.string.songinfo_edit_metadata),
        variant = AppButtonVariant.Primary,
        size = AppButtonSize.Medium,
        fillWidth = true,
        leadingIcon = AppIcons.editNote,
        onClick = onClick
    )
}
