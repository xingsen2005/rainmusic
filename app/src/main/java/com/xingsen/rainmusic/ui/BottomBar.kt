package com.xingsen.rainmusic.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingsen.rainmusic.data.NavTab
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.common.pressScale
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import dev.chrisbanes.haze.HazeState
import com.xingsen.rainmusic.ui.theme.Elevation

/**
 * 底部导航：毛玻璃胶囊，项目数可变（1~9），选中项主色。
 *
 * 与固定 5 项版本的区别：
 * 1. Tab 列表来自 [com.xingsen.rainmusic.data.NavConfig]，用户可增删与排序；
 * 2. 超过 5 项时自动切紧凑档：图标 24→20dp、字号降到 10sp、去掉 48dp 最小触控宽度。
 *    9 项在 411dp 屏上每项约 42dp，`widthIn(min = 48.dp)` 会把整行撑出屏幕，
 *    必须让 weight 自己决定宽度；
 * 3. 颜色仍用 animateColorAsState 过渡，切 Tab 时不生硬跳变。
 */
@Composable
fun BottomBar(
    tabs: List<NavTab>,
    current: NavTab,
    onTabSelected: (NavTab) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null
) {
    // 三档尺寸：Tab 越多每格越窄，图标同步收一档。
    // 360dp 屏上 9 项每格只有 36dp，4 字中文标签无论怎么缩字号都放不下，
    // 所以超过 5 项时改为 Material NavigationBar 的常规做法——只有选中项显示文字，
    // 未选中项保留同高透明文字（占位，避免切换时图标上下跳动）。
    val iconSize = when {
        tabs.size <= 5 -> Size.iconNormal
        tabs.size <= 7 -> 20.dp
        else -> 20.dp
    }
    val labelStyle = when {
        tabs.size <= 5 -> MaterialTheme.typography.labelSmall
        else -> MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
    }
    val alwaysShowLabel = tabs.size <= 5

    FloatingSurface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = Space.gutter,
                end = Space.gutter,
                bottom = Size.bottomBarMargin
            ),
        shape = RoundedCornerShape(Radius.pill),
        hazeState = hazeState,
        shadow = Elevation.panel
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(Size.bottomBarHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            tabs.forEach { tab ->
                val selected = tab == current
                val color by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    // 默认 spring 在底栏这种高频点击处收尾偏黏，跟主题的强调曲线不一致
                    animationSpec = Motion.standard(),
                    label = "tabColor"
                )
                val interaction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        // 项目少时保证无障碍最小触控宽度；项目多时宽度由 weight 决定
                        .then(
                            if (tabs.size <= 5) Modifier.widthIn(min = 48.dp) else Modifier
                        )
                        .fillMaxHeight()
                        // Tab 比整行卡片小，缩放幅度取 0.94 才有"按下去"的读数；
                        // 0.98 在 48dp 的格子里几乎看不出来
                        .pressScale(pressedScale = 0.94f)
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) { onTabSelected(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (selected) tab.iconOn else tab.icon,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(iconSize)
                    )
                    Spacer(Modifier.height(if (alwaysShowLabel) 3.dp else 2.dp))
                    Text(
                        text = stringResource(tab.labelRes),
                        // 未选中且项目多时用透明色而不是不渲染：保留行高，图标不会上下跳
                        color = if (alwaysShowLabel || selected) color else Color.Transparent,
                        style = labelStyle,
                        maxLines = 1,
                        softWrap = false,
                        // 选中项的 4 字标签在 36dp 格子里仍会略宽，按格子测量会把最后一字裁掉。
                        // unbounded 让文字用自身理想宽度测量、向两侧轻微溢出（Column 不裁剪）。
                        modifier = Modifier.wrapContentWidth(unbounded = true),
                        overflow = TextOverflow.Visible
                    )
                }
            }
        }
    }
}
