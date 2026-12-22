package com.xingsen.rainmusic.ui.settings

import com.xingsen.rainmusic.R
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xingsen.rainmusic.data.permission.PermissionRegistry
import com.xingsen.rainmusic.data.permission.PermissionRow
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AppButton
import com.xingsen.rainmusic.ui.common.AppButtonVariant
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.GlassBackButton
import com.xingsen.rainmusic.ui.common.TrackedLazyColumn
import com.xingsen.rainmusic.ui.common.backButtonAnchor
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.theme.ConfirmText
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.ui.theme.WarningText
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.Motion

private val GrantedColor = ConfirmText
// 原 #E07C24 对白底仅 2.6:1，小字号几乎看不清；改用更深的琥珀色
private val WarningColor = WarningText

/**
 * 权限申请与使用情况说明。
 *
 * 条目来自 Manifest 声明（清单驱动），每项显示实时授权状态；
 * 从系统设置返回或页面重新可见时自动刷新；脚注按实际条目动态生成。
 */
@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshKey by remember { mutableIntStateOf(0) }

    val rows = remember(refreshKey) { PermissionRegistry.resolve(context) }

    // 从系统设置返回（ON_RESUME）时刷新授权状态
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshKey++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshKey++ }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.permissions_title), onBack = onBack)

        TrackedLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues( top = 4.dp, bottom = LocalBottomInset.current + 8.dp )
        ) {
            item {
                FloatingSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.gutter, vertical = 5.dp),
                    shape = RoundedCornerShape(Radius.card),
                    shadow = Elevation.card
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        rows.forEachIndexed { index, row ->
                            PermissionItem(
                                row = row,
                                onRequest = {
                                    if (row.runTimeRequestable) {
                                        requestPermission.launch(row.name)
                                    } else {
                                        openAppSettings(context)
                                    }
                                }
                            )
                            if (index != rows.lastIndex) {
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

            item {
                AppButton(
                    text = stringResource(R.string.permission_go_settings),
                    variant = AppButtonVariant.Primary,
                    fillWidth = true,
                    onClick = { openAppSettings(context) },
                    modifier = Modifier.padding(horizontal = Space.gutter, vertical = 10.dp)
                )
            }

            item {
                Column(modifier = Modifier.padding(horizontal = Space.gutter, vertical = 4.dp)) {
                    rememberFootnotes(rows).forEachIndexed { index, note ->
                        Text(
                            text = "${index + 1}、$note",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun PermissionItem(row: PermissionRow, onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Size.rowMinHeight)
            .clickable(enabled = !row.granted, onClick = onRequest)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = row.titleRes?.let { stringResource(it) }
                    ?: stringResource(R.string.permission_group_audio),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(if (row.required) R.string.permission_required else R.string.permission_optional),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp)
            )
            Spacer(Modifier.weight(1f))
            StatusBadge(granted = row.granted)
        }

        Text(
            text = row.purposeRes?.let { stringResource(it) }
                ?: stringResource(R.string.permission_purpose_missing),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )

        if (row.purposeMissing) {
            Text(
                text = stringResource(R.string.permission_purpose_todo),
                style = MaterialTheme.typography.labelSmall,
                color = WarningColor,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .background(
                        color = WarningColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(Radius.cover)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun StatusBadge(granted: Boolean) {
    val color = if (granted) GrantedColor else WarningColor
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = stringResource(if (granted) R.string.action_granted else R.string.action_denied),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

/** 顶部栏：白色圆形返回键 + 标题（与详情页一致） */
@Composable
fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 首次启动的「额外权限声明」是整页拦截，没有"上一级"可退：
     * 画出返回箭头会让用户去点一个没有反应的按钮（点了就退出应用更糟）。
     */
    showBack: Boolean = true,
    /**
     * 右上角动作槽（§23.20 的主题入口就挂这里）。
     *
     * 做成槽位而不是为每个页面各写一个顶栏：顶栏是全项目 15 处共用的结构，
     * 右侧要放东西时**每处都自己塞**的话，很快就会变成"有的页面有、有的没有"。
     * 这里只开一个口子，具体放什么由调用方决定。
     */
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 视觉是 40dp 圆钮，但点击区扩到 48dp（触控目标下限），图标仍居中。
        //
        // 按压反馈走"光学件变亮 + 去霜 + 轻微收缩"，不用 M3 涟漪：涟漪是实心色块，
        // 压在磨砂玻璃上会显脏（两种材质语言打架）。
        // **实现只有一份**：`GlassBackButton`（设置页 15 处 + 资料库 4 页共用）。
        // 原来这里自己写了一套 0.92 的，与 §18 裁定的 0.94 不一致，已随抽取一并统一。
        if (showBack) {
            GlassBackButton(onClick = onBack)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(start = 10.dp)
                .weight(1f)
        )
        actions()
    }
}

private fun openAppSettings(context: android.content.Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/**
 * 脚注按实际条目动态生成（决策：删除原型中 WLAN / 在线歌词 / 备案等不适用说明）。
 * 标题在 Composable 上下文里先解析好再传入，避免普通函数里调用 stringResource。
 */
@Composable
private fun rememberFootnotes(rows: List<PermissionRow>): List<String> {
    val none = stringResource(R.string.permission_none_declared)
    val count = stringResource(R.string.permission_count, rows.size)
    val privacy = stringResource(R.string.permission_privacy_note)
    val revoke = stringResource(R.string.permission_revoke_note)
    val fallbackTitle = stringResource(R.string.permission_group_audio)

    // Compose 编译器不允许在 lambda 里调 stringResource，用 for 循环在 Composable 作用域内逐个解析
    val titles = mutableListOf<String>()
    for (row in rows) {
        titles += row.titleRes?.let { stringResource(it) } ?: fallbackTitle
    }
    if (rows.isEmpty()) return listOf(none)

    val required = mutableListOf<String>()
    val optional = mutableListOf<String>()
    val serviceTitles = mutableListOf<String>()
    for (i in rows.indices) {
        val row = rows[i]
        if (row.required) required += titles[i] else optional += titles[i]
        if (!row.runTimeRequestable &&
            (row.titleRes == R.string.permission_group_fgs ||
                row.titleRes == R.string.permission_group_fgs_media)
        ) serviceTitles += titles[i]
    }

    // stringResource 必须在 Composable 作用域直接调用，先按分支取到带参数的完整文案
    val requiredText = if (required.isNotEmpty())
        stringResource(R.string.permission_required_list, required.distinct().joinToString("、")) else ""
    val optionalText = if (optional.isNotEmpty())
        stringResource(R.string.permission_optional_list, optional.distinct().joinToString("、")) else ""
    val serviceText = if (serviceTitles.isNotEmpty())
        stringResource(R.string.permission_service_note, serviceTitles.distinct().joinToString("、")) else ""

    val notes = mutableListOf<String>()
    notes += count + requiredText + optionalText
    if (serviceText.isNotEmpty()) notes += serviceText
    notes += privacy
    notes += revoke
    return notes
}
