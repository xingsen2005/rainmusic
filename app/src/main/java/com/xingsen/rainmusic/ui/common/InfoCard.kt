package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.ui.theme.Elevation

/**
 * 内容区块标题。用于统计页这类"一页多块"的页面：
 * 块与块之间靠标题 + 卡片间距区分，而不是再加一层嵌套卡片。
 */
@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = Space.gutter, end = Space.gutter, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 通用内容卡片（与设置页 UiCard 同视觉，但不依赖 settings 包）。
 *
 * 做成通用件的原因：统计页、流派页、隐藏页都要同一种白卡片，
 * 直接把 settings 里的 internal UiCard 拿来用会让 library 反向依赖 settings。
 */
@Composable
fun InfoCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    FloatingSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Space.gutter, vertical = 3.dp),
        shape = RoundedCornerShape(Radius.card),
        shadow = Elevation.card
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}
