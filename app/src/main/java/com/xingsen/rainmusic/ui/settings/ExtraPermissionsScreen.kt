package com.xingsen.rainmusic.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.ExtraPermissionConfig
import com.xingsen.rainmusic.data.ExtraPermissions
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.data.permission.RuntimePermissions
import com.xingsen.rainmusic.ui.common.AppButton
import com.xingsen.rainmusic.ui.common.AppSwitch
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.trackVerticalScroll
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 额外权限申请与声明（原型：额外权限申请与声明.png）。
 *
 * 四个开关都是**声明意向 + 申请入口**，开了才会去要，已经拿到系统授权的显示为开：
 * - 「网络」：INTERNET 是普通权限，装完就有，系统不给用户开关。这里关掉之后，
 *   应用自己不再联网（在线匹配元数据 / 在线搜索歌词实现时才看这个值）。
 * - 「访问所有文件」：勾着才有必要去申请；真正生效与否由系统那侧决定，页面打开时
 *   用 [ExtraPermissions.hasAllFilesAccess] 对齐实时状态。
 * - 「通知」：关掉就不申请 POST_NOTIFICATIONS，系统通知栏不会有播放面板，
 *   播放控制只剩应用内那一套。
 * - 「获取设备动作与方向」：关掉就不申请 ACTIVITY_RECOGNITION，「摇晃手机」手势不注册传感器。
 *
 * 只有一个入口了（设置里那一项已移除：系统设置本身就能改权限，应用内再挂一个只是重复）：
 * 首次启动流程的第二页。上一级是欢迎页，所以返回键是**退回欢迎页**而不是退出应用；
 * 点「开始使用」才落盘并落到主界面。
 */
@Composable
fun ExtraPermissionsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit,
    /**
     * 点「开始使用」之后：落盘已经完成，剩下"先弹权限弹窗还是先跳系统设置页"由宿主决定。
     * 顺序很要紧——两个弹窗同时发起时，系统设置的 Activity 会把权限弹窗顶掉。
     */
    onConfirm: (ExtraPermissionConfig) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // 读不到存档就不画开关：先按默认值画一遍再改，会看到开关自己弹一下
    // （「高级视觉动效」滑块那次回落是同一类问题）
    val loaded by settings.state
        .map { it as SettingsUiState? }
        .collectAsStateWithLifecycle(initialValue = null)
    val state = loaded
    if (state == null) {
        Box(modifier = modifier.fillMaxSize())
        return
    }

    val config = state.extraPermissions
    var networkAllowed by remember(config) { mutableStateOf(config.networkAllowed) }
    // 已经拿到系统授权的必须显示为开，否则会出现"明明给了权限却关着"的自相矛盾
    var allFilesRequested by remember(config) {
        mutableStateOf(config.allFilesRequested || ExtraPermissions.hasAllFilesAccess())
    }
    var notificationAllowed by remember(config) {
        mutableStateOf(config.notificationAllowed || RuntimePermissions.hasNotificationPermission(context))
    }
    var motionAllowed by remember(config) {
        mutableStateOf(config.motionAllowed || RuntimePermissions.hasMotionPermission(context))
    }

    fun confirm() {
        val config = ExtraPermissionConfig(
            networkAllowed = networkAllowed,
            allFilesRequested = allFilesRequested,
            notificationAllowed = notificationAllowed,
            motionAllowed = motionAllowed,
            declared = true
        )
        // NonCancellable：写盘之后 declared 立刻变 true，首次启动那道闸门会把这整页从组合里抽走，
        // 页面自己 rememberCoroutineScope() 的协程跟着被取消 —— 正好卡在"写完了还没申请权限"
        // 这一帧时，用户就只看到主界面，永远等不到「所有文件访问」那一步。
        scope.launch {
            withContext(NonCancellable) {
                settings.setExtraPermissions(config)
                onConfirm(config)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.settings_extra_permissions),
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .trackVerticalScroll()
                .padding(top = 4.dp, bottom = 12.dp)
        ) {
            PermissionSwitchCard(
                title = stringResource(R.string.extra_network_title),
                checked = networkAllowed,
                onCheckedChange = { networkAllowed = it },
                description = stringResource(R.string.extra_network_purpose)
            )
            PermissionSwitchCard(
                title = stringResource(R.string.extra_all_files_title),
                checked = allFilesRequested,
                onCheckedChange = { allFilesRequested = it },
                description = stringResource(R.string.extra_all_files_purpose)
            )
            PermissionSwitchCard(
                title = stringResource(R.string.permission_group_notification),
                checked = notificationAllowed,
                onCheckedChange = { notificationAllowed = it },
                description = stringResource(R.string.extra_notification_purpose)
            )
            PermissionSwitchCard(
                title = stringResource(R.string.extra_motion_title),
                checked = motionAllowed,
                onCheckedChange = { motionAllowed = it },
                description = stringResource(R.string.extra_motion_purpose)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = Space.gutter,
                    end = Space.gutter,
                    bottom = LocalBottomInset.current + 12.dp
                )
        ) {
            Text(
                text = stringResource(R.string.extra_permissions_note),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            )
            AppButton(
                text = stringResource(R.string.extra_permissions_start),
                fillWidth = true,
                onClick = { confirm() }
            )
        }
    }
}

/**
 * 一张卡片 + 卡片外的一句用途说明。
 *
 * 说明**不放进卡片里**：原型就是这么排的；长段说明塞进卡片会把 48dp 的行高撑成一块厚板，
 * 两个开关就成了两块大砖。放在卡片下方用小一号的灰字，读起来像注释，
 * 也不会和可点的行抢注意力。
 */
@Composable
private fun PermissionSwitchCard(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String
) {
    FloatingSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.gutter, vertical = 5.dp),
        shape = RoundedCornerShape(Radius.card),
        shadow = Elevation.card
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Size.rowMinHeight)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            AppSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
    Text(
        text = description,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = Space.gutter + 4.dp,
            end = Space.gutter + 4.dp,
            top = 2.dp,
            bottom = 8.dp
        )
    )
}
