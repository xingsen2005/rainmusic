package com.xingsen.rainmusic.data.permission

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.ExtraPermissions

/**
 * 权限条目定义。
 *
 * 列表本身**不在代码里硬编码**：真实条目来自 `PackageManager` 读取的 Manifest 声明，
 * 本注册表只负责补「标题 / 用途 / 必需性 / 系统版本区间」这些说明性元数据。
 * 因此后续增删 Manifest 权限时，权限页会自动同步（未配置文案的走兜底）。
 */
data class PermissionDefinition(
    val name: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val purposeRes: Int,
    val required: Boolean,
    val minSdk: Int = 0,
    val maxSdk: Int = Int.MAX_VALUE,
    /** 自定义权限（如 AGP 注入）带 applicationId 前缀，按后缀匹配 */
    val matchBySuffix: Boolean = false
)

/** 页面渲染用的行数据（定义 + 实时授权状态） */
data class PermissionRow(
    val name: String,
    @param:StringRes val titleRes: Int?,
    @param:StringRes val purposeRes: Int?,
    val required: Boolean,
    val granted: Boolean,
    val runTimeRequestable: Boolean,
    val purposeMissing: Boolean
)

object PermissionRegistry {

    private val definitions: List<PermissionDefinition> = listOf(
        PermissionDefinition(
            name = Manifest.permission.READ_MEDIA_AUDIO,
            titleRes = R.string.permission_group_audio,
            purposeRes = R.string.permission_purpose_audio,
            required = true,
            minSdk = Build.VERSION_CODES.TIRAMISU
        ),
        PermissionDefinition(
            name = Manifest.permission.READ_EXTERNAL_STORAGE,
            titleRes = R.string.permission_group_audio,
            purposeRes = R.string.permission_purpose_audio,
            required = true,
            maxSdk = Build.VERSION_CODES.S_V2
        ),
        // 「访问所有文件」不是运行时弹窗权限：走系统单独一页开关（Android 11+），
        // 所以不放进 runtimePermissions，页面上也不给「申请」按钮，只显示状态。
        PermissionDefinition(
            name = Manifest.permission.MANAGE_EXTERNAL_STORAGE,
            titleRes = R.string.permission_group_all_files,
            purposeRes = R.string.permission_purpose_all_files,
            required = false,
            minSdk = Build.VERSION_CODES.R
        ),
        // 「连接互联网」是普通权限（装完即生效），页面只用来如实交代"应用具备联网能力"：
        // 是否真的联网由声明页的「网络」开关决定，所以列成可选。
        PermissionDefinition(
            name = Manifest.permission.INTERNET,
            titleRes = R.string.permission_group_network,
            purposeRes = R.string.permission_purpose_network,
            required = false
        ),
        PermissionDefinition(
            name = Manifest.permission.POST_NOTIFICATIONS,
            titleRes = R.string.permission_group_notification,
            purposeRes = R.string.permission_purpose_notification,
            required = false,
            minSdk = Build.VERSION_CODES.TIRAMISU
        ),
        PermissionDefinition(
            name = Manifest.permission.ACTIVITY_RECOGNITION,
            titleRes = R.string.permission_group_motion,
            purposeRes = R.string.permission_purpose_motion,
            required = false,
            minSdk = Build.VERSION_CODES.Q
        ),
        PermissionDefinition(
            name = Manifest.permission.FOREGROUND_SERVICE,
            titleRes = R.string.permission_group_fgs,
            purposeRes = R.string.permission_purpose_fgs,
            required = true,
            minSdk = Build.VERSION_CODES.P
        ),
        PermissionDefinition(
            name = Manifest.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK,
            titleRes = R.string.permission_group_fgs_media,
            purposeRes = R.string.permission_purpose_fgs_media,
            required = true,
            minSdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ),
        // AGP 为 targetSdk 33+ 自动注入的自定义权限（动态注册广播所需），
        // 用户无法授权/撤销，此处补文案以免显示「用途说明待补充」
        PermissionDefinition(
            name = "DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            titleRes = R.string.permission_group_internal,
            purposeRes = R.string.permission_purpose_internal,
            required = false,
            minSdk = Build.VERSION_CODES.TIRAMISU,
            matchBySuffix = true
        )
    )

    /** 需要在运行时弹窗申请（可被用户拒绝）的权限 */
    private val runtimePermissions = setOf(
        Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.POST_NOTIFICATIONS,
        Manifest.permission.ACTIVITY_RECOGNITION
    )

    /**
     * 解析当前设备实际生效的权限列表。
     *
     * 1. 从 Manifest 声明出发（清单驱动）。
     * 2. 按系统版本区间过滤：`READ_EXTERNAL_STORAGE` 在 API 33+ 由系统自动不列出。
     * 3. 未在注册表配置文案的权限用兜底文案并标记「用途说明待补充」。
     */
    fun resolve(context: Context): List<PermissionRow> {
        val declared = declaredPermissions(context)
        val sdk = Build.VERSION.SDK_INT

        return declared
            .filter { name ->
                val def = definitionFor(name)
                def == null || (sdk >= def.minSdk && sdk <= def.maxSdk)
            }
            .map { name ->
                val def = definitionFor(name)
                PermissionRow(
                    name = name,
                    titleRes = def?.titleRes,
                    purposeRes = def?.purposeRes,
                    required = def?.required ?: false,
                    granted = isGranted(context, name),
                    runTimeRequestable = name in runtimePermissions,
                    purposeMissing = def == null
                )
            }
            .distinctBy { it.name }
            // 按注册表定义顺序展示（与原型一致：音乐与音频在最前）
            .sortedBy { row ->
                definitions.indexOfFirst { definitionFor(row.name)?.name == it.name }
                    .let { if (it < 0) Int.MAX_VALUE else it }
            }
    }

    /** Manifest 中声明的权限（系统已按 maxSdkVersion 过滤过一次，这里再按区间兜底） */
    fun declaredPermissions(context: Context): List<String> = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        info.requestedPermissions?.toList().orEmpty()
    }.getOrDefault(emptyList())

    private fun definitionFor(name: String): PermissionDefinition? =
        definitions.firstOrNull { !it.matchBySuffix && it.name == name }
            ?: definitions.firstOrNull { it.matchBySuffix && name.endsWith(it.name) }

    /**
     * 实时授权状态。
     *
     * 「访问所有文件」不能走 `checkSelfPermission`：它不是运行时权限，永远返回 DENIED，
     * 页面上就会和真实行为打架（歌词能显示，却写着"未允许"）。它的开关在系统单独一页，
     * 状态只能问 `Environment.isExternalStorageManager()`。
     */
    fun isGranted(context: Context, permission: String): Boolean =
        if (permission == Manifest.permission.MANAGE_EXTERNAL_STORAGE) {
            ExtraPermissions.hasAllFilesAccess()
        } else {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }

    /** 未配置文案时，尝试用系统为该权限提供的描述 */
    private fun fallbackPurpose(context: Context, permission: String): String = runCatching {
        val pm = context.packageManager
        val info = pm.getPermissionInfo(permission, 0)
        val desc = info.loadDescription(pm)?.toString().orEmpty()
        desc.ifBlank { context.getString(R.string.permission_purpose_missing) }
    }.getOrDefault(context.getString(R.string.permission_purpose_missing))

    private fun systemLabel(permission: String): String =
        permission.substringAfterLast('.').replace('_', ' ')
}
