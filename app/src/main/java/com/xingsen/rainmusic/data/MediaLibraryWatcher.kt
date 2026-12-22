package com.xingsen.rainmusic.data

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/**
 * 监听系统媒体库变更（T-LOD-07）：新增 / 删除 / 改标签都会经 ContentObserver 回来，
 * 于是"扫描"从「每次冷启动全表重查」变成「冷启动读缓存 + 运行期增量刷新」。
 *
 * ## 为什么要防抖
 *
 * 复制一张专辑进设备时 MediaStore 会连续发出几十上百条插入通知，一条通知重扫一次全库
 * 会把前台卡死。所以合并成一个 [DEBOUNCE_MS] 窗口：窗口内的多次变更只触发一次重扫。
 *
 * ## 只在有音频权限时注册
 *
 * 没权限时注册了也收不到（系统静默丢弃），还会在授权弹窗期间制造噪音；
 * 授权后 `LibraryViewModel` 会 force 重扫一次，那时再把监听挂上（`ensureRegistered`）。
 */
class MediaLibraryWatcher(
    context: Context,
    private val onChange: suspend () -> Unit
) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var debounceJob: Job? = null
    private var registered = false

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            schedule()
        }
    }

    /**
     * 挂上媒体库监听。
     *
     * 不按"有没有权限"做前置：自定义文件夹（SAF）的用户可能从没给音频权限，
     * 但仍然希望插拔 U 盘后列表能刷新；没权限时系统只是不发这个 URI 的通知，
     * 挂着不会报错也不会耗电。
     */
    fun ensureRegistered() {
        if (registered) return
        runCatching {
            appContext.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                /* notifyForDescendants = */ true,
                observer,
            )
            registered = true
        }
    }

    private fun schedule() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(DEBOUNCE_MS)
            // 防抖到点后把实际重扫丢到 IO 线程，别让主线程去等全库查询
            withContext(Dispatchers.IO) { onChange() }
        }
    }

    fun release() {
        if (registered) {
            runCatching { appContext.contentResolver.unregisterContentObserver(observer) }
            registered = false
        }
        debounceJob?.cancel()
        // 取消整个作用域：debounceJob 之外还可能有正在跑的 onChange
        scope.cancel()
    }

    companion object {
        private const val DEBOUNCE_MS = 1_500L
    }
}
