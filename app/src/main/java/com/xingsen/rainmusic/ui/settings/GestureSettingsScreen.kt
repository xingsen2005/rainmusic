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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.gesture.GestureAction
import com.xingsen.rainmusic.data.gesture.GestureId
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * 手势控制设置页（原型：单张卡片 11 行，左标签 + 右当前动作 + 箭头）。
 *
 * 交互取舍：不做成每组一个开关，而是「一行一手势，点开选动作」——
 * 因为手势是"一个输入只能映射一个输出"的单选关系，用列表行比用 11 个下拉更省点击。
 * 生效范围写在卡片下方统一说明，而不是每行加副标题：11 行都加会把页面撑成两屏。
 */
@Composable
fun GestureSettingsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bindings by settings.gestures.collectAsStateWithLifecycle(initialValue = GestureId.defaults())
    var pickerFor by remember { mutableStateOf<GestureId?>(null) }
    val scope = rememberCoroutineScope()

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.settings_gesture), onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = LocalBottomInset.current + 8.dp)
        ) {
            item {
                FloatingSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.gutter, vertical = 5.dp),
                    shape = RoundedCornerShape(Radius.card),
                    shadow = 2.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        GestureId.entries.forEachIndexed { index, gesture ->
                            GestureRow(
                                label = stringResource(gesture.labelRes),
                                actionLabel = stringResource(
                                    (bindings[gesture] ?: GestureAction.NONE).labelRes
                                ),
                                onClick = { pickerFor = gesture }
                            )
                            if (index != GestureId.entries.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 16.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(
                        start = Space.gutter + 4.dp,
                        end = Space.gutter + 4.dp,
                        top = 6.dp
                    )
                ) {
                    // 先讲两个"例外"，再用"其余"收尾，避免「以下手势」这类指代不清的说法
                    ScopeHint(R.string.gesture_scope_list)
                    ScopeHint(R.string.gesture_scope_global)
                    ScopeHint(R.string.gesture_scope_player)
                }
            }
        }
    }

    pickerFor?.let { gesture ->
        GestureActionPicker(
            gesture = gesture,
            selected = bindings[gesture] ?: GestureAction.NONE,
            onSelect = { action ->
                pickerFor = null
                scope.launch { settings.setGesture(gesture, action) }
            },
            onDismiss = { pickerFor = null }
        )
    }
}

/** 一行手势：标签（主色文字）— 当前动作（次要色）— 箭头 */
@Composable
private fun GestureRow(
    label: String,
    actionLabel: String,
    onClick: () -> Unit
) {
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
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        // 当前动作是"值"不是"开关"，用 60% 正文色而不是 38%：
        // 38% 在 560dpi 上只有 2.64:1，真机上几乎读不出绑定的是什么
        Text(
            text = actionLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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

@Composable
private fun ScopeHint(textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(vertical = 2.dp)
    )
}

/** 动作选择弹层：只列出该手势允许的动作（由 [GestureId.availableActions] 裁剪） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GestureActionPicker(
    gesture: GestureId,
    selected: GestureAction,
    onSelect: (GestureAction) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val options = gesture.availableActions()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 与更多操作弹层一致：底色用页面底色，让内部白卡片真的浮起来
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Column(
                modifier = Modifier.padding(
                    start = Space.gutter,
                    end = Space.gutter,
                    bottom = 10.dp
                )
            ) {
                Text(
                    text = stringResource(gesture.labelRes),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.gesture_pick_action),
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
                    options.forEachIndexed { index, action ->
                        ActionRow(
                            label = stringResource(action.labelRes),
                            selected = action == selected,
                            onClick = { onSelect(action) }
                        )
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

@Composable
private fun ActionRow(label: String, selected: Boolean, onClick: () -> Unit) {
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
