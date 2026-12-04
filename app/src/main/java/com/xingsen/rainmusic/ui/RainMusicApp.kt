package com.xingsen.rainmusic.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xingsen.rainmusic.data.FavoritesRepository
import com.xingsen.rainmusic.data.HiddenSongsRepository
import com.xingsen.rainmusic.data.NavTab
import com.xingsen.rainmusic.data.PlayStatsRepository
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.data.ShortcutPublisher
import com.xingsen.rainmusic.data.gesture.GestureAction
import com.xingsen.rainmusic.data.gesture.GestureId
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.gesture.LocalGestureBindings
import com.xingsen.rainmusic.ui.gesture.ShakeDetector
import com.xingsen.rainmusic.ui.gesture.runGestureAction
import com.xingsen.rainmusic.ui.library.AlbumDetailScreen
import com.xingsen.rainmusic.ui.library.AlbumListScreen
import com.xingsen.rainmusic.ui.library.ArtistDetailScreen
import com.xingsen.rainmusic.ui.library.ArtistListScreen
import com.xingsen.rainmusic.ui.library.FavoritesScreen
import com.xingsen.rainmusic.ui.library.GenreDetailScreen
import com.xingsen.rainmusic.ui.library.GenreListScreen
import com.xingsen.rainmusic.ui.library.HiddenSongsScreen
import com.xingsen.rainmusic.ui.library.SearchScreen
import com.xingsen.rainmusic.ui.library.SongListScreen
import com.xingsen.rainmusic.ui.library.StatsScreen
import com.xingsen.rainmusic.ui.player.EqualizerScreen
import com.xingsen.rainmusic.ui.player.MoreActionsSheet
import com.xingsen.rainmusic.ui.player.PlayerScreen
import com.xingsen.rainmusic.ui.settings.AboutScreen
import com.xingsen.rainmusic.ui.settings.BottomBarOrderScreen
import com.xingsen.rainmusic.ui.settings.GestureSettingsScreen
import com.xingsen.rainmusic.ui.settings.LicensesScreen
import com.xingsen.rainmusic.ui.settings.LongPressShortcutsScreen
import com.xingsen.rainmusic.ui.settings.PermissionsScreen
import com.xingsen.rainmusic.ui.settings.QuickButtonSettingsScreen
import com.xingsen.rainmusic.ui.settings.SettingsScreen
import com.xingsen.rainmusic.ui.settings.UiSettingsScreen
import com.xingsen.rainmusic.ui.theme.RainMusicTheme
import com.xingsen.rainmusic.ui.theme.resolveDark
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch

/**
 * 应用根 Composable：主 Tab 导航 + 详情页回退栈 + 全局弹窗。
 *
 * 导航模型：
 * - 主 Tab 由 [NavTab] 表示（数量由用户配置决定，1~9 个），状态在 Tab 间共享（[currentTab]）。
 * - 详情页（专辑/艺术家/搜索/设置子页）压入 [detailStack]，返回键逐层弹出。
 * - 详情页展示底部迷你播放条，主 Tab 展示白色胶囊导航（与原型一致）。
 *
 * 手势：绑定表在这里订阅一次并通过 [LocalGestureBindings] 下发；「摇晃手机」是唯一
 * 跨全部页面生效的手势，所以检测器挂在根节点，不论当前在哪个 Tab 都能响应。
 */
@Composable
fun RainMusicApp(
    controller: PlaybackController,
    initialDetail: DetailScreen? = null,
    shortcutTick: Long = 0L
) {
    val library: LibraryViewModel = viewModel()
    val context = LocalContext.current
    val favorites = remember { FavoritesRepository(context) }
    val hidden = remember { HiddenSongsRepository(context) }
    val stats = remember { PlayStatsRepository(context) }
    val settings = remember { SettingsRepository(context) }
    val timer = remember { SleepTimerController() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { library.loadLibrary() }

    // 外观偏好（跟随系统 / 浅色 / 深色）与底栏配置都要最先读到：底栏可见项决定了
    // currentTab 的合法取值，晚读会让"当前 Tab 已被隐藏"的瞬间渲染出空页面
    val settingsState by settings.state.collectAsStateWithLifecycle(SettingsUiState())
    val visibleTabs = remember(settingsState.nav) { settingsState.nav.sanitized().visibleTabs() }

    var currentTab by remember { mutableStateOf(visibleTabs.firstOrNull() ?: NavTab.SONGS) }
    val detailStack = remember { mutableStateListOf<DetailScreen>() }
    var moreSheetSong by remember { mutableStateOf<Song?>(null) }

    // 桌面快捷方式要直达的页面（目前只有"搜索"）。
    // 清空栈而不是只压栈：用户可能正停在任意层级，快捷方式的语义是"直接带我去那里"。
    // tick 变化保证连续点同一个快捷方式也能再次触发。
    LaunchedEffect(shortcutTick) {
        if (shortcutTick > 0L && initialDetail != null) {
            detailStack.clear()
            detailStack.add(initialDetail)
        }
    }

    // 手势绑定：设置页改动后这里整体重组一次（staticCompositionLocalOf 的特性），
    // 播放页与三个列表页通过 LocalGestureBindings 直接读取，不必逐层传参
    val gestureBindings by settings.gestures.collectAsStateWithLifecycle(
        initialValue = GestureId.defaults()
    )
    val shakeAction = gestureBindings[GestureId.SHAKE] ?: GestureAction.NONE

    val albums by library.albums.collectAsStateWithLifecycle()
    val artists by library.artists.collectAsStateWithLifecycle()
    val genres by library.genres.collectAsStateWithLifecycle()
    val hiddenIds by library.hiddenIds.collectAsStateWithLifecycle()

    fun pushDetail(detail: DetailScreen) {
        detailStack.add(detail)
    }

    fun popDetail() {
        if (detailStack.isNotEmpty()) detailStack.removeAt(detailStack.lastIndex)
    }

    // 返回键：先关弹窗，再弹详情栈
    BackHandler(enabled = moreSheetSong != null) { moreSheetSong = null }
    BackHandler(enabled = moreSheetSong == null && detailStack.isNotEmpty()) { popDetail() }

    val topDetail = detailStack.lastOrNull()

    // 用户把当前 Tab 隐藏掉之后，停在那个页面等于没有任何入口回来 —— 立刻回落到第一个
    LaunchedEffect(visibleTabs) {
        if (currentTab !in visibleTabs) currentTab = visibleTabs.firstOrNull() ?: NavTab.SONGS
    }

    val systemInDark = isSystemInDarkTheme()
    val darkTheme = settingsState.themeMode.resolveDark(systemInDark)

    // 开关或顺序变化后重新发布动态快捷方式。语言切换会重建 Activity 并重跑这里，
    // setDynamicShortcuts 是幂等的，重复发布不会在桌面生成重复图标。
    LaunchedEffect(settingsState.shortcuts) {
        ShortcutPublisher.publish(context, settingsState.shortcuts)
    }

    // 状态栏 / 导航栏图标的明暗必须跟着主题走：enableEdgeToEdge 只在启动时按系统配置决定一次，
    // 用户在设置里选「深色」而系统是浅色时，深色底上会继续画深色图标，等于看不见。
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    RainMusicTheme(
        darkTheme = darkTheme,
        seedColor = Color(settingsState.appearance.themeColor)
    ) {
        CompositionLocalProvider(LocalGestureBindings provides gestureBindings) {
            // 绑定「什么都不做」时干脆不注册传感器，省掉持续的采样开销
            ShakeDetector(enabled = shakeAction != GestureAction.NONE) {
                runGestureAction(shakeAction, controller)
            }

            AppScaffold(
                tabs = visibleTabs,
                currentTab = currentTab,
                onTabSelected = { tab ->
                    detailStack.clear()
                    currentTab = tab
                },
                showMiniPlayer = topDetail != null && !topDetail.hidesMiniPlayer,
                showBottomBar = topDetail == null,
                controller = controller,
                onOpenPlayer = {
                    detailStack.clear()
                    currentTab = NavTab.PLAYING
                }
            ) {
                // 在内容 lambda 内重新读取一次，保证 when 的智能转换成立（Kotlin 无法对
                // 外部 lambda 捕获的局部变量做 null 智能转换）
                val detail = detailStack.lastOrNull()
                if (detail == null) {
                    when (currentTab) {
                        NavTab.SONGS -> SongListScreen(
                            library = library,
                            controller = controller,
                            onSearchClick = { pushDetail(DetailScreen.Search) },
                            onSongMore = { moreSheetSong = it }
                        )

                        NavTab.ALBUMS -> AlbumListScreen(
                            library = library,
                            onSearchClick = { pushDetail(DetailScreen.Search) },
                            onAlbumClick = { pushDetail(DetailScreen.AlbumDetail(it.id)) }
                        )

                        NavTab.PLAYING -> PlayerScreen(
                            controller = controller,
                            timer = timer,
                            favorites = favorites,
                            settings = settings,
                            onSongMore = { moreSheetSong = it },
                            onOpenEqualizer = { pushDetail(DetailScreen.Equalizer) },
                            onArtistClick = { song ->
                                val artist = artists.firstOrNull { it.name == song.artist }
                                if (artist != null) pushDetail(DetailScreen.ArtistDetail(artist.id))
                            },
                            onAlbumClick = { song ->
                                if (song.albumId > 0) pushDetail(DetailScreen.AlbumDetail(song.albumId))
                            }
                        )

                        NavTab.ARTISTS -> ArtistListScreen(
                            library = library,
                            onSearchClick = { pushDetail(DetailScreen.Search) },
                            onArtistClick = { pushDetail(DetailScreen.ArtistDetail(it.id)) }
                        )

                        NavTab.FAVORITES -> FavoritesScreen(
                            library = library,
                            favorites = favorites,
                            controller = controller,
                            onSongMore = { moreSheetSong = it }
                        )

                        NavTab.GENRES -> GenreListScreen(
                            library = library,
                            onGenreClick = {
                                pushDetail(DetailScreen.GenreDetail(it.id, it.name))
                            }
                        )

                        NavTab.STATS -> StatsScreen(
                            library = library,
                            stats = stats,
                            controller = controller,
                            onSongMore = { moreSheetSong = it },
                            onAlbumClick = { pushDetail(DetailScreen.AlbumDetail(it.id)) },
                            onArtistClick = { pushDetail(DetailScreen.ArtistDetail(it.id)) },
                            onGenreClick = {
                                pushDetail(DetailScreen.GenreDetail(it.id, it.name))
                            }
                        )

                        NavTab.HIDDEN -> HiddenSongsScreen(
                            library = library,
                            hidden = hidden,
                            controller = controller,
                            onSongMore = { moreSheetSong = it }
                        )

                        NavTab.SETTINGS -> SettingsScreen(
                            settings = settings,
                            onBack = { currentTab = NavTab.SONGS },
                            onOpenUi = { pushDetail(DetailScreen.SettingsUi) },
                            onOpenGesture = { pushDetail(DetailScreen.SettingsGesture) },
                            onOpenPermissions = { pushDetail(DetailScreen.SettingsPermissions) },
                            onOpenLicenses = { pushDetail(DetailScreen.SettingsLicenses) },
                            onOpenAbout = { pushDetail(DetailScreen.SettingsAbout) }
                        )
                    }
                } else {
                    when (detail) {
                        is DetailScreen.Search -> SearchScreen(
                            library = library,
                            controller = controller,
                            onBack = { popDetail() },
                            onAlbumClick = { pushDetail(DetailScreen.AlbumDetail(it.id)) },
                            onArtistClick = { pushDetail(DetailScreen.ArtistDetail(it.id)) },
                            onSongMore = { moreSheetSong = it }
                        )

                        is DetailScreen.AlbumDetail -> {
                            val album = albums.firstOrNull { it.id == detail.albumId }
                            if (album == null) {
                                // 扫描未完成或专辑已消失：安全回退，避免空指针
                                LaunchedEffect(detail.albumId) { popDetail() }
                            } else {
                                AlbumDetailScreen(
                                    album = album,
                                    library = library,
                                    controller = controller,
                                    onBack = { popDetail() },
                                    onSongMore = { moreSheetSong = it }
                                )
                            }
                        }

                        is DetailScreen.SettingsPermissions -> PermissionsScreen(
                            onBack = { popDetail() }
                        )

                        is DetailScreen.SettingsLicenses -> LicensesScreen(
                            onBack = { popDetail() }
                        )

                        is DetailScreen.SettingsAbout -> AboutScreen(
                            onBack = { popDetail() }
                        )

                        is DetailScreen.SettingsGesture -> GestureSettingsScreen(
                            settings = settings,
                            onBack = { popDetail() }
                        )

                        is DetailScreen.SettingsUi -> UiSettingsScreen(
                            settings = settings,
                            onBack = { popDetail() },
                            onOpenQuickButtons = { pushDetail(DetailScreen.SettingsQuickButtons) },
                            onOpenShortcuts = { pushDetail(DetailScreen.SettingsShortcuts) },
                            onOpenBottomBarOrder = { pushDetail(DetailScreen.SettingsBottomBar) }
                        )

                        is DetailScreen.SettingsQuickButtons -> QuickButtonSettingsScreen(
                            settings = settings,
                            onBack = { popDetail() }
                        )

                        is DetailScreen.SettingsShortcuts -> LongPressShortcutsScreen(
                            settings = settings,
                            onBack = { popDetail() }
                        )

                        is DetailScreen.SettingsBottomBar -> BottomBarOrderScreen(
                            settings = settings,
                            onBack = { popDetail() }
                        )

                        is DetailScreen.GenreDetail -> {
                            val genre = genres.firstOrNull { it.id == detail.genreId }
                            if (genre == null) {
                                LaunchedEffect(detail.genreId) { popDetail() }
                            } else {
                                GenreDetailScreen(
                                    genre = genre,
                                    library = library,
                                    controller = controller,
                                    onBack = { popDetail() },
                                    onSongMore = { moreSheetSong = it }
                                )
                            }
                        }

                        is DetailScreen.Equalizer -> EqualizerScreen(
                            onBack = { popDetail() }
                        )

                        is DetailScreen.ArtistDetail -> {
                            val artist = artists.firstOrNull { it.id == detail.artistId }
                            if (artist == null) {
                                LaunchedEffect(detail.artistId) { popDetail() }
                            } else {
                                ArtistDetailScreen(
                                    artist = artist,
                                    library = library,
                                    controller = controller,
                                    onBack = { popDetail() },
                                    onAlbumClick = { pushDetail(DetailScreen.AlbumDetail(it.id)) },
                                    onSongMore = { moreSheetSong = it }
                                )
                            }
                        }
                    }
                }
            }

            // 更多操作弹窗（歌曲级）
            moreSheetSong?.let { song ->
                MoreActionsSheet(
                    song = song,
                    controller = controller,
                    timer = timer,
                    isHidden = hiddenIds.contains(song.id),
                    onToggleHidden = {
                        scope.launch {
                            if (hiddenIds.contains(song.id)) hidden.unhide(song.id)
                            else hidden.hide(song.id)
                        }
                    },
                    onDismiss = { moreSheetSong = null },
                    onArtistClick = {
                        moreSheetSong = null
                        val artist = artists.firstOrNull { it.name == song.artist }
                        if (artist != null) pushDetail(DetailScreen.ArtistDetail(artist.id))
                    },
                    onAlbumClick = {
                        moreSheetSong = null
                        if (song.albumId > 0) pushDetail(DetailScreen.AlbumDetail(song.albumId))
                    }
                )
            }
        }
    }
}
