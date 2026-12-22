package com.xingsen.rainmusic.ui

import com.xingsen.rainmusic.ui.theme.Motion
import androidx.compose.runtime.snapshotFlow
import com.xingsen.rainmusic.ui.common.AppSnackbar
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.drawWithContent
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.withFrameNanos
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
import com.xingsen.rainmusic.data.EffectLevel
import com.xingsen.rainmusic.data.MaterialLevel
import com.xingsen.rainmusic.data.MediaSourceConfig
import com.xingsen.rainmusic.data.MoreActionsConfig
import com.xingsen.rainmusic.data.ExtraPermissionConfig
import com.xingsen.rainmusic.data.ExtraPermissions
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
import com.xingsen.rainmusic.data.permission.RuntimePermissions
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.common.LocalSongCovers
import com.xingsen.rainmusic.ui.common.rememberPermissionGranted
import com.xingsen.rainmusic.ui.common.LocalPageSettled
import com.xingsen.rainmusic.ui.gesture.LocalGestureBindings
import com.xingsen.rainmusic.ui.gesture.ShakeDetector
import com.xingsen.rainmusic.ui.gesture.runGestureAction
import com.xingsen.rainmusic.ui.glass.GlassMotionWhile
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
import com.xingsen.rainmusic.ui.player.LocalPlayerMorph
import com.xingsen.rainmusic.ui.player.MoreActionsSheet
import com.xingsen.rainmusic.ui.player.PlayerMorph
import com.xingsen.rainmusic.ui.player.PlayerMorphOverlay
import com.xingsen.rainmusic.ui.player.PlayerScreen
import com.xingsen.rainmusic.ui.settings.AboutScreen
import com.xingsen.rainmusic.ui.settings.AdvancedVisualEffectsScreen
import com.xingsen.rainmusic.ui.settings.AudioSettingsScreen
import com.xingsen.rainmusic.ui.settings.BottomBarOrderScreen
import com.xingsen.rainmusic.ui.settings.MoreActionsOrderScreen
import com.xingsen.rainmusic.ui.settings.GestureSettingsScreen
import com.xingsen.rainmusic.ui.settings.LanguageSettingsScreen
import com.xingsen.rainmusic.ui.settings.LicensesScreen
import com.xingsen.rainmusic.ui.settings.LongPressShortcutsScreen
import com.xingsen.rainmusic.ui.settings.ExtraPermissionsScreen
import com.xingsen.rainmusic.ui.settings.MediaSourceSettingsScreen
import com.xingsen.rainmusic.ui.settings.PermissionsScreen
import com.xingsen.rainmusic.ui.settings.QuickButtonSettingsScreen
import com.xingsen.rainmusic.ui.settings.SettingsScreen
import com.xingsen.rainmusic.ui.settings.UiSettingsScreen
import com.xingsen.rainmusic.ui.startup.FirstLaunchScreen
import com.xingsen.rainmusic.ui.theme.LocalAppliedDark
import com.xingsen.rainmusic.ui.theme.LocalEffectLevel
import com.xingsen.rainmusic.ui.theme.LocalMaterialLevel
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.RainMusicTheme
import com.xingsen.rainmusic.ui.theme.resolveDark
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch
import com.xingsen.rainmusic.data.PlaybackMemoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * 页面栈顶的键：把主 Tab 与详情页压成一个状态，才能在同一个 `AnimatedContent` 里做
 * push / pop（规格稿 §23.1）。
 *
 * [depth] 就是 `detailStack` 的深度：0 是主 Tab，1 起是详情页。转场方向只看深度——
 * 变深 = push（新页从右推入），变浅 = pop（详情页向右离场），不变 = Tab 之间的横滑。
 * 深度必须进 key：否则"设置 → 用户界面 → 高级视觉动效"这种二级下钻会被当成同一页，
 * 一点动画都没有。
 */
private data class PageKey(val tab: NavTab, val detail: DetailScreen?, val depth: Int)

/** push 时新页的起始位移（占屏宽比例）与起始缩放 —— 规格稿 §23.1 */
private const val PushEnterShift = 0.24f
private const val PushExitShift = 0.20f
private const val PushEnterScale = 0.94f
private const val PushExitScale = 0.92f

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
    val settings = remember { SettingsRepository.get(context) }
    val timer = remember { SleepTimerController() }
    val scope = rememberCoroutineScope()
    // 迷你条 → 播放页的容器形变状态（§5 / §23.12）。整条链路上只有这一份：
    // 迷你条写起点、播放页写终点、overlay 跑进度。
    val playerMorph = remember { PlayerMorph() }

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
        // 让列表首帧先提交，再下发 631 项队列：两者抢同一个 deadline 会把首帧推过预算
        // （F-07d）；只延后一帧，恢复行为与内容不变。
        withFrameNanos { }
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

    /**
     * 「额外权限申请与声明」是否走过（null = 还没读到盘）。
     *
     * 单开一条 flow 拿可空值，而不是复用 `settingsState.extraPermissions.declared`：
     * 后者的初值是 `SettingsUiState()` 的默认值 false，每次冷启动都会先闪一帧声明页
     * 再切回主界面（「高级视觉动效」滑块那次回落是同一类坑）。
     */
    // T-LOD-08：首帧同步取「声明页是否走过」（小文件镜像），避免先渲染 null 外壳、
    // 读到 true 后整棵 AppScaffold 重新组合（底栏玻璃 / AGSL 初始化也顺延一帧）。
    // 镜像里没有（首次安装 / 旧版升级）才退回异步 flow。
    val syncDeclared = remember { SettingsRepository.syncDeclared(context) }
    val declared by settings.state
        .map<SettingsUiState, Boolean?> { it.extraPermissions.declared }
        .collectAsStateWithLifecycle(initialValue = syncDeclared)

    // 音频权限的申请方之一（另一个是 MainActivity，只在"已声明过"的启动里自动申请）。
    // 授权后强制重扫：首次组合那次扫描一定扫空（没有权限，MediaStore 查询直接抛异常）
    var pendingAllFilesAccess by remember { mutableStateOf(false) }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        scope.launch { library.loadLibrary(force = true) }
        // 两件事只能串行：先音频权限，等用户答完，再跳「所有文件访问」。
        // 同时发的话，系统设置的 Activity 会把还没被回答的权限对话框顶掉。
        if (pendingAllFilesAccess) {
            pendingAllFilesAccess = false
            if (!ExtraPermissions.hasAllFilesAccess()) {
                ExtraPermissions.openAllFilesSettings(context)
            }
        }
    }

    /**
     * 「确认」之后按顺序把人带去申请权限。
     *
     * 首次启动与「设置 → 额外权限申请与声明」是同一个动作：两处都要能申请，否则用户
     * 在设置里把「访问所有文件」打开、点确认，什么都不会发生。
     */
    val requestPermissionsAfterConfirm: (ExtraPermissionConfig) -> Unit = { config ->
        // 关掉的开关就不去问：用户刚在上一页把它关了，紧接着弹一个同名系统对话框只会让人困惑
        val needAudio = !RuntimePermissions.hasAudioPermission(context)
        val needNotification =
            config.notificationAllowed && !RuntimePermissions.hasNotificationPermission(context)
        val needMotion = config.motionAllowed && !RuntimePermissions.hasMotionPermission(context)
        if (needAudio || needNotification || needMotion) {
            pendingAllFilesAccess = config.allFilesRequested
            audioPermissionLauncher.launch(
                RuntimePermissions.required(
                    includeNotification = config.notificationAllowed,
                    includeMotion = config.motionAllowed
                )
            )
        } else if (config.allFilesRequested && !ExtraPermissions.hasAllFilesAccess()) {
            ExtraPermissions.openAllFilesSettings(context)
        }
    }


    var currentTab by remember { mutableStateOf(visibleTabs.firstOrNull() ?: NavTab.SONGS) }
    val detailStack = remember { mutableStateListOf<DetailScreen>() }
    var moreSheetSong by remember { mutableStateOf<Song?>(null) }
    // 这次「更多操作」是从主播放页打开的吗：决定要不要给「定时停止 / A-B 循环 / 倒放」
    // 这三项（它们作用于当前播放的那一首，在列表类的入口里给出来会被误读成对所指歌曲生效）。
    // 与 moreSheetSong 一起成对写，用一个包装 lambda 而不是在 12 个调用点手抄两行赋值。
    var moreSheetFromPlayer by remember { mutableStateOf(false) }
    val openSongSheet: (Song) -> Unit = { song ->
        moreSheetFromPlayer = false
        moreSheetSong = song
    }
    val openSongSheetFromPlayer: (Song) -> Unit = { song ->
        moreSheetFromPlayer = true
        moreSheetSong = song
    }

    // ---------- 分享 / 永久删除 ----------
    val songDeleter = remember { SongDeleter(context) }

    fun onSongDeleted(song: Song) {
        library.removeSongLocally(song.id)
        // 正在放的就是这一首：文件已经没了，不跳走的话播放器会卡在一个不存在的 Uri 上
        if (controller.queue.value.currentSong()?.id == song.id) controller.next()
        AppSnackbar.show(context, context.getString(R.string.delete_forever_done, song.title))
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
                        AppSnackbar.show(context, context.getString(R.string.delete_forever_failed))
                    }
                }
                is SongDeleter.Result.Failed -> AppSnackbar.show(context, context.getString(R.string.delete_forever_failed))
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
            AppSnackbar.show(context, context.getString(R.string.share_failed))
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

    // 注意：这里**不再**直接 collect albums / artists / genres / covers / hiddenIds /
    // playlists / selectedPlaylistId / scanState（F-08）。它们原来都在根组合里，
    // 任一路变化（封面到位、播放次数写盘、扫描进度）都会让整棵内容树重组。
    // 现在由真正使用它们的页面 / 分支自己 collect，见下面的 *Route / *Host。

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

    // 整页左右滑切页已整体移除：横滑在应用里只保留播放页 ↔ 歌词页这一对语义，
    // 不再承担"切 Tab"的职责。

    val systemInDark = isSystemInDarkTheme()
    val targetDark = settingsState.themeMode.resolveDark(systemInDark)
    // 主题切换不再有圆形扩散过渡：切完就是切完，配色直接换。
    val darkTheme = targetDark

    // ---------- 高级视觉动效 ----------
    // 系统"移除动画"与「动画效果 = 关闭」是两回事，但结论一样：这一帧之后不要动效。
    // 合并成一处再往下发，下游（含 Motion.* 的所有 spec）只认这一个值。
    val systemReduceMotion = LocalReduceMotion.current
    val effectLevel =
        if (systemReduceMotion) EffectLevel.OFF else settingsState.visualEffects.animation
    // 玻璃材质恒为最高档：不再受设置里的材质档、也不受系统「移除动画」封顶影响。
    //
    // 材质档的降级会把玻璃挡在 SOFT 以下 → 走 legacy 系统模糊路径（只有面色矩阵、
    // 没有 AGSL 折射），这正是"移植了却看不到液态玻璃"的根因之一。
    // 按项目约定，玻璃一律按 mochi 的完整管线渲染；设置项的其它动画档照旧生效。
    val materialLevel = MaterialLevel.EXTREME
    val reduceMotion = effectLevel == EffectLevel.OFF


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

    // 首次启动是两步：欢迎页 → 权限声明页。这里**整页替换**而不是盖一层遮罩：
    // 遮罩下面还是有可点的列表，点击会穿透；而且缺权限时那次扫描本来就只能扫空。
    //
    // 位置很要紧：必须放在 RainMusicTheme **里面**（主题参数也是在这儿才齐的）。
    // 早先它排在这个函数开头，用的是 MaterialTheme 的默认配色 —— M3 默认紫，
    // 于是首次启动那两页和设置子页"风格不一致"（按钮是紫的、底色是 #FEF7FF）。
    var atWelcome by remember { mutableStateOf(true) }

    if (declared != true) {
        RainMusicTheme(
            darkTheme = darkTheme,
            seedColor = Color(settingsState.appearance.themeColor),
            materialLevel = materialLevel
        ) {
            // 读盘那一两帧留一层底色，避免冷启动闪黑。
            // 系统栏 inset 必须自己让：这一步在 AppScaffold 之外，没有骨架替它避让，
            // 否则标题会顶进状态栏、按钮会压在手势条上。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .windowInsetsPadding(WindowInsets.systemBars)
            ) {
                if (declared == false) {
                    // 返回键只允许"声明页 → 欢迎页"这一级：不许把人放回一个没有权限的主界面。
                    // 声明页因此能带返回箭头，和设置里那些子页长得完全一样。
                    BackHandler { atWelcome = true }
                    if (atWelcome) {
                        FirstLaunchScreen(
                            onNext = { atWelcome = false },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        ExtraPermissionsScreen(
                            settings = settings,
                            onBack = { atWelcome = true },
                            onConfirm = requestPermissionsAfterConfirm,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        return
    }

    RainMusicTheme(
        darkTheme = darkTheme,
        seedColor = Color(settingsState.appearance.themeColor),
        materialLevel = materialLevel
    ) {
        CompositionLocalProvider(
            LocalGestureBindings provides gestureBindings,
            LocalAppliedDark provides darkTheme,
            // 动效三件套：合并后的"要不要动"、当前档位、时长缩放。
            // 放在这里而不是 MainActivity：档位来自 DataStore，改一下要立刻生效，
            // 而 MainActivity 那一层只在启动时读得到系统的设置。
            LocalReduceMotion provides reduceMotion,
            LocalEffectLevel provides effectLevel,
            LocalMaterialLevel provides materialLevel,
            LocalPlayerMorph provides playerMorph
        ) {
            // 封面表单独一层：Provider 的值是稳定的 State，封面表分批到位时
            // 只有真正读 `songCoverUri` 的行失效，根组合与整页内容不再重组（F-07b / F-08）
            SongCoversProvider(library) {
            // 绑定「什么都不做」时干脆不注册传感器，省掉持续的采样开销。
            // 「获取设备动作与方向」没有授权时也不注册：手势定义还在，只是不响应，
            // 否则就是"申请了这个权限却用不上"或"没权限却偷偷采样"。
            //
            // 门禁看**系统实际授权**，不看首次启动那个开关：声明页只跑一次、
            // 之后想改只能去系统设置，若这里认开关，用户在系统里补上授权也永远摇不动。
            val motionAccess = rememberPermissionGranted {
                RuntimePermissions.hasMotionPermission(context)
            }
            ShakeDetector(enabled = shakeAction != GestureAction.NONE && motionAccess) {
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
                },
                overlay = {
                    PlayerMorphOverlay(playerMorph)
                }
            ) {
                // 在内容 lambda 内重新读取一次，保证 when 的智能转换成立（Kotlin 无法对
                // 外部 lambda 捕获的局部变量做 null 智能转换）
                val detail = detailStack.lastOrNull()
                // 页面栈顶的键：Tab 页与详情页合成一个状态，才能在同一个 AnimatedContent 里
                // 做 push / pop。原来的 if (detail == null) 会把被盖住的页面整个移出组合，
                // 旧页都不在了，自然没有"旧页让位"可演。
                val pageKey = PageKey(currentTab, detail, detailStack.size)
                // AnimatedContentScope 在 Compose 1.7 里是空接口（javap 确认没有
                // initialState / targetState），所以"这次是 push 还是 pop"只能在外面记
                var prevKey by remember { mutableStateOf(pageKey) }
                val popping = prevKey.depth > pageKey.depth
                SideEffect { prevKey = pageKey }

                // transitionSpec 的 lambda 不是 @Composable 上下文（本项目踩过：里面调
                // Motion.standard() 直接编译不过），曲线在组合期算好，交由闭包捕获。
                val pushEnterSlide = Motion.emphasized<IntOffset>()
                val pushEnterFade = Motion.emphasized<Float>()
                // 缩放单独用 overshoot：规格稿要求新页 0.94 → 1.00 带一点过冲；
                // 位移与透明度仍用 emphasized——过冲放在整页位移上会"弹来弹去"
                val pushEnterScale =
                    Motion.scaled<Float>(Motion.Duration.slow, easing = Motion.Curve.overshoot)
                val pushExitSlide = Motion.emphasized<IntOffset>()
                val pushExitScale = Motion.emphasized<Float>()
                val popEnterSlide = Motion.scaled<IntOffset>(400)
                val popEnterScale = Motion.scaled<Float>(400)
                val popExitSlide = Motion.exit<IntOffset>()
                val popExitFade = Motion.exit<Float>()
                val popExitScale = Motion.exit<Float>()
                val tabEnterSpec = Motion.emphasized<IntOffset>()
                val tabExitSpec = Motion.exit<IntOffset>()
                // 迷你条 → 播放页（§5 / §23.12 固定时长版）：详情页退位 180ms、播放页淡入 180ms。
                // 两者必须同一个时长，否则会看到"页面先到位、旧页还在底下"
                val morphEnterFade = Motion.scaled<Float>(180)
                val morphExitScale = Motion.scaled<Float>(180)
                // 压暗：push 让位 500ms，pop 回归 400ms
                val pushDimSpec = Motion.emphasized<Float>()
                val popDimSpec = Motion.scaled<Float>(400)
                val dimAlpha = if (LocalAppliedDark.current) 0.08f else 0.12f

                // 页面转场的「进行中」信号（转场降档，见 GlassMotion）：只覆盖这个页面级 AnimatedContent。
                // AnimatedContent 不暴露内部 Transition，这里用等价的起止时序：
                // - 切换那一刻 LaunchedEffect(pageKey) 置 true；
                // - 转场结束的瞬间：AnimatedContent 的 currentState 追平 targetState 时才结束，但
                //   它没有回调——所以用 updateTransition(pageKey) 并行跑一条同 key 的 Transition，
                //   finish 后经 snapshotFlow 的 distinctUntilChanged 只写 false 一次。
                val movingState = remember { mutableStateOf(false) }
                val pageTransition = updateTransition(pageKey, label = "pageMotion")
                LaunchedEffect(pageKey) {
                    movingState.value = true
                    // pageTransition 每帧在变，currentState != targetState 只在首尾翻转两次
                    snapshotFlow { pageTransition.currentState == pageTransition.targetState }
                        .collect { settled: Boolean -> if (settled) movingState.value = false }
                }
                GlassMotionWhile(movingState.value)
                AnimatedContent(
                    targetState = pageKey,
                    // 只让内容区动：底栏、迷你播放条都在 AnimatedContent 外面。
                    // clipToBounds 免得滑出去的旧页盖到邻区。
                    modifier = Modifier.fillMaxSize().clipToBounds(),
                    transitionSpec = {
                        val from = initialState
                        val to = targetState
                        when {
                            // 迷你条 → 播放页（§5 / §23.12）：**不横滑**，改成交叉淡化。
                            // 详情页只退位（缩到 0.94）、不淡出——播放页是**不透明**的一层，
                            // 两边同时淡会在中途叠出一次"整体变淡"的凹陷；让它被逐渐盖住
                            // 才是干净的交叉。封面在这 400ms 里由 overlay 的同一张图飞过去，
                            // 所以这一段整页动画只有 180ms，比封面早收尾。
                            !reduceMotion && from.depth > 0 && to.depth == 0 &&
                                to.tab == NavTab.PLAYING -> ContentTransform(
                                targetContentEnter = fadeIn(morphEnterFade),
                                initialContentExit = scaleOut(morphExitScale, targetScale = 0.94f),
                                sizeTransform = null
                            )

                            // push：新页从右侧 24% 推入并放大到 1，旧页向左退 20% 并缩到 0.92
                            to.depth > from.depth -> ContentTransform(
                                targetContentEnter = slideInHorizontally(pushEnterSlide) { w ->
                                    (w * PushEnterShift).toInt()
                                } + scaleIn(pushEnterScale, initialScale = PushEnterScale) +
                                    fadeIn(pushEnterFade),
                                // 旧页不退场、只让位：整页保持可见，靠位移 + 缩放 + 压暗让出层级
                                initialContentExit = slideOutHorizontally(pushExitSlide) { w ->
                                    -(w * PushExitShift).toInt()
                                } + scaleOut(pushExitScale, targetScale = PushExitScale),
                                // sizeTransform = null：整页切换不插值尺寸，否则不同高度的页面
                                // 会在过渡中互相拉扯
                                sizeTransform = null
                            )

                            // pop：详情页 160ms 快速离场，被盖住的页 400ms 回到原位
                            to.depth < from.depth -> ContentTransform(
                                targetContentEnter = slideInHorizontally(popEnterSlide) { w ->
                                    -(w * PushExitShift).toInt()
                                } + scaleIn(popEnterScale, initialScale = PushExitScale),
                                initialContentExit = slideOutHorizontally(popExitSlide) { w ->
                                    (w * PushEnterShift).toInt()
                                } + scaleOut(popExitScale, targetScale = PushEnterScale) +
                                    fadeOut(popExitFade),
                                sizeTransform = null
                            )

                            // Tab 切换：整屏横滑。方向看 visibleTabs 的下标，不能用 enum 的
                            // ordinal —— Tab 可拖排序、可隐藏，ordinal 与屏幕上的左右顺序无关。
                            else -> {
                                val f = visibleTabs.indexOf(from.tab)
                                val t = visibleTabs.indexOf(to.tab)
                                val forward = f < 0 || t >= f
                                ContentTransform(
                                    slideInHorizontally(tabEnterSpec) { w -> if (forward) w else -w },
                                    slideOutHorizontally(tabExitSpec) { w -> if (forward) -w else w },
                                    sizeTransform = null
                                )
                            }
                        }
                    },
                    label = "page"
                ) { key ->
                    val page = key.detail
                    // 进入中的页面是新的栈顶；退出中的那个是被盖住的
                    val isTop = key == pageKey
                    // 只有深度变了才压暗：Tab 之间的横向切换保持原来的纯滑动，不加戏
                    val depthChanged = key.depth != pageKey.depth
                    val dimTarget = if (!depthChanged || isTop) 0f else 1f
                    // 压暗只加在"被盖住"的页面上：push 时 0 → 12%，pop 时 12% → 0。
                    // pop 回来的页面是重新组合的新实例，Animatable 必须从 1 起手——
                    // 换成 animateFloatAsState 的话首帧就落在目标值上，看不到"由暗转亮"。
                    val dim = remember(key) { Animatable(if (isTop && popping) 1f else 0f) }
                    LaunchedEffect(dimTarget) {
                        dim.animateTo(dimTarget, if (popping) popDimSpec else pushDimSpec)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // 每个页面都要是**不透明的一层**：详情页自己只画内容、不铺底色
                            // （底色一向由 AppScaffold 那一层兜），过渡中新旧两页叠在一起，
                            // 新页没有底色就会整个透出旧页，看着像两层内容糊在一起。
                            .background(MaterialTheme.colorScheme.background)
                            .drawWithContent {
                                drawContent()
                                val a = dim.value * dimAlpha
                                if (a > 0f) drawRect(Color.Black.copy(alpha = a))
                            }
                    ) {
                        // 返回键的转场锚点：只有"被盖住 / 正在离开"的那一页才收起来
                        CompositionLocalProvider(LocalPageSettled provides isTop) {
                            if (page == null) {
                                when (key.tab) {
                                NavTab.SONGS -> SongListScreen(
                                    library = library,
                                    controller = controller,
                                    onSearchClick = { pushDetail(DetailScreen.Search) },
                                    onSongMore = openSongSheet,
                                    onOpenMediaSource = { pushDetail(DetailScreen.SettingsMediaSource) },
                                    sortMode = settingsState.listSortMode,
                                    onSortModeChange = { mode -> scope.launch { settings.setSortMode(mode) } },
                                    sortDescending = settingsState.listSortDescending,
                                    onSortDescendingChange = { desc ->
                                        scope.launch { settings.setSortDescending(desc) }
                                    },
                                    // "自定义"排序的 id 顺序：只有拖完松手才写一次
                                    customOrder = settingsState.customOrder,
                                    onCustomOrderChange = { ids ->
                                        scope.launch { settings.setCustomOrder(ids) }
                                    },
                                    stats = stats,
                                    // 批量隐藏：逐首写 DataStore 后由仓库 rebuild() 统一把可见集收敛，
                                    // 这里不做本地摘除——两条路径同时改列表最容易出现"少了一首又跳回来"
                                    onHideSongs = { ids ->
                                        scope.launch {
                                            // 批量单事务写：逐首 hide 会 N 次落盘 + N 轮列表重组
                                            hidden.hideAll(ids)
                                            AppSnackbar.show(context, context.getString(R.string.bulk_hidden, ids.size))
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
                                            AppSnackbar.show(context, message)
                                        }
                                    },
                                    onCreatePlaylistAndAddSongs = { name, ids ->
                                        scope.launch {
                                            val created = library.createPlaylist(name, select = false)
                                            if (created == null) {
                                                AppSnackbar.show(context, context.getString(R.string.playlist_name_exists))
                                            } else {
                                                val added = ids.count { library.addToPlaylist(created.id, it) }
                                                AppSnackbar.show(context, context.getString(
                                                        R.string.bulk_added_to_playlist, created.name, added
                                                    ))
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

                                NavTab.PLAYING -> PlayerPage(
                                    library = library,
                                    controller = controller,
                                    timer = timer,
                                    favorites = favorites,
                                    settings = settings,
                                    onSongMore = openSongSheetFromPlayer,
                                    onOpenEqualizer = { pushDetail(DetailScreen.Equalizer) },
                                    onOpenArtist = { id -> pushDetail(DetailScreen.ArtistDetail(id)) },
                                    onOpenAlbum = { id -> pushDetail(DetailScreen.AlbumDetail(id)) }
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
                                    onSongMore = openSongSheet
                                )

                                NavTab.GENRES -> GenreListScreen(
                                    library = library,
                                    controller = controller,
                                    onSongMore = openSongSheet,
                                    onOpenPlayer = {
                                        detailStack.clear()
                                        currentTab = NavTab.PLAYING
                                    }
                                )

                                NavTab.STATS -> StatsScreen(
                                    library = library,
                                    stats = stats,
                                    controller = controller,
                                    onSongMore = openSongSheet,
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
                                    onSongMore = openSongSheet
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
                            when (page) {
                                is DetailScreen.Search -> SearchScreen(
                                    library = library,
                                    controller = controller,
                                    onBack = { popDetail() },
                                    onAlbumClick = { pushDetail(DetailScreen.AlbumDetail(it.id)) },
                                    onArtistClick = { pushDetail(DetailScreen.ArtistDetail(it.id)) },
                                    onSongMore = openSongSheet
                                )

                                is DetailScreen.AlbumDetail -> {
                                    AlbumDetailRoute(
                                        albumId = page.albumId,
                                        library = library,
                                        controller = controller,
                                        onBack = { popDetail() },
                                        onSongMore = openSongSheet
                                    )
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

                                is DetailScreen.SettingsVisualEffects -> AdvancedVisualEffectsScreen(
                                    settings = settings,
                                    onBack = { popDetail() }
                                )

                                is DetailScreen.SettingsUi -> UiSettingsScreen(
                                    settings = settings,
                                    onBack = { popDetail() },
                                    onOpenLanguage = { pushDetail(DetailScreen.SettingsLanguage) },
                                    onOpenVisualEffects = {
                                        pushDetail(DetailScreen.SettingsVisualEffects)
                                    },
                                    onOpenQuickButtons = { pushDetail(DetailScreen.SettingsQuickButtons) },
                                    onOpenShortcuts = { pushDetail(DetailScreen.SettingsShortcuts) },
                                    onOpenBottomBarOrder = { pushDetail(DetailScreen.SettingsBottomBar) },
                                    onOpenMoreActionsOrder = { pushDetail(DetailScreen.SettingsMoreActions) }
                                )

                                is DetailScreen.SettingsLanguage -> LanguageSettingsScreen(
                                    settings = settings,
                                    onBack = { popDetail() }
                                )

                                is DetailScreen.SettingsAudio -> AudioSettingsScreen(
                                    settings = settings,
                                    audio = settingsState.audio,
                                    onBack = { popDetail() },
                                    onOpenEqualizer = { pushDetail(DetailScreen.Equalizer) }
                                )

                                is DetailScreen.SettingsMediaSource -> MediaSourceSettingsRoute(
                                    library = library,
                                    settings = settings,
                                    mediaSource = settingsState.mediaSource,
                                    onBack = { popDetail() }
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
                                    GenreDetailRoute(
                                        genreId = page.genreId,
                                        library = library,
                                        controller = controller,
                                        onBack = { popDetail() },
                                        onSongMore = openSongSheet,
                                        onOpenPlayer = {
                                            detailStack.clear()
                                            currentTab = NavTab.PLAYING
                                        }
                                    )
                                }

                                is DetailScreen.Equalizer -> EqualizerScreen(
                                    onBack = { popDetail() }
                                )

                                is DetailScreen.ArtistDetail -> {
                                    ArtistDetailRoute(
                                        artistId = page.artistId,
                                        library = library,
                                        controller = controller,
                                        onBack = { popDetail() },
                                        onAlbumClick = { id -> pushDetail(DetailScreen.AlbumDetail(id)) },
                                        onSongMore = openSongSheet
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }

            // 更多操作弹窗（歌曲级）
            moreSheetSong?.let { song ->
                MoreActionsSheetHost(
                    song = song,
                    library = library,
                    controller = controller,
                    timer = timer,
                    hidden = hidden,
                    moreActions = settingsState.moreActions,
                    fromPlayer = moreSheetFromPlayer,
                    onDismiss = { moreSheetSong = null },
                    onOpenArtist = { id -> pushDetail(DetailScreen.ArtistDetail(id)) },
                    onOpenAlbum = { id -> pushDetail(DetailScreen.AlbumDetail(id)) },
                    onShare = { shareSong(it) },
                    onDelete = { deleteSong(it) }
                )
            }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 路由级状态作用域（F-08）
//
// 这些数据原来都在 RainMusicApp 根组合里 collect：封面到位、扫描结束、艺术家列表
// 重建都会让整棵树重组。现在每个分支只订阅自己真正要用的那一路，根组合不再因为
// 它们变化而失效。
// ---------------------------------------------------------------------------

/** 封面表 Provider：值是一个稳定的 State 对象，分批发布时不会让整棵子树失效 */
@Composable
private fun SongCoversProvider(
    library: LibraryViewModel,
    content: @Composable () -> Unit
) {
    val covers = library.covers.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalSongCovers provides covers, content = content)
}

/** 专辑详情：在分支内才订阅 albums，封面/扫描更新不再牵动根组合 */
@Composable
private fun AlbumDetailRoute(
    albumId: Long,
    library: LibraryViewModel,
    controller: PlaybackController,
    onBack: () -> Unit,
    onSongMore: (Song) -> Unit
) {
    val albums by library.albums.collectAsStateWithLifecycle()
    val album = albums.firstOrNull { it.id == albumId }
    if (album == null) {
        // 扫描未完成或专辑已消失：安全回退，避免空指针
        LaunchedEffect(albumId) { onBack() }
    } else {
        AlbumDetailScreen(
            album = album,
            library = library,
            controller = controller,
            onBack = onBack,
            onSongMore = onSongMore
        )
    }
}

/** 艺术家详情：在分支内订阅 artists */
@Composable
private fun ArtistDetailRoute(
    artistId: Long,
    library: LibraryViewModel,
    controller: PlaybackController,
    onBack: () -> Unit,
    onAlbumClick: (Long) -> Unit,
    onSongMore: (Song) -> Unit
) {
    val artists by library.artists.collectAsStateWithLifecycle()
    val artist = artists.firstOrNull { it.id == artistId }
    if (artist == null) {
        LaunchedEffect(artistId) { onBack() }
    } else {
        ArtistDetailScreen(
            artist = artist,
            library = library,
            controller = controller,
            onBack = onBack,
            onAlbumClick = { onAlbumClick(it.id) },
            onSongMore = onSongMore
        )
    }
}

/** 流派详情：在分支内订阅 genres */
@Composable
private fun GenreDetailRoute(
    genreId: Long,
    library: LibraryViewModel,
    controller: PlaybackController,
    onBack: () -> Unit,
    onSongMore: (Song) -> Unit,
    onOpenPlayer: () -> Unit
) {
    val genres by library.genres.collectAsStateWithLifecycle()
    val genre = genres.firstOrNull { it.id == genreId }
    if (genre == null) {
        LaunchedEffect(genreId) { onBack() }
    } else {
        GenreDetailScreen(
            genre = genre,
            library = library,
            controller = controller,
            onBack = onBack,
            onSongMore = onSongMore,
            onOpenPlayer = onOpenPlayer
        )
    }
}

/** 播放页：只有这一页需要 artists（点艺术家跳详情） */
@Composable
private fun PlayerPage(
    library: LibraryViewModel,
    controller: PlaybackController,
    timer: SleepTimerController,
    favorites: FavoritesRepository,
    settings: SettingsRepository,
    onSongMore: (Song) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit
) {
    val artists by library.artists.collectAsStateWithLifecycle()
    PlayerScreen(
        controller = controller,
        timer = timer,
        favorites = favorites,
        settings = settings,
        onSongMore = onSongMore,
        onOpenEqualizer = onOpenEqualizer,
        onArtistClick = { song ->
            artists.firstOrNull { it.name == song.artist }?.let { onOpenArtist(it.id) }
        },
        onAlbumClick = { song ->
            if (song.albumId > 0) onOpenAlbum(song.albumId)
        }
    )
}

/** 媒体来源设置页：只有这一页需要扫描进度 */
@Composable
private fun MediaSourceSettingsRoute(
    library: LibraryViewModel,
    settings: SettingsRepository,
    mediaSource: MediaSourceConfig,
    onBack: () -> Unit
) {
    val scanState by library.scanState.collectAsStateWithLifecycle()
    MediaSourceSettingsScreen(
        settings = settings,
        mediaSource = mediaSource,
        scanState = scanState,
        onBack = onBack,
        onRescan = { library.rescanNow() }
    )
}

/** 更多操作弹层：隐藏集合 / 歌单 / 艺术家都只在这个弹层打开时订阅 */
@Composable
private fun MoreActionsSheetHost(
    song: Song,
    library: LibraryViewModel,
    controller: PlaybackController,
    timer: SleepTimerController,
    hidden: HiddenSongsRepository,
    moreActions: MoreActionsConfig,
    fromPlayer: Boolean,
    onDismiss: () -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onShare: (Song) -> Unit,
    onDelete: (Song) -> Unit
) {
    val hiddenIds by library.hiddenIds.collectAsStateWithLifecycle()
    val playlists by library.playlists.collectAsStateWithLifecycle()
    val selectedPlaylistId by library.selectedPlaylistId.collectAsStateWithLifecycle()
    val artists by library.artists.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    MoreActionsSheet(
        song = song,
        controller = controller,
        timer = timer,
        fromPlayer = fromPlayer,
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
                AppSnackbar.show(context, message)
            }
        },
        // 在弹窗里新建只是"给这首歌找个去处"，不该把列表页从当前列表拽走
        onCreatePlaylistAndAdd = { name ->
            scope.launch {
                val created = library.createPlaylist(name, select = false)
                val message = if (created == null) {
                    context.getString(R.string.playlist_name_exists)
                } else {
                    library.addToPlaylist(created.id, song.id)
                    context.getString(R.string.playlist_added, created.name)
                }
                AppSnackbar.show(context, message)
            }
        },
        onRemoveFromCurrentPlaylist = {
            val current = playlists.firstOrNull { it.id == selectedPlaylistId }
            if (current != null) {
                scope.launch {
                    library.removeFromPlaylist(current.id, song.id)
                    AppSnackbar.show(
                        context,
                        context.getString(R.string.playlist_remove_from_done, current.name)
                    )
                }
            }
        },
        onDismiss = onDismiss,
        onShare = { onShare(song) },
        onDelete = { onDelete(song) },
        onArtistClick = {
            onDismiss()
            artists.firstOrNull { it.name == song.artist }?.let { onOpenArtist(it.id) }
        },
        onAlbumClick = {
            onDismiss()
            if (song.albumId > 0) onOpenAlbum(song.albumId)
        },
        moreActions = moreActions,
        // 标签写回的是文件本体，库里的数据要重新扫一遍才看得到新值；
        // 封面另有两层按 albumId 命中的缓存，必须先失效否则列表还是旧图
        onMetadataSaved = {
            library.invalidateArtwork(song.albumId)
            scope.launch { library.rescanNow() }
        }
    )
}
