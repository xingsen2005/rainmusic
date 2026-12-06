package com.xingsen.rainmusic.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.FavoritesRepository
import com.xingsen.rainmusic.data.HiddenSongsRepository
import com.xingsen.rainmusic.data.NavTab
import com.xingsen.rainmusic.data.PlayStatsRepository
import com.xingsen.rainmusic.data.Playlist
import com.xingsen.rainmusic.data.SettingsRepository
import com.xingsen.rainmusic.data.SettingsUiState
import com.xingsen.rainmusic.data.ShortcutPublisher
import com.xingsen.rainmusic.data.SongDeleter
import com.xingsen.rainmusic.data.gesture.GestureAction
import com.xingsen.rainmusic.data.gesture.GestureId
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.common.LocalSongCovers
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
import com.xingsen.rainmusic.ui.settings.AudioSettingsScreen
import com.xingsen.rainmusic.ui.settings.BottomBarOrderScreen
import com.xingsen.rainmusic.ui.settings.MoreActionsOrderScreen
import com.xingsen.rainmusic.ui.settings.GestureSettingsScreen
import com.xingsen.rainmusic.ui.settings.LicensesScreen
import com.xingsen.rainmusic.ui.settings.LongPressShortcutsScreen
import com.xingsen.rainmusic.ui.settings.MediaSourceSettingsScreen
import com.xingsen.rainmusic.ui.settings.PermissionsScreen
import com.xingsen.rainmusic.ui.settings.QuickButtonSettingsScreen
import com.xingsen.rainmusic.ui.settings.SettingsScreen
import com.xingsen.rainmusic.ui.settings.UiSettingsScreen
import com.xingsen.rainmusic.ui.theme.RainMusicTheme
import com.xingsen.rainmusic.ui.theme.resolveDark
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch
import com.xingsen.rainmusic.data.PlaybackMemoryRepository
import kotlinx.coroutines.flow.first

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
    shortcutTick: Long = 0L,
    permissionTick: Long = 0L
) {
    val library: LibraryViewModel = viewModel()
    val context = LocalContext.current
    val favorites = remember { FavoritesRepository(context) }
    val hidden = remember { HiddenSongsRepository(context) }
    val stats = remember { PlayStatsRepository(context) }
    // 播放次数给「按播放次数」排序用：排序发生在列表页，这里统一 collect 一次，
    // 免得每个页面各开一条 flow
    val playCounts by stats.playCounts.collectAsStateWithLifecycle(emptyMap())
    val settings = remember { SettingsRepository(context) }
    val timer = remember { SleepTimerController() }
    val scope = rememberCoroutineScope()

    // permissionTick > 0 说明音频权限刚拿到，上一次扫描必然扫空，必须强制重扫；
    // 首次组合（tick = 0）走的是普通扫描，冷启动不会多扫一遍全库
    LaunchedEffect(permissionTick) { library.loadLibrary(force = permissionTick > 0L) }

    /**
     * 冷启动把播放页填上内容。
     *
     * 之前这里是空白：冷启动后播放器队列为空，播放页只能写「暂无播放歌曲」——但用户
     * 上次明明听到一半，退出去再进来就"什么都没了"，看起来像丢了数据。
     *
     * 三段取值，优先级从高到低：
     * 1. **上次播放的歌曲**（`playback_memory` 里的 id）——找到就恢复它和播放位置；
     * 2. **列表第一首**（首次运行）——没有历史时至少给一个能立刻按播放的对象；
     * 3. **空**（库里没有歌）——队列留空，播放页显示空态。
     *
     * 注意这里**只 prepare 不 play**：打开应用就自动出声是很容易惹人烦的行为
     * （可能在开会、在地铁），恢复的是"上次听到哪儿"而不是"接着放"。
     */
    LaunchedEffect(Unit) {
        // 等首次非空扫描结果；库是空的就一直等（挂着的协程不耗资源）
        val scanned = library.songs.first { it.isNotEmpty() }
        // 已经有队列（热启动 / 桌面快捷方式先播了歌）就不要覆盖
        if (controller.queue.value.songs.isNotEmpty()) return@LaunchedEffect
        val memory = PlaybackMemoryRepository(context)
        val rememberedId = memory.lastSongId()
        val rememberedIndex = scanned.indexOfFirst { it.id == rememberedId }
        controller.restore(
            songs = scanned,
            startIndex = if (rememberedIndex >= 0) rememberedIndex else 0,
            positionMs = if (rememberedIndex >= 0) memory.lastPositionMs() else 0L,
            // 冷启动恢复的是全库队列，等价于"默认列表"——
            // 不标上来源的话，默认列表页会认为队列与本列表无关，
            // 正在播的那首连跳动条都不会动
            listId = Playlist.DEFAULT_ID
        )
    }

    // 外观偏好（跟随系统 / 浅色 / 深色）与底栏配置都要最先读到：底栏可见项决定了
    // currentTab 的合法取值，晚读会让"当前 Tab 已被隐藏"的瞬间渲染出空页面
    val settingsState by settings.state.collectAsStateWithLifecycle(SettingsUiState())
    val visibleTabs = remember(settingsState.nav) { settingsState.nav.sanitized().visibleTabs() }

    var currentTab by remember { mutableStateOf(visibleTabs.firstOrNull() ?: NavTab.SONGS) }
    val detailStack = remember { mutableStateListOf<DetailScreen>() }
    var moreSheetSong by remember { mutableStateOf<Song?>(null) }

    // ---------- 分享 / 永久删除 ----------
    val songDeleter = remember { SongDeleter(context) }

    fun onSongDeleted(song: Song) {
        library.removeSongLocally(song.id)
        // 正在放的就是这一首：文件已经没了，不跳走的话播放器会卡在一个不存在的 Uri 上
        if (controller.queue.value.currentSong()?.id == song.id) controller.next()
        Toast.makeText(
            context,
            context.getString(R.string.delete_forever_done, song.title),
            Toast.LENGTH_SHORT
        ).show()
    }

    // Android 11+ 的 MediaStore 删除必须先弹系统确认框。IntentSender 只能由 Activity 启动，
    // 所以只能在这里挂一个 launcher，把"用户点了允许"这个结果接回来再更新界面。
    var pendingDelete by remember { mutableStateOf<Song?>(null) }
    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val target = pendingDelete
        pendingDelete = null
        // 用户在系统弹窗上点了取消：什么都不做，界面保持原样
        if (target != null && result.resultCode == Activity.RESULT_OK) onSongDeleted(target)
    }

    val deleteSong: (Song) -> Unit = { song ->
        scope.launch {
            when (val result = songDeleter.delete(song)) {
                // SAF 文档与 Android 9 及以下直删：当场就完事了
                is SongDeleter.Result.Done -> onSongDeleted(song)
                is SongDeleter.Result.NeedsConsent -> {
                    pendingDelete = song
                    try {
                        deleteLauncher.launch(
                            IntentSenderRequest.Builder(result.intentSender).build()
                        )
                    } catch (e: Exception) {
                        // 部分 ROM 会拒绝转交这个 IntentSender（或系统弹窗被禁用）
                        pendingDelete = null
                        Toast.makeText(
                            context,
                            context.getString(R.string.delete_forever_failed),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                is SongDeleter.Result.Failed -> Toast.makeText(
                    context,
                    context.getString(R.string.delete_forever_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val shareSong: (Song) -> Unit = { song ->
        // 分享的是文件本体（EXTRA_STREAM），文字只是副标题。
        // 授权用 FLAG_GRANT_READ_URI_PERMISSION：MediaStore 的 Uri 与本应用持久化的 SAF 文档
        // 都支持把它转授给第三方应用，否则对方拿到 Uri 也读不出内容。
        val send = Intent(Intent.ACTION_SEND).apply {
            type = song.mimeType.ifBlank { "audio/*" }
            putExtra(Intent.EXTRA_STREAM, song.uri)
            putExtra(Intent.EXTRA_SUBJECT, song.title)
            putExtra(Intent.EXTRA_TEXT, "${song.title} - ${song.displayArtist}")
            // 授权用 FLAG_GRANT_READ_URI_PERMISSION：MediaStore 的 Uri 与本应用持久化的 SAF 文档
            // 都支持把它转授给第三方应用，否则对方拿到 Uri 也读不出内容。
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // 从弹层（独立窗口）起 Activity 必须带 NEW_TASK，否则会被塞进本应用的任务栈
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            // 不走 Intent.createChooser：本机（MIUI + FRP 受限）的 ChooserActivity 启动后
            // 110ms 内自杀（ChooserHelper: DESTROY，ContentCatcherManager 取不到服务），
            // 表现为"点了分享什么都没发生"。直接 SEND 交给系统解析器，功能等价、
            // 少一层壳，所有 ROM 都起得来。
            context.startActivity(send)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, context.getString(R.string.share_failed), Toast.LENGTH_SHORT).show()
        }
    }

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
    val covers by library.covers.collectAsStateWithLifecycle()
    val playlists by library.playlists.collectAsStateWithLifecycle()
    val selectedPlaylistId by library.selectedPlaylistId.collectAsStateWithLifecycle()
    val scanState by library.scanState.collectAsStateWithLifecycle()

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
        CompositionLocalProvider(
            LocalGestureBindings provides gestureBindings,
            LocalSongCovers provides covers
        ) {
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
                            onSongMore = { moreSheetSong = it },
                            onOpenMediaSource = { pushDetail(DetailScreen.SettingsMediaSource) },
                            sortMode = settingsState.listSortMode,
                            onSortModeChange = { mode -> scope.launch { settings.setSortMode(mode) } },
                            sortDescending = settingsState.listSortDescending,
                            onSortDescendingChange = { desc ->
                                scope.launch { settings.setSortDescending(desc) }
                            },
                            playCounts = playCounts,
                            // 批量隐藏：逐首写 DataStore 后由仓库 rebuild() 统一把可见集收敛，
                            // 这里不做本地摘除——两条路径同时改列表最容易出现"少了一首又跳回来"
                            onHideSongs = { ids ->
                                scope.launch {
                                    // 批量单事务写：逐首 hide 会 N 次落盘 + N 轮列表重组
                                    hidden.hideAll(ids)
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.bulk_hidden, ids.size),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onAddSongsToPlaylist = { playlist, ids ->
                                scope.launch {
                                    val added = ids.count { library.addToPlaylist(playlist.id, it) }
                                    val message = if (added == ids.size) {
                                        context.getString(
                                            R.string.bulk_added_to_playlist, playlist.name, added
                                        )
                                    } else {
                                        context.getString(
                                            R.string.bulk_added_partial,
                                            playlist.name, added, ids.size - added
                                        )
                                    }
                                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onCreatePlaylistAndAddSongs = { name, ids ->
                                scope.launch {
                                    val created = library.createPlaylist(name, select = false)
                                    if (created == null) {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.playlist_name_exists),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        val added = ids.count { library.addToPlaylist(created.id, it) }
                                        Toast.makeText(
                                            context,
                                            context.getString(
                                                R.string.bulk_added_to_playlist, created.name, added
                                            ),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            // 列表点歌即进播放页：点了歌还要再点底栏才能听到，中间那一步没有信息量
                            onOpenPlayer = {
                                detailStack.clear()
                                currentTab = NavTab.PLAYING
                            }
                        )

                        NavTab.ALBUMS -> AlbumListScreen(
                            library = library,
                            onSearchClick = { pushDetail(DetailScreen.Search) },
                            onAlbumClick = { pushDetail(DetailScreen.AlbumDetail(it.id)) },
                            onOpenMediaSource = { pushDetail(DetailScreen.SettingsMediaSource) }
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
                            onArtistClick = { pushDetail(DetailScreen.ArtistDetail(it.id)) },
                            onOpenMediaSource = { pushDetail(DetailScreen.SettingsMediaSource) }
                        )

                        NavTab.FAVORITES -> FavoritesScreen(
                            library = library,
                            favorites = favorites,
                            controller = controller,
                            onSongMore = { moreSheetSong = it }
                        )

                        NavTab.GENRES -> GenreListScreen(
                            library = library,
                            controller = controller,
                            onSongMore = { moreSheetSong = it },
                            onOpenPlayer = {
                                detailStack.clear()
                                currentTab = NavTab.PLAYING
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
                            },
                            onOpenPlayer = {
                                detailStack.clear()
                                currentTab = NavTab.PLAYING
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
                            onOpenMediaSource = { pushDetail(DetailScreen.SettingsMediaSource) },
                            onOpenAudio = { pushDetail(DetailScreen.SettingsAudio) },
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
                            onOpenBottomBarOrder = { pushDetail(DetailScreen.SettingsBottomBar) },
                            onOpenMoreActionsOrder = { pushDetail(DetailScreen.SettingsMoreActions) }
                        )

                        is DetailScreen.SettingsAudio -> AudioSettingsScreen(
                            settings = settings,
                            audio = settingsState.audio,
                            onBack = { popDetail() },
                            onOpenEqualizer = { pushDetail(DetailScreen.Equalizer) }
                        )

                        is DetailScreen.SettingsMediaSource -> MediaSourceSettingsScreen(
                            settings = settings,
                            mediaSource = settingsState.mediaSource,
                            scanState = scanState,
                            onBack = { popDetail() },
                            onRescan = { library.rescanNow() }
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

                        is DetailScreen.SettingsMoreActions -> MoreActionsOrderScreen(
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
                                    onSongMore = { moreSheetSong = it },
                                    onOpenPlayer = {
                                        detailStack.clear()
                                        currentTab = NavTab.PLAYING
                                    }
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
                    playlists = playlists,
                    currentPlaylistId = selectedPlaylistId,
                    onAddToPlaylist = { playlist ->
                        scope.launch {
                            val added = library.addToPlaylist(playlist.id, song.id)
                            val message = if (added) {
                                context.getString(R.string.playlist_added, playlist.name)
                            } else {
                                context.getString(R.string.playlist_already_added, playlist.name)
                            }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    },
                    // 在弹窗里新建只是"给这首歌找个去处"，不该把列表页从当前列表拽走，
                    // 所以 select = false；下拉里的「新建列表」才切过去
                    onCreatePlaylistAndAdd = { name ->
                        scope.launch {
                            val created = library.createPlaylist(name, select = false)
                            val message = if (created == null) {
                                context.getString(R.string.playlist_name_exists)
                            } else {
                                library.addToPlaylist(created.id, song.id)
                                context.getString(R.string.playlist_added, created.name)
                            }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRemoveFromCurrentPlaylist = {
                        val current = playlists.firstOrNull { it.id == selectedPlaylistId }
                        if (current != null) {
                            scope.launch {
                                library.removeFromPlaylist(current.id, song.id)
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.playlist_remove_from_done, current.name),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onDismiss = { moreSheetSong = null },
                    onShare = { shareSong(song) },
                    onDelete = { deleteSong(song) },
                    onArtistClick = {
                        moreSheetSong = null
                        val artist = artists.firstOrNull { it.name == song.artist }
                        if (artist != null) pushDetail(DetailScreen.ArtistDetail(artist.id))
                    },
                    onAlbumClick = {
                        moreSheetSong = null
                        if (song.albumId > 0) pushDetail(DetailScreen.AlbumDetail(song.albumId))
                    },
                    // 顺序与隐藏项来自设置 → 更多操作排序
                    moreActions = settingsState.moreActions
                )
            }
        }
    }
}
