package com.xingsen.rainmusic.data

import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.graphics.drawable.IconCompat
import com.xingsen.rainmusic.MainActivity
import com.xingsen.rainmusic.R

/**
 * 桌面长按应用图标弹出的快捷菜单动作。
 *
 * 原型固定 3 项，用户只能调整顺序（按住右侧汉堡菜单拖动），不提供增删：
 * 各 launcher 对动态快捷方式的展示数量上限不同（常见 3~5 个），
 * 开放增删会让"排了序却看不到"变成常态。
 */
enum class ShortcutAction(
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int
) {
    PLAY_PAUSE(R.string.shortcut_play_pause, R.drawable.ic_shortcut_play_pause),
    NEXT(R.string.shortcut_next, R.drawable.ic_shortcut_next),
    SEARCH(R.string.shortcut_search, R.drawable.ic_shortcut_search);

    /** 快捷方式 id 必须稳定：改 id 等于丢弃旧的排序与 launcher 钉住状态 */
    val shortcutId: String get() = "shortcut_${name.lowercase()}"

    fun buildShortcut(context: Context, rank: Int): ShortcutInfoCompat {
        val label = context.getString(labelRes)
        return ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithResource(context, iconRes))
            .setIntent(
                Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .putExtra(EXTRA_ACTION, name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            .setRank(rank)
            .build()
    }

    companion object {
        const val EXTRA_ACTION = "com.xingsen.rainmusic.extra.SHORTCUT_ACTION"

        fun fromName(name: String?): ShortcutAction? = entries.firstOrNull { it.name == name }

        val DefaultOrder: List<ShortcutAction> = entries.toList()
    }
}

/**
 * 快捷菜单持久化配置。
 *
 * [order] 存枚举名序列，顺序即桌面快捷方式的 rank；读盘时补齐缺失项并去重，
 * 防止旧数据或手工改库导致快捷菜单少一项。
 */
data class ShortcutConfig(
    val enabled: Boolean = true,
    val order: List<ShortcutAction> = ShortcutAction.DefaultOrder
) {
    fun sanitized(): ShortcutConfig {
        val known = order.filter { it in ShortcutAction.entries }.distinct()
        return copy(order = known + ShortcutAction.entries.filter { it !in known })
    }

    companion object {
        val Default = ShortcutConfig()
    }
}
