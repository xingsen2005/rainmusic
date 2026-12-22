package com.xingsen.rainmusic.data

import androidx.annotation.StringRes
import com.xingsen.rainmusic.R

/**
 * 播放页两侧的快捷功能按钮（上一曲左边 / 下一曲右边各一个）。
 *
 * 与手势配置同构：都是"一个槽位 + 一组可选动作"，但这里只有两个槽位，
 * 且两侧不允许相同——否则用户可以把自己的一侧按钮调成一个已经存在的按钮，
 * 另一侧等于白占位置（见 [QuickButtonConfig.isDuplicate]）。
 */
enum class QuickAction(@get:StringRes val labelRes: Int) {
    /** 切换播放模式（列表循环 → 随机 → 单曲循环 → 列表播放 → 单曲播放） */
    REPEAT(R.string.quick_action_repeat),

    /** 均衡器（当前为纯 UI，音频效果后续接入） */
    EQUALIZER(R.string.quick_action_equalizer),

    /** 静音开关：走播放器音量，进度继续走 */
    MUTE(R.string.quick_action_mute),

    /**
     * 暗黑模式开关：浅色 ⇄ 深色。
     *
     * **已从快捷按钮候选里移除**（规格稿 §23.20）：主题切换挪到设置页右上角，
     * 播放页不再占掉一个侧边快捷位。
     *
     * 枚举项**保留**而不是删掉——存量配置里存的就是这个名字（`"DARK_MODE"`），
     * 删掉会让 `fromName` 直接认不出、读取时回落成默认值（虽然也是安全值，
     * 但用户明明选过静音按钮，存盘后却变回循环模式，属于"配置自己走样"）。
     * 真正的拦截在两处：[selectableInQuickButton]（不进候选列表）与
     * [QuickButtonConfig.sanitized]（存量值读进来就换成安全值）。
     */
    DARK_MODE(R.string.quick_action_dark_mode),

    /** 更多操作弹层 */
    MORE(R.string.quick_action_more);

    /**
     * 能不能出现在快捷按钮的候选列表里。
     *
     * 「暗黑模式」不是一个"快捷动作"，而是一个**设置项入口**——它已经搬到设置页右上角（§23.20），
     * 留在候选列表里只会让用户把它配到播放页，然后发现那里根本没有主题切换。
     */
    val selectableInQuickButton: Boolean get() = this != DARK_MODE

    companion object {
        fun fromName(name: String?): QuickAction? = entries.firstOrNull { it.name == name }
    }
}

/** 快捷按钮的持久化配置（默认与原型一致：左边循环、右边更多操作） */
data class QuickButtonConfig(
    val enabled: Boolean = true,
    val left: QuickAction = QuickAction.REPEAT,
    val right: QuickAction = QuickAction.MORE
) {
    /**
     * 落盘前 / 读盘后的统一清洗，两条规则：
     *
     * 1. **「暗黑模式」不再是候选**（§23.20）——存量配置里存了它的，换成安全值，
     *    否则播放页会出现一个"点了没反应"的按钮；
     * 2. **两侧撞车**时回退默认，避免出现两个一模一样的按钮。
     */
    fun sanitized(): QuickButtonConfig {
        val safeLeft = if (left == QuickAction.DARK_MODE) QuickAction.REPEAT else left
        val safeRight = if (right == QuickAction.DARK_MODE) QuickAction.MORE else right
        if (safeLeft == safeRight) {
            val other = QuickAction.entries.first { it != safeLeft && it.selectableInQuickButton }
            return copy(left = safeLeft, right = other)
        }
        return copy(left = safeLeft, right = safeRight)
    }

    val isDuplicate: Boolean get() = left == right

    companion object {
        val Default = QuickButtonConfig()
    }
}
