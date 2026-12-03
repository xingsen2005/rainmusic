package com.xingsen.rainmusic.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.xingsen.rainmusic.R

/** 导航目标：5 个主 Tab + 详情页回退栈 */
sealed class AppScreen {

    @get:StringRes
    abstract val labelRes: Int

    /** 未选中态图标（线性） */
    abstract val icon: ImageVector

    /** 选中态图标（实心） */
    abstract val iconOn: ImageVector

    object Songs : AppScreen() {
        override val labelRes = R.string.tab_songs
        override val icon = AppIcons.songs
        override val iconOn = AppIcons.songsOn
    }

    object Albums : AppScreen() {
        override val labelRes = R.string.tab_albums
        override val icon = AppIcons.albums
        override val iconOn = AppIcons.albumsOn
    }

    object Playing : AppScreen() {
        override val labelRes = R.string.tab_playing
        override val icon = AppIcons.playing
        override val iconOn = AppIcons.playingOn
    }

    object Artists : AppScreen() {
        override val labelRes = R.string.tab_artists
        override val icon = AppIcons.artists
        override val iconOn = AppIcons.artistsOn
    }

    object Settings : AppScreen() {
        override val labelRes = R.string.tab_settings
        override val icon = AppIcons.settings
        override val iconOn = AppIcons.settingsOn
    }

    companion object {
        /** 以避免 AGP 9 内置 Kotlin 编译器对 companion 常量列表的错误优化 */
        fun tabs(): List<AppScreen> = listOf(Songs, Albums, Playing, Artists, Settings)
    }
}
