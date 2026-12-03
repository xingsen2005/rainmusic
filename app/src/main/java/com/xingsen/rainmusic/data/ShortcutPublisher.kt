package com.xingsen.rainmusic.data

import android.content.Context
import androidx.core.content.pm.ShortcutManagerCompat

/**
 * 动态快捷方式发布器。
 *
 * 用 androidx.core 的 ShortcutManagerCompat 而不是平台 ShortcutManager：
 * minSdk 24 早于快捷方式引入的 25，Compat 会在低版本上自动降级为 no-op。
 *
 * 只操作 dynamic shortcuts，不碰 pinned shortcuts——用户手动钉在桌面的图标
 * 属于 launcher 的数据，App 不该越权清除。
 */
object ShortcutPublisher {

    fun publish(context: Context, config: ShortcutConfig) {
        if (!config.enabled) {
            ShortcutManagerCompat.removeAllDynamicShortcuts(context)
            return
        }
        val shortcuts = config.sanitized().order.mapIndexed { rank, action ->
            action.buildShortcut(context, rank)
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }
}
