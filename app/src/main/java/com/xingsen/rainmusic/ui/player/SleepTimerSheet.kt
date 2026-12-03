package com.xingsen.rainmusic.ui.player

import com.xingsen.rainmusic.R
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.playback.SleepTimerController
import androidx.compose.runtime.collectAsState

/** 定时停止弹窗：时/分/秒选择 + 确认/取消（原型为滚轮，此处用 +/- 步进保证可用性） */
@Composable
fun SleepTimerSheet(
    timer: SleepTimerController,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var hours by remember { mutableStateOf(0) }
    var minutes by remember { mutableStateOf(30) }
    var seconds by remember { mutableStateOf(0) }
    val remaining by timer.remainingMs.collectAsState(initial = 0L)
    val active by timer.active.collectAsState(initial = false)

    Column(modifier = modifier.fillMaxWidth().padding(20.dp)) {
        if (active) {
            Text(
                stringResource(R.string.sleep_remaining, remaining / 60000, (remaining / 1000) % 60),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            OutlinedButton(onClick = { timer.cancel() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.sleep_cancel))
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TimePicker(stringResource(R.string.time_hour), hours, 0..12) { hours = it }
                TimePicker(stringResource(R.string.time_minute), minutes, 0..59) { minutes = it }
                TimePicker(stringResource(R.string.time_second), seconds, 0..59) { seconds = it }
            }
            Button(
                onClick = {
                    val ms = (hours * 3600L + minutes * 60L + seconds) * 1000L
                    timer.schedule(ms, onTimeUp = onDismiss)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.action_confirm)) }
        }
    }
}

@Composable
private fun TimePicker(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton("−") { onChange((value - 1).coerceIn(range)) }
            Text("$value", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 12.dp))
            StepButton("+") { onChange((value + 1).coerceIn(range)) }
        }
    }
}

/** 圆形步进按钮：避免 OutlinedButton 默认内边距把「−/+」挤掉 */
@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}