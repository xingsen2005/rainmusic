package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.LocalGlass
import com.xingsen.rainmusic.ui.theme.Radius

/**
 * 统一的确认对话框。
 *
 * 用的是 M3 `AlertDialog` 而不是 [GlassSurface] 自绘：确认框有固定语义结构
 * （标题 / 正文 / 两个按钮的位置与间距），M3 这套已经排好了；自绘一遍只是把同样的
 * 数值再抄一次，还容易在长文本换行、按钮溢出这些边界上翻车。
 *
 * 统一的是**容器的三个外观参数**：
 * - 圆角 `Radius.card`（20dp），与卡片、浮层同一族；
 * - 面色取玻璃面上端色：浅色纯白、深色带紫近黑，不再是 M3 那层中性灰；
 * - 正文色 `onSurfaceVariant`：标题用 `onSurface`（M3 默认即 `onSurface`）。
 *
 * 遮罩无法配置（M3 `Dialog` 内部写死），与自绘浮层的 18% 不同——这是已知差异，
 * 记录在此，不为了统一而把确认框也改成自绘。
 */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    tonalElevation: Dp = Elevation.flat,
    containerColor: Color = LocalGlass.current.face
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        title = title,
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        shape = RoundedCornerShape(Radius.card),
        containerColor = containerColor,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = tonalElevation
    )
}

/** 需要自定义内容（如输入框、色盘）时用这个壳，外观与 [GlassDialog] 一致 */
@Composable
fun GlassDialogContent(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = RoundedCornerShape(Radius.card),
        containerColor = LocalGlass.current.face,
        tonalElevation = Elevation.flat,
        // 只留一个空的确认槽，内容全部由调用方给
        confirmButton = {},
        text = { androidx.compose.foundation.layout.Column(content = content) }
    )
}
