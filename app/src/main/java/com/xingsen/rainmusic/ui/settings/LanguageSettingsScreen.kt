package com.xingsen.rainmusic.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.AppLanguage
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AppButton
import com.xingsen.rainmusic.ui.common.AppButtonSize
import com.xingsen.rainmusic.ui.common.AppButtonVariant
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.TrackedLazyColumn
import com.xingsen.rainmusic.ui.theme.Size
import kotlinx.coroutines.launch

/**
 * 界面语言整页选择。
 *
 * 由「界面设置」的语言行压栈进入，版式与其余设置子页一致（`SettingsTopBar` + 卡片列表）。
 * 与旧覆盖窗的关键差别：**点行只改草稿选中态，右上角「确认」才落盘**。
 * 于是按钮才有意义——返回键丢弃草稿，确认才生效。
 *
 * 选中新语言要 `recreate()` 而不只是换 `LocalContext`：通知、Toast 等非 Compose 文案
 * 依赖 Activity 的 Configuration。先落盘再重建，attachBaseContext 在重建时同步读盘。
 */
@Composable
fun LanguageSettingsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by settings.state.collectAsStateWithLifecycle(SettingsUiState())
    val current = state.language
    // 草稿态挂在 current 上：外部语言真变了（例如重建后）就重新对齐，不会停在旧值。
    var draft by remember(current) { mutableStateOf(current) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun confirm() {
        if (draft == current) {
            onBack()
            return
        }
        scope.launch {
            settings.setLanguage(draft)
            context.findActivity()?.recreate()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.ui_language),
            onBack = onBack,
            actions = {
                // 与全项目共用同一套按钮规格：实心主色胶囊（蓝底白字）+ Mochi 按住滑动手感。
                // Small 档只有 36dp 视觉高，放进顶栏不会把标题挤掉。
                // 文案取草稿：选中哪门语言就立刻显示那门语言的「确认」，按确认前就看得见。
                AppButton(
                    text = stringResource(draft.confirmLabelRes),
                    onClick = { confirm() },
                    variant = AppButtonVariant.Primary,
                    size = AppButtonSize.Small
                )
            }
        )

        TrackedLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = LocalBottomInset.current + 8.dp)
        ) {
            item {
                UiCard {
                    AppLanguage.entries.forEachIndexed { index, language ->
                        LanguageOptionRow(
                            label = stringResource(language.labelRes),
                            selected = language == draft,
                            onClick = { draft = language }
                        )
                        if (index != AppLanguage.entries.lastIndex) UiDivider()
                    }
                }
                UiHint(stringResource(R.string.ui_language_hint))
            }
        }
    }
}

@Composable
private fun LanguageOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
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

/** 从 Compose 的 Context 向上找到宿主 Activity（LocalContext 通常是 ContextThemeWrapper） */
private tailrec fun android.content.Context.findActivity(): android.app.Activity? =
    when (this) {
        is android.app.Activity -> this
        is android.content.ContextWrapper -> baseContext.findActivity()
        else -> null
    }
