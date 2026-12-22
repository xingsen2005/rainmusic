package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 自带滚动状态并上报 [ScrollSignal] 的 LazyColumn。
 *
 * 设置页、详情页、统计页等有底栏胶囊浮在内容之上的页面，滚动时底栏玻璃需要走"运动档"
 * （低分辨率渲染），来源就是 [TrackScroll] 写入的全局信号。
 * 这些页面原先没有挂 TrackScroll，滚动时底栏始终满分辨率渲染。
 *
 * 与页面自己 `rememberLazyListState()` 再 `TrackScroll` 完全等价，只是收进一处，
 * 也方便在 HorizontalPager 的 page lambda 里使用（不能直接返回 LazyColumn 的 Scope 扩展）。
 */
@Composable
fun TrackedLazyColumn(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    content: LazyListScope.() -> Unit
) {
    val state = rememberLazyListState()
    TrackScroll(state)
    LazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        content = content
    )
}

