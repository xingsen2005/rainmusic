package com.xingsen.rainmusic.data

import androidx.annotation.StringRes
import com.xingsen.rainmusic.R

/**
 * 「更多操作」弹窗里的菜单项。
 *
 * 这里**只放数据**（设置页用的短标签），弹窗里的实际文案由 UI 层决定——
 * 「艺术家」「专辑」两项在弹窗里要拼上具体名字（`艺术家：xxx`），
 * 「隐藏歌曲」还要根据当前状态在「隐藏 / 取消隐藏」之间切换，
 * 这些都不是一个静态资源能表达的。
 *
 * 枚举顺序 = 首次启动与「恢复默认」时的顺序，与用户给定的默认值一致：
 * 添加至歌单 / 下一首播放 / 艺术家 / 专辑 / 歌曲信息 / 定时停止 /
 * A-B 循环 / 倒放 / 分享 / 隐藏歌曲 / 永久删除。
 *
 * 不在这个枚举里的两个动作——「从该列表中移除」只在自建列表出现，
 * 「新建列表」是「添加至歌单」面板内的一条——它们跟着宿主项走，不单独排序。
 */
enum class MoreAction(@param:StringRes val labelRes: Int) {
    ADD_TO_PLAYLIST(R.string.playlist_add_to),
    PLAY_NEXT(R.string.action_play_next),
    ARTIST(R.string.artist_short),
    ALBUM(R.string.album_short),
    SONG_INFO(R.string.sheet_song_info),
    SLEEP_TIMER(R.string.sheet_sleep_timer),
    AB_LOOP(R.string.ab_loop),
    REVERSE(R.string.action_reverse),
    SHARE(R.string.action_share),
    HIDE_SONG(R.string.action_hide_song),
    DELETE(R.string.action_delete_forever);

    /**
     * 只在**主播放页**的「更多操作」里出现的项。
     *
     * 定时停止、A-B 循环、倒放作用的对象是「当前正在播放的那一首」——定时器与 A-B 区间
     * 是全局播放态，倒放更是把整首歌的波形反写。在列表 / 专辑 / 搜索里点某首歌的「更多操作」，
     * 用户想的是"这首歌"而不是"正在播的歌"：在那儿给出这三项，只会让人以为它们作用于被点的那一首
     * （点了「倒放」却听见另一首歌在倒放，是最容易被当成 bug 的那种）。
     *
     * 这三项仍然参与「更多操作排序」里的顺序与显隐：开启状态下的入口不该忽隐忽现。
     */
    val playerOnly: Boolean
        get() = this == SLEEP_TIMER || this == AB_LOOP || this == REVERSE

    companion object {
        /** 首次启动与「恢复默认设置」时的完整顺序 */
        val DefaultOrder: List<MoreAction> get() = entries.toList()

        fun fromName(name: String?): MoreAction? = entries.firstOrNull { it.name == name }
    }
}

/**
 * 「更多操作」配置：**完整顺序** + **可见集合**，与 [NavConfig] 同一套正交设计。
 *
 * 拆成两个维度的理由也一样：只存"可见顺序"的话，某项被隐藏后它在可见列表里的
 * 位置就丢了，重新打开只能排到末尾。
 */
data class MoreActionsConfig(
    val order: List<MoreAction> = MoreAction.DefaultOrder,
    val visible: Set<MoreAction> = MoreAction.entries.toSet()
) {

    /**
     * 弹窗实际渲染的项，顺序取自 [order]。
     *
     * [fromPlayer] = 这次弹窗是从主播放页打开的吗：只有那里才给"作用于当前播放"的三项
     * （[MoreAction.playerOnly]）。其余入口一律过滤掉，理由见那个属性的注释。
     */
    fun visibleActions(fromPlayer: Boolean = false): List<MoreAction> =
        order.filter { it in visible && (fromPlayer || !it.playerOnly) }

    /** 排序页下方「已隐藏」区 */
    fun hiddenActions(): List<MoreAction> = order.filter { it !in visible }

    /**
     * 读盘兜底：去重、补齐新版本新增的项、**保证至少剩一项**。
     *
     * 全隐藏会得到一个只有标题的空弹窗——用户点开「更多操作」却发现什么都没有，
     * 只能再去设置里找回来。宁可强制保留顺序里的第一项。
     */
    fun sanitized(): MoreActionsConfig {
        val known = order.filter { it in MoreAction.entries }.distinct()
        val fullOrder = known + MoreAction.entries.filter { it !in known }
        val normalized = visible.filter { it in MoreAction.entries }.toSet()
        val safeVisible = if (normalized.isEmpty()) {
            setOf(fullOrder.first())
        } else {
            normalized
        }
        return MoreActionsConfig(order = fullOrder, visible = safeVisible)
    }

    companion object {
        val Default = MoreActionsConfig()
    }
}
