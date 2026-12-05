package com.xingsen.rainmusic.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.CustomFolder
import com.xingsen.rainmusic.data.MediaSourceConfig
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.theme.DangerText
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.SecondaryButtonBg
import com.xingsen.rainmusic.ui.theme.SecondaryButtonBgDark
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/**
 * 媒体来源（原型：两个开关 + 自定义文件夹清单 + 底部两枚按钮）。
 *
 * 开关不是互斥关系：[MediaSourceConfig.useMediaStore] 决定"要不要系统媒体库"，
 * 自定义文件夹决定"还要不要额外扫几个目录"。两个都关掉时音乐库必然为空，
 * 所以卡片下方会出现一条明确的告警，而不是让用户对着空列表猜原因。
 */
@Composable
fun MediaSourceSettingsScreen(
    settings: SettingsRepository,
    mediaSource: MediaSourceConfig,
    scanState: LibraryViewModel.ScanState,
    onBack: () -> Unit,
    onRescan: suspend () -> Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val folders = mediaSource.customFolders

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) handlePickedFolder(context, settings, mediaSource, uri, scope) }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.settings_media_source), onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp)
        ) {
            item {
                UiCard {
                    SwitchSettingRow(
                        label = stringResource(R.string.media_source_use_store),
                        checked = mediaSource.useMediaStore,
                        onCheckedChange = { scope.launch { settings.setUseMediaStore(it) } }
                    )
                    UiDivider()
                    SwitchSettingRow(
                        label = stringResource(R.string.media_source_ignore_short),
                        checked = mediaSource.ignoreShortAudio,
                        onCheckedChange = { scope.launch { settings.setIgnoreShortAudio(it) } }
                    )
                }
            }

            if (!mediaSource.hasAnySource) {
                item {
                    Text(
                        text = stringResource(R.string.media_source_no_source),
                        style = MaterialTheme.typography.labelMedium,
                        color = DangerText,
                        modifier = Modifier.padding(
                            start = Space.gutter + 4.dp,
                            end = Space.gutter + 4.dp,
                            top = 2.dp
                        )
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.media_source_custom_folders),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(
                        start = Space.gutter + 4.dp,
                        top = 12.dp,
                        bottom = 4.dp
                    )
                )
            }

            item {
                UiCard {
                    if (folders.isEmpty()) {
                        FolderEmptyRow()
                    } else {
                        folders.forEachIndexed { index, folder ->
                            FolderRow(
                                folder = folder,
                                index = index,
                                lastIndex = folders.lastIndex,
                                onRemove = {
                                    scope.launch {
                                        settings.setCustomFolders(
                                            folders.filterNot { it.treeUri == folder.treeUri }
                                        )
                                        // 权限与清单分开释放：清单先消失，列表立刻有反馈
                                        settings.releaseFolderPermission(folder.treeUri)
                                    }
                                },
                                onMove = { from, to ->
                                    val mutable = folders.toMutableList()
                                    val item = mutable.removeAt(from)
                                    mutable.add(to, item)
                                    scope.launch { settings.setCustomFolders(mutable) }
                                }
                            )
                            if (index != folders.lastIndex) UiDivider()
                        }
                    }
                }
            }

            item {
                UiHint(stringResource(R.string.media_source_hint))
                if (folders.isEmpty()) {
                    UiHint(stringResource(R.string.media_source_empty_hint))
                }
            }

            if (scanState.running) {
                item {
                    Text(
                        text = if (scanState.total > 0) {
                            stringResource(
                                R.string.media_source_scan_progress,
                                scanState.scanned,
                                scanState.total
                            )
                        } else {
                            stringResource(R.string.media_source_scanning)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            start = Space.gutter + 4.dp,
                            top = 6.dp
                        )
                    )
                }
            }
        }

        BottomActions(
            scanning = scanState.running,
            onScanAll = {
                scope.launch {
                    val count = onRescan()
                    Toast.makeText(
                        context,
                        context.getString(R.string.media_source_scan_done, count),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onAddFolder = { picker.launch(null) }
        )
    }
}

/**
 * 处理 SAF 选目录的结果。
 *
 * 先拿持久化权限再入库：拿不到权限时不能记进清单——记了也会在下次扫描时静默失败，
 * 表现成"明明添加了文件夹却一首歌都没增加"，比直接报错更难排查。
 */
private fun handlePickedFolder(
    context: android.content.Context,
    settings: SettingsRepository,
    current: MediaSourceConfig,
    uri: Uri,
    scope: kotlinx.coroutines.CoroutineScope
) {
    scope.launch {
        val granted = runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }.isSuccess

        if (!granted) {
            Toast.makeText(
                context,
                context.getString(R.string.media_source_permission_failed),
                Toast.LENGTH_SHORT
            ).show()
            return@launch
        }

        val treeUri = uri.toString()
        if (current.containsFolder(treeUri)) {
            Toast.makeText(
                context,
                context.getString(R.string.media_source_folder_exists),
                Toast.LENGTH_SHORT
            ).show()
            return@launch
        }

        val folder = CustomFolder(
            treeUri = treeUri,
            displayName = queryDisplayName(context, uri),
            path = CustomFolder.readablePath(treeUri)
        )
        settings.setCustomFolders(current.customFolders + folder)
        Toast.makeText(
            context,
            context.getString(R.string.media_source_folder_added, folder.displayName),
            Toast.LENGTH_SHORT
        ).show()
    }
}

/** 目录显示名优先问 SAF（用户可能给目录起过别名），失败再按文档 ID 推 */
private fun queryDisplayName(context: android.content.Context, treeUri: Uri): String {
    val fallback = CustomFolder.displayNameOf(treeUri.toString())
    return runCatching {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri)
        )
        context.contentResolver.query(
            docUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
}

@Composable
private fun FolderEmptyRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.media_source_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

/**
 * 文件夹行：图标 + 名称 + 路径 + 移除 + 拖拽手柄。
 *
 * 拖拽用「跨过半个行高就与相邻项交换」而不是跟手位移：文件夹一般不超过十个，
 * 这种交换式排序的视觉反馈已经足够，实现上也不用维护每行的浮动偏移与层级。
 */
@Composable
private fun FolderRow(
    folder: CustomFolder,
    index: Int,
    lastIndex: Int,
    onRemove: () -> Unit,
    onMove: (Int, Int) -> Unit
) {
    val density = LocalDensity.current
    val rowHeightPx = with(density) { ROW_HEIGHT.toPx() }
    var dragAccum by remember(folder.key) { mutableFloatStateOf(0f) }
    var dragging by remember(folder.key) { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .background(
                if (dragging) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                else Color.Transparent
            )
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = AppIcons.folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Size.iconSmall)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                text = folder.displayName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = folder.path,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = stringResource(R.string.media_source_remove),
            style = MaterialTheme.typography.bodyMedium,
            color = DangerText,
            modifier = Modifier
                .clip(RoundedCornerShape(Radius.small))
                .clickable { onRemove() }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(Radius.cover))
                .pointerInput(folder.key, index, lastIndex) {
                    detectDragGestures(
                        onDragStart = {
                            dragging = true
                            dragAccum = 0f
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dragAccum += amount.y
                            val threshold = rowHeightPx / 2f
                            if (dragAccum > threshold && index < lastIndex) {
                                onMove(index, index + 1)
                                dragAccum = 0f
                            } else if (dragAccum < -threshold && index > 0) {
                                onMove(index, index - 1)
                                dragAccum = 0f
                            }
                        },
                        onDragEnd = {
                            dragging = false
                            dragAccum = 0f
                        },
                        onDragCancel = {
                            dragging = false
                            dragAccum = 0f
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.dragHandle,
                contentDescription = stringResource(R.string.media_source_drag_handle),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Size.iconSmall)
            )
        }
    }
}

/** 底部两枚按钮：主操作用实心蓝，次操作用浅底蓝字 */
@Composable
private fun BottomActions(
    scanning: Boolean,
    onScanAll: () -> Unit,
    onAddFolder: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = Space.gutter,
                end = Space.gutter,
                top = 8.dp,
                bottom = LocalBottomInset.current + 12.dp
            )
    ) {
        ActionButton(
            text = stringResource(R.string.media_source_scan_all),
            primary = true,
            enabled = !scanning,
            onClick = onScanAll
        )
        Spacer(Modifier.height(12.dp))
        ActionButton(
            text = stringResource(R.string.media_source_add_folder),
            primary = false,
            enabled = !scanning,
            onClick = onAddFolder
        )
    }
}

@Composable
private fun ActionButton(
    text: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    // 明暗判断走 surface 亮度而不是读设置：本页也可能被系统深色模式带进深色主题
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val container = when {
        primary -> MaterialTheme.colorScheme.primary
        isDark -> SecondaryButtonBgDark
        else -> SecondaryButtonBg
    }.let { if (enabled) it else it.copy(alpha = 0.5f) }
    val contentColor = when {
        primary -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.primary
    }.let { if (enabled) it else it.copy(alpha = 0.6f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ACTION_HEIGHT)
            .clip(RoundedCornerShape(Radius.button))
            .background(container)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = contentColor
        )
    }
}

private val ROW_HEIGHT = 64.dp
private val ACTION_HEIGHT = 52.dp
