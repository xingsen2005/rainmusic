package com.xingsen.rainmusic.data

import androidx.annotation.StringRes
import com.xingsen.rainmusic.R

/**
 * 底栏 Tab 的领域枚举。
 *
 * 这里**只放数据**（文案资源 + 能否隐藏），图标属于 UI 关注点，由
 * `ui/NavTabIcons.kt` 映射——否则 data 层就要反向依赖 Compose 的 ImageVector。
 *
 * [canHide] 有两项为 false，因为隐藏它们等于切断入口：
 * - 「正在播放」是播放控制中枢，隐藏后没有任何入口回到播放页（迷你播放条只在详情页出现）；
 * - 「设置」是全部偏好项的唯一入口，隐藏后用户再也改不回来。
 * 这条约束在 [NavConfig.sanitized] 里还会再兜一次，防止旧数据或手工改库把它们藏掉。
 * 注意 canHide=false 只禁止"拖到下方隐藏"，不禁止排序——用户仍可调整它们的先后。
 */
enum class NavTab(
    @param:StringRes val labelRes: Int,
    val canHide: Boolean = true
) {
    SONGS(R.string.tab_songs),
    ALBUMS(R.string.tab_albums),
    PLAYING(R.string.tab_playing, canHide = false),
    ARTISTS(R.string.tab_artists),
    SETTINGS(R.string.tab_settings, canHide = false),
    FAVORITES(R.string.tab_favorites),
    STATS(R.string.tab_stats),
    HIDDEN(R.string.tab_hidden),
    GENRES(R.string.tab_genres);

    companion object {
        /** 首次启动与「恢复默认设置」时的完整顺序 */
        val DefaultOrder: List<NavTab> get() = entries.toList()

        /** 首次启动只展示原有的 5 项，新增的 4 项默认收在排序页下方 */
        val DefaultVisible: Set<NavTab> get() = setOf(SONGS, ALBUMS, PLAYING, ARTISTS, SETTINGS)

        fun fromName(name: String?): NavTab? = entries.firstOrNull { it.name == name }
    }
}

/**
 * 底栏配置：**完整顺序** + **可见集合** 两个正交维度。
 *
 * 为什么不用「只存可见顺序」：把某项拖到下方隐藏后，它在可见列表里的位置就丢了，
 * 再拖回来只能排到末尾。拆成 order / visible 后，隐藏只是从集合里移除，
 * 顺序仍然保留，拖回时就能插回原位。
 */
data class NavConfig(
    val order: List<NavTab> = NavTab.DefaultOrder,
    val visible: Set<NavTab> = NavTab.DefaultVisible
) {

    /** 底栏实际渲染的项，顺序取自 [order]；不可隐藏项无视 [visible] 强制出现 */
    fun visibleTabs(): List<NavTab> = order.filter { it in visible || !it.canHide }

    /** 排序页下方「未在底栏展示」区 */
    fun hiddenTabs(): List<NavTab> = order.filter { it !in visible && it.canHide }

    /**
     * 读盘兜底：去重、补齐缺失项（新版本新增 Tab 时老用户也能看到它们）、
     * 把不可隐藏项塞回可见集合。
     */
    fun sanitized(): NavConfig {
        val known = order.filter { it in NavTab.entries }.distinct()
        val fullOrder = known + NavTab.entries.filter { it !in known }
        val forced = NavTab.entries.filter { !it.canHide }.toSet()
        val normalizedVisible = visible.filter { it in NavTab.entries }.toSet() + forced
        return NavConfig(order = fullOrder, visible = normalizedVisible)
    }

    /** 切到该项的显示/隐藏状态，返回新配置 */
    fun withVisible(tab: NavTab, visibleNow: Boolean): NavConfig = if (!tab.canHide) {
        this
    } else {
        copy(visible = if (visibleNow) visible + tab else visible - tab)
    }

    companion object {
        val Default = NavConfig()
    }
}
