package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.LocalAppliedDark
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Radius

/**
 * 全项目唯一的按钮规格。
 *
 * 改造前有 5 套并存：裸 M3 `Button`（40dp）、`Size.buttonHeight`（40dp）、
 * `Size.toolRowHeight`（48dp）、`MediaSourceSettingsScreen` 的私有 `ActionButton`（**52dp** + 16sp）、
 * 以及 11 处无最小高度的裸 `TextButton`。同屏 40 vs 52 差 30%，这就是用户说的
 * "定时停止里的按钮和媒体来源页的按钮大小不一致"。
 *
 * 规格（motion-design.md §23.5）：
 * - 视觉高度：小 36dp / 中 44dp；
 * - 圆角 [Radius.button]（20dp）；
 * - 字号：小 `labelLarge`、中 `titleMedium`（`labelLarge` 在 44dp 里显得空）；
 * - 按下：**按住滑动**——放大到 1.08、朝手指方向偏一点并略微拉长、从手指处亮起高光，
 *   松手带一点回弹（见 [rememberButtonPress]）。这套手感与参数抄自「动效与界面标准」
 *   mochi-compose 的 `MochiButton`，改造前的"缩到 0.96"只有压扁、没有跟手。
 *
 * **触控区是 48dp，不是 44dp**：`minimumInteractiveComponentSize()` 把点击区撑到平台下限，
 * 而绘制仍发生在 44dp 内。代价是布局占位 48dp——按钮通常独占一行，这 4dp 换触控准确度值得。
 *
 * **不用 M3 的 ripple**：按钮大量出现在玻璃卡/弹层上，涟漪是实心色块，压在磨砂玻璃上会显脏。
 * 改成"整体放大 + 跟手形变 + 手指处高光 + 8% 的 onSurface 压层"，
 * 与 `AppSwitch`、返回键的按压语言保持一致。
 */
enum class AppButtonVariant {
    /** 主操作：实心主色 */
    Primary,

    /** 次操作：浅灰底（`secondaryContainer`），主色文字 */
    Secondary,

    /** 描边：透明底 + 1dp 描边 */
    Outlined,

    /** 纯文字：无底无描边 */
    Text,

    /** 破坏性操作：实心 error 色 */
    Danger
}

enum class AppButtonSize { Small, Medium }

@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: AppButtonVariant = AppButtonVariant.Primary,
    size: AppButtonSize = AppButtonSize.Medium,
    enabled: Boolean = true,
    /** 少数位置需要"撑满一行"（弹层底部的主按钮），省得每个调用点写一遍 */
    fillWidth: Boolean = false,
    /** 文字前的图标（装饰性，不单独朗读）；"播放全部 / 随机播放"这类语义按钮用 */
    leadingIcon: ImageVector? = null
) {
    val scheme = MaterialTheme.colorScheme
    val height: Dp = if (size == AppButtonSize.Small) 36.dp else 44.dp
    val horizontalPadding: Dp = if (size == AppButtonSize.Small) 14.dp else 18.dp
    val textStyle = if (size == AppButtonSize.Small) {
        MaterialTheme.typography.labelLarge
    } else {
        MaterialTheme.typography.titleMedium
    }

    val container = when (variant) {
        AppButtonVariant.Primary -> scheme.primary
        AppButtonVariant.Secondary -> scheme.secondaryContainer
        AppButtonVariant.Danger -> scheme.error
        AppButtonVariant.Outlined, AppButtonVariant.Text -> Color.Transparent
    }
    val contentColor = when (variant) {
        AppButtonVariant.Primary -> scheme.onPrimary
        AppButtonVariant.Secondary -> scheme.onSecondaryContainer
        AppButtonVariant.Danger -> scheme.onError
        AppButtonVariant.Outlined, AppButtonVariant.Text -> scheme.primary
    }
    val shape = RoundedCornerShape(Radius.button)

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    // 按住滑动：放大 / 跟手 / 指尖高光，参数见 ButtonPressSpec。
    // 减动效时整套关掉（不进弹簧循环），只保留静态的"按下叠 8% 压层"
    val reduceMotion = LocalReduceMotion.current
    val press = rememberButtonPress(pressed = pressed && enabled, enabled = enabled && !reduceMotion)
    val glowColor = ButtonPressSpec.glowColor(LocalAppliedDark.current)

    Box(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .height(height)
            // 顺序要紧：先定视觉高度，再撑触控区（点击落在 48dp 上），最后才画 44dp 的底
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            // 形变必须排在 clip 之前：放大与跟手偏移要能画到按钮原尺寸之外，先裁再放大就会在边缘被切掉。
            // 这里只旁听触点、不消费事件，滚动与点击仍归外层
            .buttonPress(press, enabled = enabled && !reduceMotion)
            .clip(shape)
            .background(container)
            .then(
                if (variant == AppButtonVariant.Outlined) {
                    Modifier.border(1.dp, scheme.outlineVariant, shape)
                } else {
                    Modifier
                }
            )
            // 高光 + 压层都画在底色之上、文字之下；排在 clip 之后，光被圆角裁住、不会漏到按钮外面。
            // 两个浓度都在这里读（绘制阶段读 state 不会触发重组），拖手指时一帧都不会重组
            .drawBehind {
                val k = if (reduceMotion) {
                    if (pressed && enabled) 1f else 0f
                } else {
                    press.pressAmount
                }
                if (k > 0.01f) drawRect(contentColor.copy(alpha = 0.08f * k))
                drawButtonPressGlow(press, glowColor)
            }
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(20.dp)
                        .padding(end = 6.dp)
                )
            }
            Text(
                text = text,
                style = textStyle,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
