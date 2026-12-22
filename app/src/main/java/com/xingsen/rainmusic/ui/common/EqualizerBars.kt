package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.LocalEffectLevel
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion

/**
 * 三根跳动的音量柱——"这一首正在放"的状态指示。
 *
 * 为什么不是只把标题染成主色：色块在长列表里扫读效率很低，用户得逐行比对颜色才能
 * 找到正在响的那一首；运动的形状是余光就能捕捉的。
 *
 * 相位刻意错开（每根条时长递增 90ms、反向播放）：同相同频会像"整体呼吸"，
 * 分不出是音乐还是加载中。
 *
 * **暂停时必须停**（[active] = false）：暂停了还在跳，"正在播放"这个语义就是假的——
 * 用户会以为没暂停成功。停下来的形态保留静止三条，位置指示还在。
 *
 * **减动效时也必须停**：无限动画在系统动画缩放为 0 时不会停，
 * 会一直占着一帧一帧的重绘，是实打实的耗电与掉帧来源。
 */
@Composable
fun EqualizerBars(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    barWidth: Dp = 2.5.dp,
    height: Dp = 13.dp,
    /** 是否真的在出声。false → 静止三条（暂停 / 减动效） */
    active: Boolean = true
) {
    val reduceMotion = LocalReduceMotion.current
    // 跳动条是无限动画（低档位最该关的东西）：动画档位在"较少"及以下时画静止三条。
    // 与 reduceMotion 分开判：较少档仍保留过渡动画，只是不要这类持续重绘的装饰。
    val decorative = LocalEffectLevel.current.decorative

    // T-RND-01（§9.3 第 3 条）：跳动条是无限动画，若直接画在整页 backdrop 的录制子树里，
    // 每帧都会让整页那层离屏重新失效（整页重录 + 全屏纹理上传）。
    // 挂一个自己的 graphicsLayer 把动画隔离在独立的小图层里：整页录制层只看到这张
    // 小图层「纹理变了」，不再每帧重画整棵子树。外观与动画参数一个不改。
    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer(),
        horizontalArrangement = Arrangement.spacedBy(barWidth * 0.8f),
        verticalAlignment = Alignment.Bottom
    ) {
        if (reduceMotion || !decorative || !active) {
            // 静止态：中间高两边低，仍然读得出"这是播放指示"
            listOf(0.55f, 1f, 0.7f).forEach { fraction ->
                Bar(fraction = fraction, color = color, barWidth = barWidth)
            }
        } else {
            val transition = rememberInfiniteTransition(label = "equalizer")
            repeat(3) { index ->
                val fraction by transition.animateFloat(
                    initialValue = 0.3f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(
                            durationMillis = 520,
                            easing = Motion.Curve.emphasized
                        ),
                        repeatMode = RepeatMode.Reverse,
                        // 关键：三根必须错相位。只靠"周期递增 90ms"错开，实测四帧连续截图里
                        // 三条几乎等高、看不出在跳（周期差太小，相对相位几乎不变）。
                        // FastForward 让第 2、3 根一开始就"已经播了"175 / 350ms，稳定错开。
                        initialStartOffset = StartOffset(
                            offsetMillis = index * 175,
                            offsetType = StartOffsetType.FastForward
                        )
                    ),
                    label = "bar$index"
                )
                Bar(fraction = fraction, color = color, barWidth = barWidth)
            }
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color, barWidth: Dp) {
    Box(
        modifier = Modifier
            .width(barWidth)
            // fillMaxHeight(fraction) 配合 Row 的 Bottom 对齐：柱子从底边往上长
            .fillMaxHeight(fraction.coerceIn(0.12f, 1f))
            .clip(RoundedCornerShape(barWidth))
            .background(color)
    )
}
