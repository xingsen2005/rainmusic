package com.xingsen.rainmusic.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.data.ShortcutAction
import com.xingsen.rainmusic.ui.common.AppSwitch
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.TrackedLazyColumn
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.xingsen.rainmusic.ui.theme.Elevation

/**
 * 桌面长按快捷菜单设置页（原型：开关 + 3 个可排序条目 + 脚注）。
 *
 * 排序只改顺序、不提供增删：launcher 对动态快捷方式的展示数量有上限，
 * 开放增删会让"排了序却看不到"变成常态。
 *
 * 拖拽用 handle（右侧汉堡图标）触发，不在整行上监听——整行监听会与未来
 * 可能加入的行点击动作冲突；同时拖动位移只用 graphicsLayer，不触发重组布局。
 */
@Composable
fun LongPressShortcutsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by settings.state.collectAsStateWithLifecycle(SettingsUiState())
    val config = state.shortcuts.sanitized()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val rowHeightPx = with(density) { Size.rowMinHeight.toPx() }

    var dragging by remember { mutableStateOf<ShortcutAction?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var targetIndex by remember { mutableIntStateOf(-1) }

    fun resetDrag() {
        dragging = null
        dragY = 0f
        targetIndex = -1
    }

    fun commitDrag(action: ShortcutAction) {
        val from = config.order.indexOf(action)
        val to = targetIndex
        if (from in config.order.indices && to in config.order.indices && from != to) {
            val next = config.order.toMutableList().apply {
                removeAt(from)
                add(to, action)
            }
            scope.launch { settings.setShortcutOrder(next) }
        }
        resetDrag()
    }

    /** 拖拽时其他条目让位：区间内整体上移/下移一个行高 */
    fun displacementOf(index: Int): Float {
        val action = dragging ?: return 0f
        val from = config.order.indexOf(action)
        val to = targetIndex
        if (from !in config.order.indices || to !in config.order.indices) return 0f
        if (index == from) return dragY
        return when {
            from < to && index in (from + 1)..to -> -rowHeightPx
            from > to && index in to..(from - 1) -> rowHeightPx
            else -> 0f
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.shortcuts_title),
            onBack = onBack
        )

        TrackedLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = LocalBottomInset.current + 8.dp)
        ) {
            item {
                UiCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = Size.rowMinHeight)
                            .clickable {
                                scope.launch { settings.setShortcutsEnabled(!config.enabled) }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.shortcuts_enable),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        // 交给整行的 clickable 统一处理：Switch 自己再响应一次会连写两遍
                        AppSwitch(checked = config.enabled, onCheckedChange = null)
                    }
                }
            }

            item {
                FloatingSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.gutter, vertical = 5.dp),
                    shape = RoundedCornerShape(Radius.card),
                    shadow = Elevation.card
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        config.order.forEachIndexed { index, action ->
                            val isDragging = dragging == action
                            // 在 Composable 作用域读状态，确保拖动时必定触发重组；
                            // 若只在 graphicsLayer lambda 里读，绘制阶段不一定订阅到。
                            val offsetY = displacementOf(index)
                            val textColor = if (config.enabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.outline
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(Size.rowMinHeight)
                                    .graphicsLayer {
                                        translationY = offsetY
                                        shadowElevation = if (isDragging) 8f else 0f
                                    }
                                    .background(
                                        if (isDragging) MaterialTheme.colorScheme.surface
                                        else androidx.compose.ui.graphics.Color.Transparent
                                    )
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(action.labelRes),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = textColor,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(Radius.cover))
                                        .pointerInput(action) {
                                            if (!config.enabled) return@pointerInput
                                            detectDragGestures(
                                                onDragStart = {
                                                    dragging = action
                                                    targetIndex = config.order.indexOf(action)
                                                },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    dragY += amount.y
                                                    val from = config.order.indexOf(action)
                                                    targetIndex = (
                                                        from + (dragY / rowHeightPx).roundToInt()
                                                        ).coerceIn(0, config.order.lastIndex)
                                                },
                                                onDragEnd = { commitDrag(action) },
                                                onDragCancel = { resetDrag() }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Menu,
                                        contentDescription = stringResource(R.string.shortcuts_drag_handle),
                                        tint = if (config.enabled) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                        modifier = Modifier.size(Size.iconSmall)
                                    )
                                }
                            }
                            if (index != config.order.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 16.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                        }
                    }
                }

                UiHint(stringResource(R.string.shortcuts_hint))
            }
        }
    }
}
