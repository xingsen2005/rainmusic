package com.xingsen.rainmusic.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.common.AppSnackbar
import com.xingsen.rainmusic.data.NavConfig
import com.xingsen.rainmusic.data.NavTab
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.TrackedLazyColumn
import com.xingsen.rainmusic.ui.theme.DividerColor
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 底栏排序页（原型：上方「已展示」卡片 + 说明 + 下方「未展示」卡片，均带拖拽手柄）。
 *
 * 交互模型：两段是**同一个扁平列表**的两个区段，拖到下方即隐藏、拖回上方即显示，
 * 因此拖拽坐标按扁平索引算，而不是各自维护一个列表。
 *
 * 两个实现要点：
 * 1. 行位置用 `onGloballyPositioned` 实测，不靠"行高 × 索引"硬算——两段之间隔着
 *    说明文字与卡片间距，硬算会在跨越区段时错位；
 * 2. 卡片**不裁剪内容**（不用 [com.xingsen.rainmusic.ui.common.FloatingSurface]），
 *    否则拖拽行一移出卡片边界就被切掉半截；跨卡片时靠 zIndex 把来源卡片抬到上层。
 */
@Composable
fun BottomBarOrderScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by settings.state.collectAsStateWithLifecycle(SettingsUiState())
    val config = state.nav.sanitized()
    val visibleTabs = config.visibleTabs()
    val hiddenTabs = config.hiddenTabs()
    val flat = visibleTabs + hiddenTabs
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val pinnedHint = stringResource(R.string.bottom_bar_order_pinned_hint)

    var dragging by remember { mutableStateOf<NavTab?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var targetIndex by remember { mutableIntStateOf(-1) }

    // 容器与各行的窗口坐标：容器原点用来把窗口坐标换算成"列表内坐标"
    var containerTop by remember { mutableFloatStateOf(0f) }
    val rowTops = remember { mutableStateMapOf<Int, Float>() }
    var rowHeightPx by remember { mutableFloatStateOf(0f) }

    fun resetDrag() {
        dragging = null
        dragY = 0f
        targetIndex = -1
    }

    fun targetFor(pointerTopY: Float): Int {
        if (rowTops.isEmpty()) return 0
        val pointerCenter = pointerTopY + rowHeightPx / 2f
        var best = 0
        var bestDistance = Float.MAX_VALUE
        for ((index, top) in rowTops) {
            val distance = abs(top + rowHeightPx / 2f - pointerCenter)
            if (distance < bestDistance) {
                bestDistance = distance
                best = index
            }
        }
        return best
    }

    fun commitDrag(tab: NavTab) {
        val from = flat.indexOf(tab)
        val to = targetIndex
        if (from !in flat.indices || to !in flat.indices || from == to) {
            resetDrag()
            return
        }
        val visibleCount = visibleTabs.size
        val fromVisible = from < visibleCount

        // 不可隐藏的项被拖到下方：直接回到原位 + 提示，不要"顺手"把它插到可见区末尾——
        // 那样用户看到的是"位置莫名其妙变了"，而不是"这个不让藏"
        if (!tab.canHide && to >= visibleCount) {
            AppSnackbar.show(context, pinnedHint)
            resetDrag()
            return
        }

        // 落点落在上卡片内 = 展示；落在下卡片内 = 隐藏。两段是"容器"，不是固定容量的槽位，
        // 所以跨段拖拽只改变归属，不会把边界上的其他项挤出去。
        val dropInVisible = to < visibleCount

        val visibleList = visibleTabs.toMutableList()
        val hiddenList = hiddenTabs.toMutableList()
        if (fromVisible) visibleList.removeAt(from) else hiddenList.removeAt(from - visibleCount)

        if (dropInVisible) {
            visibleList.add(to.coerceIn(0, visibleList.size), tab)
        } else {
            hiddenList.add((to - visibleCount).coerceIn(0, hiddenList.size), tab)
        }

        scope.launch {
            settings.setNavConfig(
                NavConfig(order = visibleList + hiddenList, visible = visibleList.toSet())
            )
        }
        // 行数变了，实测坐标要先清掉，否则下次拖拽会读到已不存在的索引
        rowTops.clear()
        resetDrag()
    }

    /** 其他行让位：位移等于"相邻槽位的实测间距"，跨区段时自动包含卡片间距 */
    fun displacementOf(index: Int): Float {
        val tab = dragging ?: return 0f
        val from = flat.indexOf(tab)
        val to = targetIndex
        if (from !in flat.indices || to !in flat.indices) return 0f
        if (index == from) return dragY
        return when {
            from < to && index in (from + 1)..to -> {
                val prev = rowTops[index - 1]
                val cur = rowTops[index]
                if (prev != null && cur != null) prev - cur else 0f
            }
            from > to && index in to..(from - 1) -> {
                val next = rowTops[index + 1]
                val cur = rowTops[index]
                if (next != null && cur != null) next - cur else 0f
            }
            else -> 0f
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.personalize_bottom_bar_order), onBack = onBack)

        TrackedLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = LocalBottomInset.current + 8.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { containerTop = it.positionInWindow().y }
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // 已展示区
                        DragCard(
                            modifier = Modifier.zIndex(
                                if (dragging != null && flat.indexOf(dragging) < visibleTabs.size) 2f else 1f
                            )
                        ) {
                            visibleTabs.forEachIndexed { index, tab ->
                                DragRow(
                                    tab = tab,
                                    index = index,
                                    isDragging = dragging == tab,
                                    offsetY = displacementOf(index),
                                    onMeasured = { rowTops[index] = it - containerTop },
                                    onDragStart = {
                                        dragging = tab
                                        targetIndex = index
                                    },
                                    onDrag = { amount ->
                                        dragY += amount
                                        val startTop = rowTops[index] ?: 0f
                                        targetIndex = targetFor(startTop + dragY)
                                    },
                                    onDragEnd = { commitDrag(tab) },
                                    onDragCancel = { resetDrag() }
                                )
                                if (index != visibleTabs.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 16.dp),
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }

                        UiHint(stringResource(R.string.bottom_bar_order_hint))

                        // 未展示区
                        DragCard(
                            modifier = Modifier.zIndex(
                                if (dragging != null && flat.indexOf(dragging) >= visibleTabs.size) 2f else 1f
                            )
                        ) {
                            if (hiddenTabs.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.bottom_bar_order_all_shown),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
                                )
                            } else {
                                hiddenTabs.forEachIndexed { hiddenIndex, tab ->
                                    val index = visibleTabs.size + hiddenIndex
                                    DragRow(
                                        tab = tab,
                                        index = index,
                                        isDragging = dragging == tab,
                                        offsetY = displacementOf(index),
                                        onMeasured = { rowTops[index] = it - containerTop },
                                        onDragStart = {
                                            dragging = tab
                                            targetIndex = index
                                        },
                                        onDrag = { amount ->
                                            dragY += amount
                                            val startTop = rowTops[index] ?: 0f
                                            targetIndex = targetFor(startTop + dragY)
                                        },
                                        onDragEnd = { commitDrag(tab) },
                                        onDragCancel = { resetDrag() }
                                    )
                                    if (hiddenIndex != hiddenTabs.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 16.dp),
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = stringResource(R.string.bottom_bar_order_pinned_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(
                                start = Space.gutter + 4.dp,
                                end = Space.gutter,
                                top = 10.dp
                            )
                        )
                    }
                }
            }
        }
    }
}

/** 不裁剪内容的卡片：拖拽行移出卡片边界时必须还能画出来 */
@Composable
private fun DragCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(Radius.card)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Space.gutter, vertical = 5.dp)
            .shadow(
                elevation = 2.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(0x14000000),
                spotColor = Color(0x1F000000)
            )
            // 只给背景与描边做圆角，不给内容 clip —— 这是拖拽行能溢出卡片的前提
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(0.5.dp, DividerColor, shape)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
private fun DragRow(
    tab: NavTab,
    index: Int,
    isDragging: Boolean,
    offsetY: Float,
    onMeasured: (Float) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(Size.rowMinHeight)
            .onGloballyPositioned { onMeasured(it.positionInWindow().y) }
            .graphicsLayer {
                translationY = offsetY
                if (isDragging) {
                    shadowElevation = 8f
                    alpha = 0.96f
                }
            }
            .background(
                if (isDragging) MaterialTheme.colorScheme.surface else Color.Transparent
            )
            .padding(horizontal = 16.dp)
            .zIndex(if (isDragging) 1f else 0f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(tab.labelRes),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (!tab.canHide) {
            Text(
                text = stringResource(R.string.bottom_bar_order_locked),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp)
            )
        }
        // 不可隐藏的项同样给手柄：它们只是不能拖到下方，先后顺序仍可由用户调整
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(Radius.cover))
                .pointerInput(tab) {
                    detectDragGestures(
                        onDragStart = { onDragStart() },
                        onDrag = { change, amount ->
                            change.consume()
                            onDrag(amount.y)
                        },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragCancel() }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Menu,
                contentDescription = stringResource(R.string.shortcuts_drag_handle),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Size.iconSmall)
            )
        }
    }
}
