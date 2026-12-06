package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.LocalGlass
import com.xingsen.rainmusic.ui.theme.Radius

/**
 * 统一的下拉弹层容器。
 *
 * 改造前全项目有 6 处 `ModalBottomSheet(...)`，每处都抄一遍
 * `containerColor = background` + `shape = RoundedCornerShape(Radius.sheet)`：
 * 抄错一处，弹层就与其它弹层不是同一个东西（这正是"同类弹层各有各的底色"的来源）。
 *
 * 两条固定约定：
 * - **底色用页面底部色**而不是白色。内部的白色卡片才能"浮在弹层上"；
 *   若弹层也是白，卡片只能靠 0.5dp 描边辨认，就是典型的卡中卡。
 * - **遮罩取玻璃 token**：浅色 18% / 深色 32%。M3 默认固定 32% 黑，
 *   在浅色主题下压得太狠，弹层还没看清背景先被压懵了。
 *
 * 拖拽把手保留 M3 默认：它自带 `onSurfaceVariant` 取色，深浅主题都可见，
 * 自绘一根反而要在两套主题里各调一次。
 *
 * 底部安全区在这里统一处理，不放给调用方：`ModalBottomSheet` 不会替内容让开
 * 导航条，各调用处各写一遍的结果就是长列表的最后一项顶到屏幕物理边缘
 * （实测「更多操作」的「永久删除」贴死底部）。包一层 `Box` 而不是改 `Column`，
 * 是为了不打断调用方自己的 `verticalScroll` / `LazyColumn` 结构。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet),
        scrimColor = LocalGlass.current.scrim,
        tonalElevation = 0.dp,
        content = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 12dp 兜底：无导航条的机型上仍需要一点呼吸，否则内容像被切断
                        .padding(bottom = 12.dp)
                ) {
                    content()
                }
            }
        }
    )
}
