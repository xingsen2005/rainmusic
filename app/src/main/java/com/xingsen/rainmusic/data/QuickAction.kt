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

    /** 暗黑模式开关：浅色 ⇄ 深色 */
    DARK_MODE(R.string.quick_action_dark_mode),

    /** 更多操作弹层 */
    MORE(R.string.quick_action_more);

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
    /** 两侧撞车时回退默认，避免出现两个一模一样的按钮 */
    fun sanitized(): QuickButtonConfig =
        if (left == right) copy(right = QuickAction.entries.first { it != left }) else this

    val isDuplicate: Boolean get() = left == right

    companion object {
        val Default = QuickButtonConfig()
    }
}
