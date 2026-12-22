package com.xingsen.rainmusic.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.common.AppSnackbar
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.TrackedLazyColumn
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import kotlinx.coroutines.launch
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.common.AppDialog
import com.xingsen.rainmusic.ui.common.AppDialogAction
import com.xingsen.rainmusic.ui.common.AppDialogRole

/** 设置入口类型：可用项跳转，未实现项置灰并提示 */
private sealed class SettingsEntry {
    data class Available(val label: String, val onClick: () -> Unit) : SettingsEntry()
    data class ComingSoon(val label: String) : SettingsEntry()
    data class Danger(val label: String, val onClick: () -> Unit) : SettingsEntry()
}

/**
 * 设置主页（原型：3 个分组共 11 个入口）。
 *
 * 已实现并开放：「用户界面」、「音频设置」、「手势控制」。
 * 其余 4 项按决策「显示但置灰，提示后续开放」处理：
 * 通知设置 / 桌面小部件 / 触感设置 / 实验性功能。
 */
@Composable
fun SettingsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    onOpenUi: () -> Unit,
    onOpenMediaSource: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenGesture: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var showRestoreDialog by remember { mutableStateOf(false) }
    val comingSoon = stringResource(R.string.settings_coming_soon)

    val groupOne = listOf(
        SettingsEntry.Available(stringResource(R.string.settings_ui), onOpenUi),
        SettingsEntry.Available(stringResource(R.string.settings_media_source), onOpenMediaSource),
        SettingsEntry.Available(stringResource(R.string.settings_audio), onOpenAudio),
        SettingsEntry.ComingSoon(stringResource(R.string.settings_notification)),
        SettingsEntry.Available(stringResource(R.string.settings_gesture), onOpenGesture),
        SettingsEntry.ComingSoon(stringResource(R.string.settings_widget)),
        SettingsEntry.ComingSoon(stringResource(R.string.settings_haptic)),
        SettingsEntry.ComingSoon(stringResource(R.string.settings_experimental))
    )

    val groupThree = listOf(
        SettingsEntry.Available(stringResource(R.string.settings_permissions), onOpenPermissions),
        SettingsEntry.Available(stringResource(R.string.settings_licenses), onOpenLicenses),
        SettingsEntry.Available(stringResource(R.string.settings_about), onOpenAbout)
    )

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.settings_title),
            onBack = onBack
        )

        TrackedLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues( top = 4.dp, bottom = LocalBottomInset.current + 8.dp )
        ) {
            item {
                SettingsGroup {
                    groupOne.forEachIndexed { index, entry ->
                        SettingsRow(
                            entry = entry,
                            onDisabledClick = {
                                AppSnackbar.show(context, comingSoon)
                            }
                        )
                        if (index != groupOne.lastIndex) SettingsDivider()
                    }
                }
                Text(
                    text = stringResource(R.string.settings_coming_soon_group_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(start = Space.gutter + 4.dp, top = 4.dp, bottom = 6.dp)
                )
            }

            item {
                SettingsGroup {
                    SettingsRow(
                        entry = SettingsEntry.Danger(
                            label = stringResource(R.string.settings_restore_default),
                            onClick = { showRestoreDialog = true }
                        ),
                        onDisabledClick = {}
                    )
                }
            }

            item {
                SettingsGroup {
                    groupThree.forEachIndexed { index, entry ->
                        SettingsRow(entry = entry, onDisabledClick = {})
                        if (index != groupThree.lastIndex) SettingsDivider()
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // 一直组合、只翻 visible：关闭瞬间若被移除，退场动画跑不完
    run {
        AppDialog(
            visible = showRestoreDialog,
            onDismissRequest = { showRestoreDialog = false },
            title = stringResource(R.string.restore_default_title),
            message = stringResource(R.string.restore_default_message),
            actions = listOf(
                AppDialogAction(stringResource(R.string.action_cancel), AppDialogRole.Cancel),
                // 恢复默认会清掉用户所有设置：按标准稿用"灰底红字"的危险档，
                // 不要主色实心——那是"推荐动作"的语气，与不可逆的后果相悖
                AppDialogAction(
                    label = stringResource(R.string.action_confirm),
                    role = AppDialogRole.Destructive,
                ) {
                    scope.launch {
                        settings.resetToDefaults()
                        AppSnackbar.show(context, context.getString(R.string.settings_restored))
                    }
                },
            )
        )
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    FloatingSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.gutter, vertical = 5.dp),
        shape = RoundedCornerShape(Radius.card),
        shadow = Elevation.card
    ) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
private fun SettingsRow(entry: SettingsEntry, onDisabledClick: () -> Unit) {
    val enabled = entry !is SettingsEntry.ComingSoon
    val label = when (entry) {
        is SettingsEntry.Available -> entry.label
        is SettingsEntry.ComingSoon -> entry.label
        is SettingsEntry.Danger -> entry.label
    }
    // 置灰项用专门的禁用色而不是把正文色打到 45% 透明：
    // 后者在白底上约 1.8:1，字几乎看不清（真机与设计评审都判定为缺陷）。
    val labelColor = when {
        !enabled -> MaterialTheme.colorScheme.outline
        entry is SettingsEntry.Danger -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable {
                when (entry) {
                    is SettingsEntry.Available -> entry.onClick()
                    is SettingsEntry.Danger -> entry.onClick()
                    is SettingsEntry.ComingSoon -> onDisabledClick()
                }
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (entry is SettingsEntry.Danger) FontWeight.Medium else FontWeight.Normal,
            color = labelColor,
            modifier = Modifier.weight(1f)
        )
        // 未实现项没有可跳转的下一级，画箭头会误导，所以只保留置灰色；
        // 「后续开放」由分组下方的说明一次性交代，避免 7 行重复同样的标签
        if (enabled) {
            Icon(
                imageVector = AppIcons.chevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(Size.iconSmall)
            )
        }
    }
}
