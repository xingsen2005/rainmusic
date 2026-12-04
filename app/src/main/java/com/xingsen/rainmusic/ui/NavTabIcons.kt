package com.xingsen.rainmusic.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.xingsen.rainmusic.data.NavTab

/**
 * 底栏 Tab 的图标映射。
 *
 * 放在 UI 层而不是塞进 [NavTab] 枚举：枚举在 data 包里，被 SettingsRepository 用来
 * 持久化，若带上 ImageVector 就会让 data 层反向依赖 Compose。
 *
 * 命名沿用 [AppIcons] 的约定：`icon` 是未选中（线性），`iconOn` 是选中（实心）。
 */
val NavTab.icon: ImageVector
    get() = when (this) {
        NavTab.SONGS -> AppIcons.songs
        NavTab.ALBUMS -> AppIcons.albums
        NavTab.PLAYING -> AppIcons.playing
        NavTab.ARTISTS -> AppIcons.artists
        NavTab.SETTINGS -> AppIcons.settings
        NavTab.FAVORITES -> AppIcons.favorites
        NavTab.STATS -> AppIcons.stats
        NavTab.HIDDEN -> AppIcons.hiddenSongs
        NavTab.GENRES -> AppIcons.genres
    }

val NavTab.iconOn: ImageVector
    get() = when (this) {
        NavTab.SONGS -> AppIcons.songsOn
        NavTab.ALBUMS -> AppIcons.albumsOn
        NavTab.PLAYING -> AppIcons.playingOn
        NavTab.ARTISTS -> AppIcons.artistsOn
        NavTab.SETTINGS -> AppIcons.settingsOn
        NavTab.FAVORITES -> AppIcons.favoritesOn
        NavTab.STATS -> AppIcons.statsOn
        NavTab.HIDDEN -> AppIcons.hiddenSongsOn
        NavTab.GENRES -> AppIcons.genresOn
    }
