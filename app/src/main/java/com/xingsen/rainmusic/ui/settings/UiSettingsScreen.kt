package com.xingsen.rainmusic.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.AppLanguage
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.data.ThemeMode
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * 用户界面设置页（原型：4 张卡片）。
 *
 * 已开放：**语言**、**暗黑模式**、**快捷功能按钮**与**个性化设置**（其中长按快捷菜单可用）。
 * 字体、字重、视觉动效、状态栏沉浸仍是设计稿里的未来项，按设置主页既有约定
 * "置灰 + 底部统一说明"，而不是把它们删掉——删掉会让页面与设计稿对不上，
 * 用户也看不出后面会有什么。
 */
@Composable
fun UiSettingsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    onOpenQuickButtons: () -> Unit,
    onOpenPersonalize: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by settings.state.collectAsStateWithLifecycle(SettingsUiState())
    var showThemePicker by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.settings_ui), onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = LocalBottomInset.current + 8.dp)
        ) {
            item {
                UiCard {
                    UiRow(
                        label = stringResource(R.string.ui_language),
                        value = stringResource(state.language.labelRes),
                        enabled = true,
                        onClick = { showLanguagePicker = true }
                    )
                    UiDivider()
                    UiRow(
                        label = stringResource(R.string.ui_dark_mode),
                        value = stringResource(state.themeMode.labelRes()),
                        enabled = true,
                        onClick = { showThemePicker = true }
                    )
                }
                UiHint(stringResource(R.string.ui_language_hint))
            }

            item {
                UiCard {
                    UiRow(
                        label = stringResource(R.string.ui_personalize),
                        enabled = true,
                        onClick = onOpenPersonalize
                    )
                }
            }

            item {
                UiCard {
                    UiRow(
                        label = stringResource(R.string.ui_font),
                        value = stringResource(R.string.ui_font_value),
                        enabled = false
                    )
                    UiDivider()
                    // 字重滑块：这里画出来是为了让"未来项"看起来仍是完整的一组，
                    // 但整条禁用且用中性灰，不冒充可调
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            text = stringResource(R.string.ui_font_weight),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.outline
                        )
                        Slider(
                            value = 0.5f,
                            onValueChange = {},
                            enabled = false,
                            // 三个颜色全取同一档灰：M3 禁用态默认会画一段"已填充"的浅色轨道，
                            // 配合灰色推子看起来像"填了一半然后坏了"，而不是"不可用"。
                            colors = SliderDefaults.colors(
                                disabledThumbColor = MaterialTheme.colorScheme.outline,
                                disabledActiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                                disabledInactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                UiHint(stringResource(R.string.ui_font_hint))
            }

            item {
                UiCard {
                    UiRow(
                        label = stringResource(R.string.ui_motion),
                        enabled = false
                    )
                    UiDivider()
                    UiRow(
                        label = stringResource(R.string.settings_quick_buttons),
                        enabled = true,
                        onClick = onOpenQuickButtons
                    )
                    UiDivider()
                    UiRow(
                        label = stringResource(R.string.ui_status_bar),
                        enabled = false,
                        trailing = {
                            Switch(
                                checked = false,
                                onCheckedChange = null,
                                enabled = false,
                                colors = SwitchDefaults.colors(
                                    disabledUncheckedThumbColor = MaterialTheme.colorScheme.outline,
                                    disabledUncheckedTrackColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                    )
                }
                UiHint(stringResource(R.string.ui_disabled_hint))
            }
        }
    }

    if (showThemePicker) {
        ThemeModePicker(
            selected = state.themeMode,
            onSelect = { mode ->
                showThemePicker = false
                scope.launch { settings.setThemeMode(mode) }
            },
            onDismiss = { showThemePicker = false }
        )
    }

    if (showLanguagePicker) {
        LanguagePicker(
            selected = state.language,
            onSelect = { language ->
                showLanguagePicker = false
                if (language == state.language) return@LanguagePicker
                scope.launch {
                    // 先落盘再重建：attachBaseContext 在重建时同步读取，必须已经能读到新值。
                    // Toast、媒体通知等非 Compose 文案也依赖 Activity 的 Configuration，
                    // 所以不能只覆盖 LocalContext——那样会出现"界面变了、通知还是旧语言"。
                    settings.setLanguage(language)
                    (context.findActivity())?.recreate()
                }
            },
            onDismiss = { showLanguagePicker = false }
        )
    }
}

/** 从 Compose 的 Context 向上找到宿主 Activity（LocalContext 通常是 ContextThemeWrapper） */
private tailrec fun android.content.Context.findActivity(): android.app.Activity? =
    when (this) {
        is android.app.Activity -> this
        is android.content.ContextWrapper -> baseContext.findActivity()
        else -> null
    }

@Composable
internal fun UiCard(content: @Composable () -> Unit) {
    FloatingSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.gutter, vertical = 5.dp),
        shape = RoundedCornerShape(Radius.card),
        shadow = 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
internal fun UiDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

/**
 * 一行设置项。
 *
 * [enabled] = false 时用 `outline` 而不是把正文色压到 45% 透明：
 * 后者在白底上只有 1.8:1，灰得看不清（上一轮真机评审已判定为缺陷）。
 */
@Composable
internal fun UiRow(
    label: String,
    value: String? = null,
    enabled: Boolean,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable(enabled = enabled && onClick != null) { onClick?.invoke() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.outline
            },
            modifier = Modifier.weight(1f)
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.outline
                }
            )
        }
        if (trailing != null) {
            trailing()
        } else if (enabled && onClick != null) {
            Icon(
                imageVector = AppIcons.chevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(Size.iconSmall)
            )
        }
    }
}

@Composable
internal fun UiHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(
            start = Space.gutter + 4.dp,
            end = Space.gutter + 4.dp,
            top = 4.dp,
            bottom = 6.dp
        )
    )
}

@StringRes
private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_mode_system
    ThemeMode.LIGHT -> R.string.theme_mode_light
    ThemeMode.DARK -> R.string.theme_mode_dark
}

/** 外观三选一：跟随系统 / 浅色 / 深色 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeModePicker(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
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
                    text = stringResource(R.string.ui_dark_mode),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.theme_mode_pick),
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
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        ThemeOptionRow(
                            label = stringResource(mode.labelRes()),
                            selected = mode == selected,
                            onClick = { onSelect(mode) }
                        )
                        if (index != ThemeMode.entries.lastIndex) {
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

@Composable
private fun ThemeOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable(onClick = onClick)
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
}

/** 15 项语言选择：比外观多 5 倍条目，列表必须可滚动并留出最大高度，否则小屏会被顶出屏幕 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguagePicker(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(bottom = 20.dp)
        ) {
            Column(
                modifier = Modifier.padding(start = Space.gutter, end = Space.gutter, bottom = 10.dp)
            ) {
                Text(
                    text = stringResource(R.string.ui_language),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.lang_pick),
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
                    AppLanguage.entries.forEachIndexed { index, language ->
                        ThemeOptionRow(
                            label = stringResource(language.labelRes),
                            selected = language == selected,
                            onClick = { onSelect(language) }
                        )
                        if (index != AppLanguage.entries.lastIndex) {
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
