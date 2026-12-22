package com.xingsen.rainmusic.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings

/**
 * 「额外权限申请与声明」的两项意愿（原型：额外权限申请与声明.png）。
 *
 * [networkAllowed]：是否允许联网。INTERNET 是普通权限、装完就有，系统不会给用户任何开关，
 * 所以"不许联网"只能靠应用自己守规矩——这里记下用户的意愿，联网功能（在线匹配元数据 /
 * 在线搜索歌词）在实现时先看它。
 *
 * [allFilesRequested]：声明页里「访问所有文件」那一项是不是开着的。它只是"我要申请"的意愿，
 * 真正生效与否看 [ExtraPermissions.hasAllFilesAccess]。
 *
 * [notificationAllowed]：「通知」。关掉之后不申请 POST_NOTIFICATIONS，媒体通知就不会出现，
 * 播放控制只剩应用内那一套（后台仍在播，只是没有系统面板）。
 *
 * [motionAllowed]：「获取设备动作与方向」（ACTIVITY_RECOGNITION）。「摇晃手机」手势靠它，
 * 关掉就不注册传感器——摇晃既不会切歌也不会误触发任何动作。
 *
 * [declared]：声明页是否已经走过一次。首次启动就是靠它判断要不要拦住整个应用。
 */
data class ExtraPermissionConfig(
    val networkAllowed: Boolean = true,
    val allFilesRequested: Boolean = true,
    val notificationAllowed: Boolean = true,
    val motionAllowed: Boolean = true,
    val declared: Boolean = false
) {
    companion object {
        val Default = ExtraPermissionConfig()
    }
}

/**
 * 「访问所有文件」（MANAGE_EXTERNAL_STORAGE）的检测与跳转。
 *
 * 为什么歌词非得要它：Android 13+ 分区存储只放行音频/图片/视频，`.lrc` 是普通文本，
 * 应用以自己 UID 直接 `cat` 会拿到 `Permission denied`（实测）；SAF 授权目录虽然能读，
 * 但每换一个音乐目录就要用户再授权一次，而且权限设置里还得为此单开一个"歌词文件夹"页。
 * 全盘访问把这两件事一次解决：音频同目录的 `.lrc` 直接可读，不需要任何逐目录授权。
 *
 * API 30 以下没有这个权限，`READ_EXTERNAL_STORAGE` 本身就能读同目录文本，视作已具备。
 */
object ExtraPermissions {

    /** 当前是否真的能读应用私有目录之外的文件 */
    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    /**
     * 跳到系统的「所有文件访问」开关。
     *
     * 优先用带包名的那个 Intent：不带包名会落到应用列表，用户还得自己找到本应用。
     * 少数 ROM 不认带包名的写法，退回列表页。**不用 `resolveActivity` 预判**：
     * targetSdk 30+ 的包可见性限制会让它返回 null，明明能跳也判成不能。
     */
    fun openAllFilesSettings(context: Context) {
        val appSpecific = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.fromParts("package", context.packageName, null)
        )
        val started = runCatching { context.startActivity(appSpecific) }.isSuccess
        if (!started) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }
}
