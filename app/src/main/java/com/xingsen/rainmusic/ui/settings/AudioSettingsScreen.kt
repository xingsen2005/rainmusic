package com.xingsen.rainmusic.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.AudioCapabilities
import com.xingsen.rainmusic.data.AudioConfig
import com.xingsen.rainmusic.data.AudioOutputFormat
import com.xingsen.rainmusic.data.AudioSampleRate
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * 音频设置（原型：单张卡片 6 个条目）。
 *
 * 采样率选项不是写死的清单：先用 [AudioCapabilities] 探测本机支持哪些，
 * 只把能真正开出声的列出来——列了 384kHz 却放不出声，比不列更糟。
 */
@Composable
fun AudioSettingsScreen(
    settings: SettingsRepository,
    audio: AudioConfig,
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showFormatPicker by remember { mutableStateOf(false) }
    var showRatePicker by remember { mutableStateOf(false) }

    val capabilities = remember { AudioCapabilities.report(context) }
    val supportedRates = remember(capabilities) {
        AudioSampleRate.entries.filter { rate ->
            rate.hz == null || rate.hz in capabilities.supported
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.settings_audio), onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = 4.dp,
                bottom = LocalBottomInset.current + 8.dp
            )
        ) {
            item {
                UiCard {
                    UiRow(
                        label = stringResource(R.string.equalizer_title),
                        value = stringResource(R.string.equalizer_preset_default),
                        enabled = true,
                        onClick = onOpenEqualizer
                    )
                    UiDivider()
                    SwitchSettingRow(
                        label = stringResource(R.string.audio_replay_gain),
                        checked = audio.replayGainEnabled,
                        onCheckedChange = { scope.launch { settings.setReplayGainEnabled(it) } }
                    )
                    UiDivider()
                    UiRow(
                        label = stringResource(R.string.audio_output_format),
                        value = stringResource(audio.outputFormat.labelRes),
                        enabled = true,
                        onClick = { showFormatPicker = true }
                    )
                    UiDivider()
                    UiRow(
                        label = stringResource(R.string.audio_sample_rate),
                        value = sampleRateLabel(audio.sampleRate),
                        enabled = true,
                        onClick = { showRatePicker = true }
                    )
                    UiDivider()
                    SwitchSettingRow(
                        label = stringResource(R.string.audio_fade_pause),
                        checked = audio.fadeOnPause,
                        onCheckedChange = { scope.launch { settings.setFadeOnPause(it) } }
                    )
                    UiDivider()
                    SwitchSettingRow(
                        label = stringResource(R.string.audio_fade_track),
                        checked = audio.fadeOnTrackChange,
                        onCheckedChange = { scope.launch { settings.setFadeOnTrackChange(it) } }
                    )
                }
            }

            item {
                UiHint(stringResource(R.string.audio_sample_rate_hint))
                UiHint(stringResource(R.string.audio_output_format_hint))
            }
        }
    }

    if (showFormatPicker) {
        AudioPickerSheet(
            title = stringResource(R.string.audio_output_format),
            hint = stringResource(R.string.audio_output_format_hint),
            options = AudioOutputFormat.entries.map { stringResource(it.labelRes) to (it == audio.outputFormat) },
            onSelect = { index ->
                showFormatPicker = false
                scope.launch { settings.setOutputFormat(AudioOutputFormat.entries[index]) }
            },
            onDismiss = { showFormatPicker = false }
        )
    }

    if (showRatePicker) {
        AudioPickerSheet(
            title = stringResource(R.string.audio_sample_rate),
            hint = stringResource(R.string.audio_sample_rate_hint),
            options = supportedRates.map { sampleRateLabel(it) to (it == audio.sampleRate) },
            onSelect = { index ->
                showRatePicker = false
                scope.launch { settings.setSampleRate(supportedRates[index]) }
            },
            onDismiss = { showRatePicker = false }
        )
    }
}

@Composable
private fun sampleRateLabel(rate: AudioSampleRate): String = rate.hz?.let { hz ->
    stringResource(R.string.audio_sample_rate_value, hz)
} ?: stringResource(R.string.audio_sample_rate_adaptive)

/** 单选弹层：与外观/语言选择器保持同一套版式 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioPickerSheet(
    title: String,
    hint: String,
    options: List<Pair<String, Boolean>>,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Column(
                modifier = Modifier.padding(start = Space.gutter, end = Space.gutter, bottom = 10.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            FloatingSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.gutter),
                shape = RoundedCornerShape(Radius.card),
                shadow = 2.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, (label, selected) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = Size.rowMinHeight)
                                .clickable { onSelect(index) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Icon(
                                    imageVector = AppIcons.check,
                                    contentDescription = stringResource(R.string.action_selected),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(Size.iconSmall)
                                )
                            }
                        }
                        if (index != options.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
