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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import dev.chrisbanes.haze.HazeState

/**
 * 底部导航：毛玻璃胶囊，5 项等分，选中项主色 #0A59F7。
 *
 * 相比上一版的三处调整：
 * 1. 高度 57 → 60dp、圆角 40dp（真胶囊），左右 16dp、底部 8dp 外边距，
 *    配合 [FloatingSurface] 的毛玻璃，视觉上是"浮"在内容之上的独立控件；
 * 2. 选中态换实心图标 + 主色文字，未选中用线性图标 + 60% 文字色，
 *    颜色用 animateColorAsState 过渡，切 Tab 时不再生硬跳变；
 * 3. `widthIn(min = 48.dp)` 保证每项触控宽度不低于无障碍下限（411dp 屏上每项约 76dp）。
 */
@Composable
fun BottomBar(
    current: AppScreen,
    onTabSelected: (AppScreen) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null
) {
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
        shadow = 12.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(Size.bottomBarHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            AppScreen.tabs().forEach { tab ->
                val selected = tab == current
                val color by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "tabColor"
                )
                val interaction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(min = 48.dp)
                        .fillMaxHeight()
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
                        modifier = Modifier.size(Size.iconNormal)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = stringResource(tab.labelRes),
                        color = color,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Visible
                    )
                }
            }
        }
    }
}
