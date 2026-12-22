package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 统一的下拉弹层容器。
 *
 * 改造前全项目有 6 处 `ModalBottomSheet(...)`，每处都抄一遍
 * `containerColor = background` + `shape = RoundedCornerShape(Radius.sheet)`：
 * 抄错一处，弹层就与其它弹层不是同一个东西（这正是"同类弹层各有各的底色"的来源）。
 *
 * 现在容器本体是 [AppSheet]（`Dialog` + 自绘遮罩 + 玻璃本体）。换掉 M3 的原因只有一个：
 * `ModalBottomSheet` 是独立窗口，遮罩是窗口 dim —— **瞬时出现、没有进度、没有回调**，
 * "遮罩先到、本体后压上来"这套时序在它上面做不出来；本体也只能是纯色，
 * 四层光学件（面渐变 / 亮线 / 高光 / 散射投影）画不上去。
 *
 * 三条固定约定（与改造前一致）：
 * - **本体是玻璃而不是页面底色**：内部白色卡片才能"浮在弹层上"。
 * - **遮罩取玻璃 token**：浅色 18% / 深色 32%。M3 默认固定 32% 黑，
 *   在浅色主题下压得太狠，弹层还没看清背景先被压懵了。
 * - **底部安全区在这里统一处理**，不放给调用方：各调用处各写一遍的结果就是
 *   长列表的最后一项顶到屏幕物理边缘（实测「更多操作」的「永久删除」贴死底部）。
 *
 * 关闭时序由 [AppSheet] 统一保证：`onDismissRequest` 在退场动画跑完之后才回调，
 * 调用方不必再写 `sheetState.hide()` 那一套（改造前每个宿主都要抄一遍，
 * 漏抄就是"进有动画、关没有"）。
 *
 * @param sheetState 需要"程序化关闭"时传：`scope.launch { sheetState.hide(); onDismiss() }`。
 *   不传也行——点遮罩 / 返回键 / 内部调 `onDismissRequest` 都有完整退场动画。
 * @param floating 悬浮面板形态（四角圆角与屏幕同心、离边 8dp、顶栏按钮按圆角内缩）。
 *   见 [AppSheet]。
 */
@Composable
fun GlassSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: AppSheetState = rememberAppSheetState(),
    floating: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    AppSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        state = sheetState,
        floating = floating,
        content = content
    )
}
