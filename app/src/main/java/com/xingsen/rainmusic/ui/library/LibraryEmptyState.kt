package com.xingsen.rainmusic.ui.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.EmptyState

/**
 * 歌曲 / 专辑 / 艺术家三个 Tab 共用的空态。
 *
 * 空库有两种原因，必须分开说：
 * - 来源开着但扫不到东西 → 提示权限与设备上的音频文件（旧文案，仍然成立）；
 * - 来源被用户全部关掉 → 权限没问题，是配置的问题。这时候还提示"请确认已授予媒体权限"
 *   会把人往错方向带：去权限页翻半天，什么也翻不出来。
 *
 * [hasSource] 由 `MediaSourceConfig.hasAnySource` 传入。
 */
@Composable
fun LibraryEmptyState(
    hasSource: Boolean,
    onOpenMediaSource: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (hasSource) {
        EmptyState(
            message = stringResource(R.string.no_local_music),
            hint = stringResource(R.string.no_local_music_hint),
            modifier = modifier
        )
    } else {
        EmptyState(
            message = stringResource(R.string.media_source_no_source),
            hint = stringResource(R.string.media_source_no_source_hint),
            modifier = modifier,
            // 搜不到的放大镜放这儿不合适：这里缺的不是搜索结果，是来源配置
            icon = AppIcons.folder,
            action = {
                // 主色实心按钮：这是空屏上唯一可做的事，tonal 底色与页面底色太接近，
                // 在浅色主题下几乎看不出边界
                Button(
                    onClick = onOpenMediaSource,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.media_source_open_settings),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        )
    }
}
