package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Size

/**
 * 播放 / 暂停图标：旋转交叉淡入，而不是直接换图。
 *
 * 规格（motion-design.md §23.9 方案 A）：
 * - 出场那个：转 90°（暂停是 −90°）并淡出，180ms；
 * - 入场那个：从 ±90° 转回 0° 并淡入，180ms，**晚 60ms 起步**；
 * - 两个图标叠在同一个 Box 里，靠旋转 + 透明度交接，中间不留空帧。
 *
 * 为什么不用方案 B（三角形真形变成两条竖条）：那要手工建模路径，成本与调试量高一个量级，
 * 而这个尺寸（24dp）下"旋转交叉淡入"已经读不出是换图了。等观感真觉得不够再说。
 *
 * 迷你播放条与主播放页**共用这一个组件**——两处手感不一致是最容易被察觉的粗糙。
 *
 * @param contentDescription 无障碍描述。只有**当前可见**的那个图标会拿到它，
 *   否则 TalkBack 会把隐藏的那个也念一遍。
 */
@Composable
fun PlayPauseIcon(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = Size.iconNormal
) {
    // transitionSpec 的 lambda 不是 @Composable 上下文，spec 必须在组合期算好
    val quickSpec: FiniteAnimationSpec<Float> = Motion.scaled(180)
    val delayedSpec: FiniteAnimationSpec<Float> = Motion.scaled(180, delayMillis = 60)
    val playDesc = stringResource(R.string.action_play)
    val pauseDesc = stringResource(R.string.action_pause)

    val transition: Transition<Boolean> = updateTransition(isPlaying, label = "playPause")
    // 播放图标在"暂停"时是入场的那个 → 目标为 false 时加延迟；暂停图标反之
    val playRotation by transition.animateFloat(
        transitionSpec = { if (targetState) quickSpec else delayedSpec },
        label = "playRotation"
    ) { playing -> if (playing) 90f else 0f }
    val playAlpha by transition.animateFloat(
        transitionSpec = { if (targetState) quickSpec else delayedSpec },
        label = "playAlpha"
    ) { playing -> if (playing) 0f else 1f }
    val pauseRotation by transition.animateFloat(
        transitionSpec = { if (targetState) delayedSpec else quickSpec },
        label = "pauseRotation"
    ) { playing -> if (playing) 0f else -90f }
    val pauseAlpha by transition.animateFloat(
        transitionSpec = { if (targetState) delayedSpec else quickSpec },
        label = "pauseAlpha"
    ) { playing -> if (playing) 1f else 0f }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = AppIcons.play,
            contentDescription = if (isPlaying) null else playDesc,
            tint = tint,
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    rotationZ = playRotation
                    alpha = playAlpha
                }
        )
        Icon(
            imageVector = AppIcons.pause,
            contentDescription = if (isPlaying) pauseDesc else null,
            tint = tint,
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    rotationZ = pauseRotation
                    alpha = pauseAlpha
                }
        )
    }
}
