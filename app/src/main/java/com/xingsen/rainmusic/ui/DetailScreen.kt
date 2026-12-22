package com.xingsen.rainmusic.ui

/**
 * 详情页路由（压入回退栈，返回键逐层弹出）。
 *
 * 注意：这里用普通 `object` 而非 `data object`——AGP 9 内置 Kotlin 编译器在
 * companion/常量折叠场景下对 `data object` 有缺陷（T03 已实测触发 NPE）。
 */
sealed class DetailScreen {
    data class AlbumDetail(val albumId: Long) : DetailScreen()
    data class ArtistDetail(val artistId: Long) : DetailScreen()
    data class GenreDetail(val genreId: Long, val name: String) : DetailScreen()
    object Search : DetailScreen()

    // 设置子系统页面（不显示迷你播放条，保持原型的纯净版式）
    object SettingsPermissions : DetailScreen()
    object SettingsLicenses : DetailScreen()
    object SettingsAbout : DetailScreen()
    object SettingsGesture : DetailScreen()
    object SettingsUi : DetailScreen()
    /** 界面语言整页选择：从「界面设置」进入，右上角确认后落盘并重建 Activity */
    object SettingsLanguage : DetailScreen()
    object SettingsVisualEffects : DetailScreen()
    object SettingsMediaSource : DetailScreen()
    object SettingsQuickButtons : DetailScreen()
    object SettingsShortcuts : DetailScreen()
    object SettingsBottomBar : DetailScreen()
    object SettingsMoreActions : DetailScreen()
    object SettingsAudio : DetailScreen()

    /**
     * 均衡器：虽然从播放页进入（属播放子系统），但版式是整页的工具页，
     * 底部同样不压迷你播放条，所以和设置子页归到同一类。
     */
    object Equalizer : DetailScreen()

    /** 是否隐藏迷你播放条（设置子页 + 均衡器这类整页工具页） */
    val hidesMiniPlayer: Boolean
        get() = this is SettingsPermissions || this is SettingsLicenses ||
            this is SettingsAbout || this is SettingsGesture ||
            this is SettingsUi || this is SettingsLanguage ||
            this is SettingsVisualEffects ||
            this is SettingsQuickButtons ||
            this is SettingsShortcuts || this is SettingsBottomBar ||
            this is SettingsMoreActions ||
            this is SettingsAudio || this is SettingsMediaSource ||
            this is Equalizer
}
