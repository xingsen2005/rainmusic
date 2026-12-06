package com.xingsen.rainmusic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.data.NavTab
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.LocalHazeState
import com.xingsen.rainmusic.ui.common.MiniPlayer
import com.xingsen.rainmusic.ui.theme.Size
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/**
 * 应用骨架：内容区 + 底部导航（主 Tab）/ 迷你播放器（库详情页）/ 无底栏（设置子页）。
 *
 * 布局要点（与原型对齐）：
 * - 内容铺满全屏并在底部**不做** padding，而是通过 [LocalBottomInset] 把"该让出多少"
 *   告诉列表页，由列表页自己作为 LazyColumn 的 contentPadding。这样滚动中的内容会钻到
 *   胶囊背后，被 [hazeSource] 采集后糊成毛玻璃；若在此处直接加 padding，胶囊背后永远
 *   只有纯色背景，模糊就失去意义了。
 * - 底部胶囊与迷你播放器是浮在内容之上的，用 align(BottomCenter) 定位。
 */
@Composable
fun AppScaffold(
    tabs: List<NavTab>,
    currentTab: NavTab,
    onTabSelected: (NavTab) -> Unit,
    modifier: Modifier = Modifier,
    showMiniPlayer: Boolean = false,
    showBottomBar: Boolean = true,
    controller: PlaybackController? = null,
    onOpenPlayer: () -> Unit = {},
    content: @Composable () -> Unit
) {
    val hazeState = remember { HazeState() }
    val hasBottomPanel = showMiniPlayer || showBottomBar

    Box(
        modifier = modifier
            .fillMaxSize()
            // 页面底色由 Compose 自己画：窗口背景是静态色（themes.xml），
            // 不铺这一层的话深色模式下会露出浅色窗口底，白字叠白底。
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
        ) {
            CompositionLocalProvider(
                LocalBottomInset provides if (hasBottomPanel) Size.bottomBarInset else 0.dp,
                LocalHazeState provides hazeState
            ) {
                content()
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            when {
                showMiniPlayer && controller != null ->
                    MiniPlayer(
                        controller = controller,
                        onOpenPlayer = onOpenPlayer,
                        hazeState = hazeState
                    )

                showBottomBar ->
                    BottomBar(
                        tabs = tabs,
                        current = currentTab,
                        onTabSelected = onTabSelected,
                        hazeState = hazeState
                    )

                else -> Unit
            }
        }
    }
}
