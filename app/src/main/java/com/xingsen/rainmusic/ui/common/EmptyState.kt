package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.AppIcons

/**
 * 统一空态：图形 + 主文案 + 可选的引导文案（原型中"没有搜索结果"等）。
 *
 * [topAligned] 用于搜索页：键盘弹出后可用高度只剩一半，若仍按剩余空间居中，
 * 图形会被推到键盘正上方、引导文案被键盘盖住。贴顶排布则始终可见。
 */
@Composable
fun EmptyState(
    message: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    action: (@Composable () -> Unit)? = null,
    topAligned: Boolean = false,
    icon: ImageVector = AppIcons.emptySearch
) {
    Column(
        modifier = modifier
            .then(
                if (topAligned) Modifier.fillMaxWidth().padding(top = 72.dp)
                else Modifier.fillMaxSize()
            )
            .padding(horizontal = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (topAligned) Arrangement.Top else Arrangement.Center
    ) {
        // 80dp 的线性图形：小图标撑不起空屏，会让页面显得"没做完"
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 20.dp)
        )
        if (hint != null) {
            Text(
                text = hint,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        // 有明确出路时给个按钮：空屏上只写"请去设置里打开"等于让用户自己找路
        if (action != null) {
            Column(modifier = Modifier.padding(top = 20.dp)) { action() }
        }
    }
}
