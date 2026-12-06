package com.xingsen.rainmusic.ui

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 读取并监听系统的"减弱动效"开关。
 *
 * 「设置 → 无障碍 → 移除动画」与开发者选项里的「动画时长缩放」最终都写同一个键
 * `ANIMATOR_DURATION_SCALE`（0 / 0.5 / 1 / 1.5 ...）。取 0 即视为用户要求关掉动画。
 *
 * 为什么必须自己监听而不是依赖 Compose：
 * Compose 的 `Animatable` 会乘这个缩放因子，所以 **tween 类**动画在缩放为 0 时本来就会
 * 瞬间完成、不会卡中间态。但两类东西它管不了：
 * 1. `rememberInfiniteTransition` 的无限动画——缩放为 0 不会让它停，它会持续每帧重绘；
 * 2. 有"动画结束回调"的流程——0ms 下回调与首帧的先后顺序会变。
 *
 * 这两类都由 [com.xingsen.rainmusic.ui.theme.LocalReduceMotion] 显式兜底。
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    var reduce by remember { mutableStateOf(readAnimatorScale(resolver) == 0f) }

    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduce = readAnimatorScale(resolver) == 0f
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduce
}

private fun readAnimatorScale(resolver: ContentResolver): Float =
    runCatching {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
