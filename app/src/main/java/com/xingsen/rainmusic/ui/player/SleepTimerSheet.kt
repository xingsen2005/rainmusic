package com.xingsen.rainmusic.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.common.AppButton
import com.xingsen.rainmusic.ui.common.AppButtonVariant
import com.xingsen.rainmusic.ui.common.WheelPicker
import com.xingsen.rainmusic.ui.common.WheelPickerGroup
import com.xingsen.rainmusic.ui.common.sheetContentInset

/*
 * 定时停止弹窗：时 / 分 / 秒三筒滚轮 + 开始计时。
 *
 * 滚轮本体复刻「动效与界面标准」的 MochiWheelPicker（见 ui/common/WheelPicker.kt）：
 * 圆柱投影、惯性吸附、橡皮筋、逐格轻震。单位按 iOS 的做法固定在选中行右边（00 时 30 分 00 秒），
 * 三列共用一条选中胶囊。
 *
 * 上一版是「−/+」步进按钮——从 0 分调到 45 分要点 45 次，属实不能用。
 * 再上一版是自己用 verticalScroll 画的滚筒：没有惯性、没有吸附、越滚越飘。
 */

/**
 * 定时停止弹窗：时/分/秒三筒滚轮 + 开始计时。
 */
@Composable
fun SleepTimerSheet(
    timer: SleepTimerController,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var hours by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(30) }
    var seconds by remember { mutableIntStateOf(0) }
    val remaining by timer.remainingMs.collectAsState(initial = 0L)
    val active by timer.active.collectAsState(initial = false)

    val hourValues = remember { (0..12).map { "%02d".format(it) } }
    val minuteValues = remember { (0..59).map { "%02d".format(it) } }

    // 左右边跟面板顶栏按钮的外沿对齐（悬浮面板的同心内缩）
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = sheetContentInset(), vertical = 8.dp)
    ) {
        if (active) {
            Text(
                stringResource(R.string.sleep_remaining, remaining / 60000, (remaining / 1000) % 60),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            AppButton(
                text = stringResource(R.string.sleep_cancel),
                variant = AppButtonVariant.Outlined,
                fillWidth = true,
                onClick = { timer.cancel() }
            )
        } else {
            WheelPickerGroup(Modifier.fillMaxWidth()) {
                WheelPicker(
                    items = hourValues,
                    selectedIndex = hours,
                    onSelectedIndexChange = { hours = it },
                    label = stringResource(R.string.time_hour)
                )
                // 分、秒循环滚：59 → 0 是往下一格，不是倒着转一圈
                WheelPicker(
                    items = minuteValues,
                    selectedIndex = minutes,
                    onSelectedIndexChange = { minutes = it },
                    cyclic = true,
                    label = stringResource(R.string.time_minute)
                )
                WheelPicker(
                    items = minuteValues,
                    selectedIndex = seconds,
                    onSelectedIndexChange = { seconds = it },
                    cyclic = true,
                    label = stringResource(R.string.time_second)
                )
            }

            val totalMs = (hours * 3600L + minutes * 60L + seconds) * 1000L
            AppButton(
                text = stringResource(R.string.action_confirm),
                variant = AppButtonVariant.Primary,
                fillWidth = true,
                enabled = totalMs > 0L,
                onClick = { timer.schedule(totalMs, onTimeUp = onDismiss) },
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}
