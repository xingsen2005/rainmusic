package com.xingsen.rainmusic.ui.common

import com.xingsen.rainmusic.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.glass.GlassMaterial
import com.xingsen.rainmusic.ui.glass.LiquidGlass
import com.xingsen.rainmusic.ui.glass.rememberGlassPressState
import com.xingsen.rainmusic.ui.player.LocalPlayerMorph
import com.xingsen.rainmusic.ui.theme.LocalGlass
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind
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
    modifier: Modifier = Modifier
) {
    val queueState = controller.queue.collectAsStateWithLifecycle()
    // 只订阅"当前曲目"这一层：`queue` 在播放中每 500ms 会因 positionMs 更新一次，
    // 直接读整份快照会让这条玻璃条每 500ms 重组一遍（连带玻璃的整条离屏链一起重跑）。
    // 迷你条只关心"放的是哪首"，位置变化与它无关。
    val songState = remember { derivedStateOf { queueState.value.currentSong() } }
    val song: Song? = songState.value
    // 出声状态单独一路：它在暂停 / 播放时才变，不带位置
    val playingState = remember { derivedStateOf { queueState.value.isPlaying } }
    val playing = playingState.value
    if (song == null) return

    // 容器形变（§5 / §23.12）：点击时把**封面此刻在 root 坐标系里的矩形**交给形变层，
    // 由它在 overlay 里用同一张图飞到主播放页封面的位置。
    // 实测而不是按布局常量算：迷你条的位置受导航栏 inset、底栏间距、屏幕尺寸共同影响。
    val morph = LocalPlayerMorph.current
    val reduceMotion = LocalReduceMotion.current
    var coverBounds by remember { mutableStateOf(Rect.Zero) }
    // 在组合期取一次：`songCoverUri` 是 @Composable（要读 LocalSongCovers），
    // 点击回调与封面本身必须用**同一个** uri，否则形变层会去解码另一个源
    val coverUri = songCoverUri(song)

    // 整条按压：液态弹簧 + 缩放 0.94（三处玻璃统一值）。
    // 之前这里是裸 `clickable`——点了有反应，但没有任何按下反馈，
    // 与主播放页的 pressScale 手感对不上（§10 的缺口）。
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = Motion.liquidSpring(),
        label = "miniPress"
    )
    // 玻璃的按压叠加层（矩阵层 + 手指处光晕）：跟着这条迷你条的点击源走
    val pressState = rememberGlassPressState(interaction)
    // 投影色：沿用玻璃 token（浅色带紫、深色纯黑），与旧实现一致
    val glass = LocalGlass.current

    LiquidGlass(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = Space.gutter,
                end = Space.gutter,
                bottom = Size.bottomBarMargin
            )
            // 缩放挂在 padding **之内**：只缩玻璃卡片本身，不缩外面那圈透明留白
            .graphicsLayer {
                val s = 1f - 0.06f * press
                scaleX = s
                scaleY = s
            }
            // 投影：引擎的配方在短边 < 64dp 时不出投影（与 mochi 一致），
            // 这里保留应用自己的投影，迷你条与内容之间才有明确的浮起关系
            .shadow(
                elevation = Elevation.panel,
                shape = RoundedCornerShape(Radius.card),
                clip = false,
                // ambient 比 spot 淡一半：环境光从四周来、方向光只在上方，两者同值会显得"发肿"
                ambientColor = glass.shadow.copy(alpha = glass.shadow.alpha * 0.5f),
                spotColor = glass.shadow
            )
            .clickable(
                interactionSource = interaction,
                // 去涟漪：实心色块压在磨砂玻璃上会显脏
                indication = null,
                onClick = {
                    // 先起形变再导航：导航会立刻把详情页换掉，晚一步就量不到起点了。
                    // 减动效时不走形变（规格稿 §23.12「减动效」：全部瞬时到位）。
                    if (!reduceMotion && coverBounds != Rect.Zero) {
                        morph.start(coverBounds, coverUri)
                    }
                    onOpenPlayer()
                }
            ),
        // 材质：mochi 的标准玻璃（超圆连续圆角 + 模糊金字塔 + 面色矩阵 + 边缘渗色）
        material = GlassMaterial(adaptive = false),
        // 真折射背景源：从 AppScaffold 的 local 拿整页内容
        backdrop = LocalLayerBackdrop.current,
        // 迷你条只有 62dp，落在 mochi 配方 `h <= 64` 的弱分支（无渗色 / 无投影、
        // 模糊几乎为零）——这就是"迷你条有效果但很轻微"的直接原因。
        // 按 88dp 选完整配方，折射、渗色、投影、高光全部拉满。
        recipeSide = 88.dp,
        // 迷你条是 62dp 的卡片（不是胶囊）：圆角 20dp
        cornerRadius = Radius.card,
        // 按下：矩阵层 + 手指处的光晕（跟着手指走）
        press = pressState
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverImage(
                uri = coverUri,
                kind = CoverKind.SONG,
                contentDescription = null,
                modifier = Modifier
                    .size(Size.songCover)
                    .onGloballyPositioned { coverBounds = it.boundsInRoot() }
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
            IconButton(
                onClick = { controller.togglePlayPause() },
                // 父容器已经在缩（0.94），这里再取 0.96 乘出来约 0.90——
                // 直接写 0.90 会得到 0.85，视觉上"按塌了"
                modifier = Modifier.pressScale(pressedScale = 0.96f, spec = Motion.liquidSpring())
            ) {
                // 旋转交叉淡入，与主播放页共用同一个组件（两处手感必须一致）
                PlayPauseIcon(isPlaying = playing)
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