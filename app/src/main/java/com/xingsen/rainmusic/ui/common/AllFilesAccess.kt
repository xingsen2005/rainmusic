package com.xingsen.rainmusic.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xingsen.rainmusic.data.ExtraPermissions

/**
 * 「访问所有文件」当前是否已授权，并在回到前台时自动刷新。
 *
 * 这个权限**没有运行时回调**：申请方式是跳到系统设置页拨开关，用户回来时既没有
 * `onActivityResult` 也没有权限回调。只能靠 `ON_RESUME` 重新问一次系统，
 * 否则用户明明授权了、界面还是"歌词禁用"的样子，得杀进程才生效。
 */
@Composable
fun rememberAllFilesAccess(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ExtraPermissions.hasAllFilesAccess()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = ExtraPermissions.hasAllFilesAccess()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return granted
}

/**
 * 把"回到前台时重查一次权限"这件事抽出来给任意运行时权限用。
 *
 * 运行时权限本可以在申请回调里拿到答案，但用户也可能去系统设置里改——那条路没有回调，
 * 只有 `ON_RESUME`。目前用它的是「获取设备动作与方向」：撤销后「摇晃手机」必须立刻失效，
 * 不能等下次冷启动。
 */
@Composable
fun rememberPermissionGranted(check: () -> Boolean): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(check()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = check()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return granted
}
