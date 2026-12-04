package com.xingsen.rainmusic.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.AppLanguage
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.data.ThemeMode
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.ColorPickerDialog
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.rememberLyricColors
import com.xingsen.rainmusic.ui.common.toHexRgb
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 用户界面设置页（原型：4 张卡片）。
 *
 * 已开放：**语言**、**暗黑模式**、歌词外观、**长按快捷菜单**与**快捷功能按钮**。
 *
 * 规划调整：原先单独的「个性化设置」二级页已取消，其全部条目并入本页，
 * 避免用户为了改一个歌词颜色多点一层。字体与字重按新规划不再实现，相关行与说明一并移除。
 * 高级视觉动效、状态栏沉浸仍是未来项，按既有约定"置灰 + 底部统一说明"，不删行。
 */
@Composable
fun UiSettingsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    onOpenQuickButtons: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenBottomBarOrder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by settings.state.collectAsStateWithLifecycle(SettingsUiState())
    val appearance = state.appearance
    // 与歌词页共用解析逻辑：默认值跟随主题时，这里显示的就是实际渲染色
    val lyricColors = rememberLyricColors(appearance)
    var showThemePicker by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var editingColor by remember { mutableStateOf<AppearanceColor?>(null) }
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

            // 歌词外观：点击色值行打开取色器，描边开关与透明度直接落盘
            item {
                UiCard {
                    ColorSettingRow(
                        label = stringResource(R.string.personalize_theme_color),
                        color = Color(appearance.themeColor),
                        onClick = { editingColor = AppearanceColor.THEME }
                    )
                    UiDivider()
                    ColorSettingRow(
                        label = stringResource(R.string.personalize_uncovered_color),
                        color = lyricColors.uncovered,
                        onClick = { editingColor = AppearanceColor.UNCOVERED }
                    )
                    UiDivider()
                    ColorSettingRow(
                        label = stringResource(R.string.personalize_covered_color),
                        color = lyricColors.covered,
                        onClick = { editingColor = AppearanceColor.COVERED }
                    )
                    UiDivider()
                    SwitchSettingRow(
                        label = stringResource(R.string.personalize_lyric_stroke),
                        checked = appearance.strokeEnabled,
                        onCheckedChange = { scope.launch { settings.setLyricStrokeEnabled(it) } }
                    )
                    UiDivider()
                    ColorSettingRow(
                        label = stringResource(R.string.personalize_stroke_color),
                        color = Color(appearance.strokeColor),
                        onClick = { editingColor = AppearanceColor.STROKE }
                    )
                    UiDivider()
                    AlphaSettingRow(
                        label = stringResource(R.string.personalize_stroke_alpha),
                        alpha = appearance.strokeAlpha,
                        onCommit = { scope.launch { settings.setStrokeAlpha(it) } }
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
                        enabled = true,
                        onClick = onOpenBottomBarOrder
                    )
                    UiDivider()
                    UiRow(
                        label = stringResource(R.string.shortcuts_title),
                        enabled = true,
                        onClick = onOpenShortcuts
                    )
                }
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

    editingColor?.let { target ->
        val current = when (target) {
            AppearanceColor.THEME -> Color(appearance.themeColor)
            // 未自定义时打开取色器要落在实际渲染色上，否则改完才发现颜色跳变
            AppearanceColor.UNCOVERED -> lyricColors.uncovered
            AppearanceColor.COVERED -> lyricColors.covered
            AppearanceColor.STROKE -> Color(appearance.strokeColor)
        }
        ColorPickerDialog(
            title = stringResource(target.labelRes),
            initial = current,
            onConfirm = { picked ->
                editingColor = null
                // Compose Color → ARGB Long：toArgb() 返回有符号 Int，必须清掉高位的符号扩展
                val argb = picked.toArgb().toLong() and 0xFFFFFFFFL
                scope.launch {
                    when (target) {
                        AppearanceColor.THEME -> settings.setThemeColor(argb)
                        AppearanceColor.UNCOVERED -> settings.setUncoveredColor(argb)
                        AppearanceColor.COVERED -> settings.setCoveredColor(argb)
                        AppearanceColor.STROKE -> settings.setStrokeColor(argb)
                    }
                }
            },
            onDismiss = { editingColor = null }
        )
    }
}

/** 可编辑的颜色项。顺序即取色器标题的来源，不参与持久化。 */
private enum class AppearanceColor(@param:StringRes val labelRes: Int) {
    THEME(R.string.personalize_theme_color),
    UNCOVERED(R.string.personalize_uncovered_color),
    COVERED(R.string.personalize_covered_color),
    STROKE(R.string.personalize_stroke_color)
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

/**
 * 可编辑色值行：名称 + 十六进制值 + 色块，点击进入取色器。
 * 色块一律描一圈极浅的边——浅色（尤其是纯白）在白色卡片上会直接消失。
 */
@Composable
private fun ColorSettingRow(label: String, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = color.toHexRgb(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 10.dp)
        )
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(color)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
        )
    }
}

@Composable
private fun SwitchSettingRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            // 整行点击切开关；Switch 自己不再回调，避免一次点击写两遍
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * 描边透明度：拖动过程只更新本地草稿，松手才落盘。
 * 每帧都写 DataStore 会让滑块明显跟手性变差，也没必要。
 */
@Composable
private fun AlphaSettingRow(
    label: String,
    alpha: Float,
    onCommit: (Float) -> Unit
) {
    var draft by remember(alpha) { mutableFloatStateOf(alpha) }
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(
                    R.string.appearance_alpha_percent,
                    (draft * 100).roundToInt()
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onCommit(draft) },
            modifier = Modifier.padding(top = 2.dp)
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
        // 三个颜色全取同一档灰：M3 禁用态默认会画一段"已填充"的浅色轨道，
        // 配合灰色推子看起来像"填了一半然后坏了"，而不是"不可用"。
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
