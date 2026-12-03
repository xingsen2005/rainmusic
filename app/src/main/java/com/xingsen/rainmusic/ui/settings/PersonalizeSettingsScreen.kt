package com.xingsen.rainmusic.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space

/**
 * 个性化设置（原型：3 张卡片）。
 *
 * 本轮只开放「长按快捷菜单」。歌词配色、描边、字号等条目保留在页面上并统一置灰：
 * 删掉会让页面与设计稿对不上，而把它们伪装成可调会误导用户——沿用设置主页既有约定。
 */
@Composable
fun PersonalizeSettingsScreen(
    onBack: () -> Unit,
    onOpenShortcuts: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.ui_personalize), onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = LocalBottomInset.current + 8.dp)
        ) {
            item {
                UiCard {
                    DisabledColorRow(
                        label = stringResource(R.string.personalize_theme_color),
                        value = "#0A59F7",
                        color = Color(0xFF0A59F7)
                    )
                    UiDivider()
                    DisabledColorRow(
                        label = stringResource(R.string.personalize_uncovered_color),
                        value = "#FFFFFF",
                        color = Color.White,
                        outlined = true
                    )
                    UiDivider()
                    DisabledColorRow(
                        label = stringResource(R.string.personalize_covered_color),
                        value = "#0A59F7",
                        color = Color(0xFF0A59F7)
                    )
                    UiDivider()
                    DisabledSwitchRow(
                        label = stringResource(R.string.personalize_lyric_stroke),
                        checked = true
                    )
                    UiDivider()
                    DisabledColorRow(
                        label = stringResource(R.string.personalize_stroke_color),
                        value = "#000000",
                        color = Color.Black
                    )
                    UiDivider()
                    DisabledSliderRow(
                        label = stringResource(R.string.personalize_stroke_alpha),
                        value = 0.3f
                    )
                }
            }

            item {
                UiCard {
                    DisabledSwitchRow(
                        label = stringResource(R.string.personalize_lyric_3d),
                        checked = true
                    )
                    UiDivider()
                    DisabledSwitchRow(
                        label = stringResource(R.string.personalize_album_bg),
                        checked = true
                    )
                    UiDivider()
                    DisabledSliderRow(
                        label = stringResource(R.string.personalize_lyric_font_size),
                        value = 0.25f
                    )
                    UiDivider()
                    DisabledSwitchRow(
                        label = stringResource(R.string.personalize_lyric_center),
                        checked = false
                    )
                }
            }

            item {
                UiCard {
                    UiRow(
                        label = stringResource(R.string.personalize_bottom_bar_order),
                        enabled = false
                    )
                    UiDivider()
                    UiRow(
                        label = stringResource(R.string.shortcuts_title),
                        enabled = true,
                        onClick = onOpenShortcuts
                    )
                }
                UiHint(stringResource(R.string.ui_disabled_hint))
            }
        }
    }
}

@Composable
private fun DisabledColorRow(
    label: String,
    value: String,
    color: Color,
    outlined: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(end = 10.dp)
        )
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(color)
                .then(
                    if (outlined) Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    ) else Modifier
                )
        )
    }
}

@Composable
private fun DisabledSwitchRow(label: String, checked: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = false,
            colors = SwitchDefaults.colors(
                disabledCheckedThumbColor = MaterialTheme.colorScheme.outline,
                disabledCheckedTrackColor = MaterialTheme.colorScheme.outlineVariant,
                disabledUncheckedThumbColor = MaterialTheme.colorScheme.outline,
                disabledUncheckedTrackColor = MaterialTheme.colorScheme.outlineVariant
            )
        )
    }
}

@Composable
private fun DisabledSliderRow(label: String, value: Float) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.outline
        )
        Slider(
            value = value,
            onValueChange = {},
            enabled = false,
            colors = SliderDefaults.colors(
                disabledThumbColor = MaterialTheme.colorScheme.outline,
                disabledActiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                disabledInactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
