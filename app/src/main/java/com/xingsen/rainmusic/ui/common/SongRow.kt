package com.xingsen.rainmusic.ui.common

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import com.xingsen.rainmusic.R
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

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
    onLongClick: (() -> Unit)? = null,
    /**
     * 双指刷选进行中：把已经亮起来的按下反馈收掉。
     *
     * `combinedClickable` 的涟漪是"按下即亮"，双指的第二根手指落下时第一根已经亮了，
     * 没法回溯阻止；这里发一条 `PressInteraction.Cancel` 让它当场淡出，
     * 用户看到的就是"按住了但没算点击"，而不是"亮了一下又被打断"。
     */
    pressSuppressed: Boolean = false
) {
    // 自己持有 interactionSource，才能往里面补发 Cancel
    val interactionSource = remember { MutableInteractionSource() }
    // 一个副作用管两件事：跟踪"当前按下"、以及在双指已经按住时把按下反馈收掉。
    //
    // 原来拆成两个 LaunchedEffect（一个常驻 collect + 一个按 boolean 重启），
    // 一屏十几行就是二十多个节点级协程（滚动时每个新行都要起两次），
    // 而且"当前按下"还额外占一份 MutableState。现在按下只是一个局部变量：
    // 标志走 snapshotFlow 读，行本身不再因为双指标志变化而重组。
    val suppressed = rememberUpdatedState(pressSuppressed)
    // 两条流（按下事件 / 双指标志）合并进同一个协程：原来内层又 launch 了一个 snapshotFlow，
    // 每行 2 个节点级协程，一屏十几行滚动时反复启停。用 merge 合并后每行只有 1 个。
    LaunchedEffect(interactionSource) {
        var active: PressInteraction.Press? = null
        merge(
            snapshotFlow { suppressed.value }.filter { it }.map { SuppressionTick },
            interactionSource.interactions
        ).collect { event ->
            when (event) {
                is PressInteraction.Press -> active = event
                is PressInteraction.Release, is PressInteraction.Cancel -> active = null
                SuppressionTick ->
                    // 双指已经落下：把已经亮起来的涟漪当场撤掉（看起来是"按住了但没算点击"）
                    active?.let { interactionSource.tryEmit(PressInteraction.Cancel(it)) }
                else -> Unit
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // 选中底色的形变（§10）：圆角 8dp → 16dp、alpha 0 → 10% 渐入。
        // 原来是一层**直角**纯色块瞬间出现——连圆角都没有，进入多选时读作"闪一下"。
        // 用一条 progress 同时驱动圆角与 alpha（不是两个 animate*AsState）：
        // 分开驱动会出现"圆角变完了底色还没上"的中间态。
        // appear 不在组合期读：state 对象传给绘制修饰符，在绘制期读取，
        // 动画每帧只触发重绘、不再让整行（两行 Text + 封面 + 按钮）重组。
        val appearState = animateFloatAsState(
            targetValue = if (selected) 1f else 0f,
            animationSpec = Motion.standard(),
            label = "rowSelect"
        )
        val selectedFill = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Size.songRowHeight)
                // 未选中（appear == 0）时完全不画：与原先"不挂 clip/background"一样零额外绘制层。
                // 选中底色用 drawWithContent 在绘制期按 appear 现算圆角与透明度，
                // 几何（圆角 = Radius.cover + 8dp × appear）与动效参数与原实现完全一致。
                .drawWithContent {
                    val appear = appearState.value
                    if (appear > 0f) {
                        val inset = Radius.cover.toPx() + 8.dp.toPx() * appear
                        val corner = CornerRadius(inset, inset)
                        val path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    left = 0f, top = 0f, right = size.width, bottom = size.height,
                                    cornerRadius = corner
                                )
                            )
                        }
                        val fill = selectedFill.copy(alpha = selectedFill.alpha * appear)
                        clipPath(path, ClipOp.Intersect) {
                            drawRect(color = fill)
                        }
                    }
                    drawContent()
                }
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                    onLongClick = onLongClick
                )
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

/** [SongRow] 内部信号：双指刷选已开始，需要撤掉已亮起的涟漪 */
private object SuppressionTick
