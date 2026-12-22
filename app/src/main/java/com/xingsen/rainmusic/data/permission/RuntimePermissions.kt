package com.xingsen.rainmusic.data.permission

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * 运行时权限的"要申请哪几个 / 现在有没有"。
 *
 * 抽出来的原因：这两件事现在有**两个发起方**——首次启动的「额外权限申请与声明」页，
 * 以及次次启动的 `MainActivity`。两边各抄一份版本判断，迟早会对不上
 * （比如 13+ 忘了申请通知权限，用户就永远收不到媒体通知）。
 */
object RuntimePermissions {

    /** 读音乐库所需的那一个（33+ 是 READ_MEDIA_AUDIO，之前是 READ_EXTERNAL_STORAGE） */
    fun audioPermission(sdk: Int): String =
        if (sdk >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    /**
     * 一次性申请的完整清单。
     *
     * Android 9 及以下额外要写权限：「永久删除」在那几版没有系统确认框，只能直删。
     * 33+ 带上通知权限：媒体通知是播放服务的可见入口，不给就等于后台播放没有痕迹。
     * 29+ 带上「获取设备动作与方向」：没有它「摇晃手机」不能注册传感器。
     *
     * [includeNotification] / [includeMotion] 由声明页那两个开关决定：用户明确关掉的，
     * 就不该在「开始使用」之后还弹一个系统对话框去问。
     */
    fun required(
        sdk: Int = Build.VERSION.SDK_INT,
        includeNotification: Boolean = true,
        includeMotion: Boolean = true
    ): Array<String> {
        val list = mutableListOf<String>()
        when {
            sdk >= Build.VERSION_CODES.TIRAMISU -> list += Manifest.permission.READ_MEDIA_AUDIO
            sdk <= Build.VERSION_CODES.P -> {
                list += Manifest.permission.READ_EXTERNAL_STORAGE
                list += Manifest.permission.WRITE_EXTERNAL_STORAGE
            }
            else -> list += Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (includeNotification && sdk >= Build.VERSION_CODES.TIRAMISU) {
            list += Manifest.permission.POST_NOTIFICATIONS
        }
        if (includeMotion && sdk >= Build.VERSION_CODES.Q) {
            list += Manifest.permission.ACTIVITY_RECOGNITION
        }
        return list.toTypedArray()
    }

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, audioPermission(Build.VERSION.SDK_INT)) ==
            PackageManager.PERMISSION_GRANTED

    /** 33 以下没有通知权限（默认允许），一律按"有"处理，避免界面永远显示关闭 */
    fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** 29 以下没有 ACTIVITY_RECOGNITION（传感器本来就不要权限），同样按"有"处理 */
    fun hasMotionPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
}
