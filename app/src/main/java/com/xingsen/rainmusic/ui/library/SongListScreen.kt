package com.xingsen.rainmusic.ui.library

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.common.SongDragState
import com.xingsen.rainmusic.ui.common.AppSnackbar
import com.xingsen.rainmusic.data.Playlist
import com.xingsen.rainmusic.data.PlayStatsRepository
import com.xingsen.rainmusic.data.SortMode
import com.xingsen.rainmusic.data.SortKeyUtil
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AlphabetIndex
import com.xingsen.rainmusic.ui.common.animateListItem
import com.xingsen.rainmusic.ui.common.EmptyState
import com.xingsen.rainmusic.ui.common.TrackScroll
import com.xingsen.rainmusic.ui.common.AppButton
import com.xingsen.rainmusic.ui.common.AppButtonSize
import com.xingsen.rainmusic.ui.common.AppButtonVariant
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.glideToItem
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.gesture.topAreaDoubleTap
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.isActive
import com.xingsen.rainmusic.data.gesture.GestureAction
import com.xingsen.rainmusic.data.gesture.GestureId
import com.xingsen.rainmusic.ui.common.ReorderState
import com.xingsen.rainmusic.ui.common.animateReorderItem
import com.xingsen.rainmusic.ui.common.moveItem
import com.xingsen.rainmusic.ui.common.settleSpring
import com.xingsen.rainmusic.ui.gesture.gestureActionOf
import com.xingsen.rainmusic.ui.gesture.twoFingerDragSelect
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.xingsen.rainmusic.ui.common.GlassSurface
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.common.CounterText
import com.xingsen.rainmusic.ui.common.AppDialog
import com.xingsen.rainmusic.ui.common.AppDialogAction
import com.xingsen.rainmusic.ui.common.AppDialogRole
import com.xingsen.rainmusic.ui.common.AppMenuDefaults
import com.xingsen.rainmusic.ui.common.AppMenuGrow
import com.xingsen.rainmusic.ui.common.AppMenuOverlay
import com.xingsen.rainmusic.ui.common.AppMenuRow

/** 播放列表页：默认列表下拉、搜索、共 N 首、排序、字母索引、点按播放 */
@Composable
fun SongListScreen(
    library: LibraryViewModel,
    controller: PlaybackController,
    onSearchClick: () -> Unit,
    onSongMore: (Song) -> Unit,
    onOpenMediaSource: () -> Unit,
    /** 默认列表的排序方式（自建列表仍按添加顺序，顺序即用户意图） */
    sortMode: SortMode,
    onSortModeChange: (SortMode) -> Unit,
    /** 升序/降序：只作用于默认列表的字段排序，自建列表的顺序由用户拖出来 */
    sortDescending: Boolean,
    onSortDescendingChange: (Boolean) -> Unit,
    /** 「自定义」排序下的歌曲 id 顺序（存的是 id，删歌后不会整体错位） */
    customOrder: List<Long>,
    onCustomOrderChange: (List<Long>) -> Unit,
    /** 播放次数数据源：只在本页收集，播放次数写盘不再触发根组合重组（F-08） */
    stats: PlayStatsRepository,
    /** 批量隐藏（多选「隐藏」）：只传 id，仓库负责从可见集里摘掉 */
    onHideSongs: (Set<Long>) -> Unit,
    /** 批量加入已有歌单 */
    onAddSongsToPlaylist: (Playlist, Set<Long>) -> Unit,
    /** 批量新建歌单并加入：名字 + 待加入集合 */
    onCreatePlaylistAndAddSongs: (String, Set<Long>) -> Unit,
    /** 点歌后直接进播放页 */
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by library.songs.collectAsStateWithLifecycle()
    val displaySongs by library.displaySongs.collectAsStateWithLifecycle()
    val playlists by library.playlists.collectAsStateWithLifecycle()
    val selectedPlaylistId by library.selectedPlaylistId.collectAsStateWithLifecycle()
    val mediaSource by library.mediaSource.collectAsStateWithLifecycle()
    val scanState by library.scanState.collectAsStateWithLifecycle()
    // 播放次数只服务本页排序：在页面内收集，播放次数落盘时不再牵动 RainMusicApp 根组合
    val playCounts by stats.playCounts.collectAsStateWithLifecycle(emptyMap())
    // 首次扫描完成过就再也不回到"加载中"：之后的空列表是真实结果，
    // 显示引导比显示空白有用
    val scanCompleted = scanState.completed || library.allSongs.value.isNotEmpty()
    // Tab 间切换会销毁组合，滚动位置从 ViewModel 恢复并在离开时回写
    val savedScroll = remember { library.scrollPositionFor("songs") }
    val listState = rememberLazyListState(savedScroll.first, savedScroll.second)
    // 把滚动方向与速度报给底栏（压缩 / 高光），见 ScrollSignal
    TrackScroll(listState)
    DisposableEffect(Unit) {
        onDispose {
            library.saveScrollPosition(
                "songs",
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    // 随机顺序：切 Tab 会销毁组合，所以顺序存在 ViewModel 里（见 shuffleOrders）
    val shuffleOrders by library.shuffleOrders.collectAsStateWithLifecycle()
    val shuffleOrder = shuffleOrders[selectedPlaylistId]
    // 默认列表跟随用户选的排序方式；自建列表保持用户添加的顺序——顺序本身就是用户表达的一部分。
    // 洗过牌的列表用洗好的顺序覆盖排序：用户点了「随机」就是想看到顺序变了，
    // 再按标题排一遍等于当场把他的操作撤销掉。
    // 自定义排序：本地可变的 id 顺序表。拖动时逐格换位都改它，松手才落盘，
    // 这样"拖动中"不会每换一格就写一次 DataStore（一次拖拽可能换几十格）。
    // 自定义拖拽重排用 SongDragState（见其注释）：槽位键不可变，拖一格只重排两个 Lazy key + 两行重组。
    val dragState = remember { SongDragState(displaySongs) }
    LaunchedEffect(selectedPlaylistId, sortMode, customOrder, displaySongs) {
        dragState.updateSource(displaySongs)
        if (sortMode == SortMode.CUSTOM &&
            selectedPlaylistId == Playlist.DEFAULT_ID &&
            dragState.currentIds() != customOrder
        ) {
            dragState.resetToIds(customOrder)
        }
    }

    // 自定义排序走拖拽状态：拖动期间每换一格只交换相邻槽位，不重跑整表。
    // 其它排序模式与之前一致。
    val customActive = selectedPlaylistId == Playlist.DEFAULT_ID &&
        sortMode == SortMode.CUSTOM && shuffleOrder == null
    // 排序/随机顺序的结果缓存在 ViewModel（F-04）：切 Tab 会销毁页面组合，
    // 留在 `remember` 里意味着每切回来一次都要重排 631 首。
    // 洗过牌就用洗好的顺序；自建列表保持用户添加的顺序；自定义走拖拽槽位。
    val sorted: List<Song> = when {
        shuffleOrder != null || (selectedPlaylistId == Playlist.DEFAULT_ID && !customActive) ->
            library.sortedSongs(
                source = displaySongs,
                mode = sortMode,
                descending = sortDescending,
                shuffleOrder = shuffleOrder,
                playCounts = playCounts
            )
        customActive -> dragState.items
        else -> displaySongs
    }
    // 每一槽对应的稳定 key：自定义拖拽模式下就是 dragState 的槽位键（换位只动相邻两格），
    // 其它模式用歌曲 id 的哈希。
    // 注意用局部变量承接普通 List 读取：不要在 Lazy content lambda 里直接读 Compose State 包着的
    // dragState.slots（那会让每行都订阅 → 换一格整屏重组）。
    val rowSlots: IntArray = if (customActive) {
        remember(dragState.slots) {
            val sl = dragState.slots
            IntArray(sl.size) { i -> sl[i] }
        }
    } else {
        remember(sorted) { IntArray(sorted.size) { i -> sorted[i].id.hashCode() } }
    }
    // 正在播放的曲目在列表中以主色高亮。
    // 判定要区分两种"当前曲目"：
    //   1. 队列就是从本列表建起来的 → 用队列的当前曲目（真的在播，跳动条会动）；
    //   2. 队列来自别的列表 / 搜索结果 / 专辑页 → 用本列表自己的记忆，
    //      切回来能看见"上次听到哪儿"，而不是整页没有任何焦点。
    val queueState = controller.queue.collectAsStateWithLifecycle()
    // 播放中 `queue` 每 500ms 因 positionMs 更新一次；直接订阅整份快照会让**整个列表**
    // （连屏幕上每一行的 content lambda）跟着重组。列表只用三样东西，各自投影一路：
    //   ① 队列是不是从这个列表建起来的、② 当前曲目是谁、③ 此刻有没有出声。
    val queuedHereState = remember {
        derivedStateOf { queueState.value.listId == selectedPlaylistId }
    }
    val queuedHere = queuedHereState.value
    // 本列表上次播到哪首（按列表记忆，存在 playback_memory 里）
    var lastPlayedId by remember(selectedPlaylistId) { mutableStateOf<Long?>(null) }
    // 供 derivedStateOf（非组合上下文）读取记忆行的 State 镜像
    val lastPlayedIdState = rememberUpdatedState(lastPlayedId)
    val playingIdState = remember { derivedStateOf { queueState.value.currentSong()?.id } }
    val playingId = playingIdState.value
    val audioPlayingState = remember { derivedStateOf { queueState.value.isPlaying } }
    val audioPlaying = audioPlayingState.value
    val currentRowId = if (queuedHere) playingId else lastPlayedId

    // 切回某个列表时读一次它的记忆，并滚到那一行——
    // 用户切回来就是想接着听，让他自己在一千首里找回刚才那首不现实。
    LaunchedEffect(selectedPlaylistId) {
        lastPlayedId = controller.lastSongIdForList(selectedPlaylistId)
    }
    // 队列真的落到本列表、开始播某首时立刻刷新记忆（不等 1.5s 的防抖写盘）：
    // 用户点完歌马上切走再切回来，也应该看见刚才点的那首
    LaunchedEffect(queuedHere, playingId) {
        if (queuedHere) playingId?.let { lastPlayedId = it }
    }
    // 定位只在"切列表 / 首次拿到记忆"时做一次，之后跟随用户滚动，不再抢位置
    var locatedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedPlaylistId, lastPlayedId, sorted.size) {
        if (locatedFor == selectedPlaylistId) return@LaunchedEffect
        val targetId = lastPlayedId ?: return@LaunchedEffect
        val index = sorted.indexOfFirst { it.id == targetId }
        if (index < 0) return@LaunchedEffect
        locatedFor = selectedPlaylistId
        listState.scrollToItem(index)
    }

    // 选择器展开态与两个对话框
    var expanded by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var removeTarget by remember { mutableStateOf<Playlist?>(null) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    // 浮层宽度跟随触发器，展开时才能"从卡片里长出来"而不是悬在半空
    var anchorWidth by remember { mutableIntStateOf(0) }
    var showSortMenu by remember { mutableStateOf(false) }
    // 多选：现在是**显式开关**，不再用"集合非空"当开关。
    // 以前只有长按能进多选，长按必然选中一首，所以集合非空就等于在多选态；
    // 现在顶部有「多选」按钮，用户可以先点进多选再挑歌——集合为空也必须算在多选态里。
    var inSelection by remember { mutableStateOf(false) }
    // 双指拖选 → 多选。默认是「什么都不做」：双指在列表上是唯一空着的输入通道，
    // 但发现性差，所以交给用户自己开。
    val multiSelectGesture = gestureActionOf(GestureId.TWO_FINGER_SWIPE_DOWN) ==
        GestureAction.MULTI_SELECT
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val selectionMode = inSelection
    fun exitSelection() {
        inSelection = false
        selectedIds = emptySet()
    }
    fun toggleSelection(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }
    // 字母索引：只要当前排序**能产生字母序**就显示（按名称的三个字段），
    // 降序时字母条同步翻成 Z-A/#。按大小/时长/次数排的时候首字母跳转没有意义；
    // 洗过牌的列表没有字母序可言；多选时它贴在最右与勾选框抢同一列——这三种情况隐藏。
    val alphabetVisible = selectedPlaylistId == Playlist.DEFAULT_ID &&
        sortMode.alphabetical && shuffleOrder == null && !selectionMode
    var showBulkPlaylistPicker by remember { mutableStateOf(false) }
    // 非 null = 这次「新建列表」是从多选条进来的，创建成功后要把这批歌加进去
    var bulkCreatePending by remember { mutableStateOf<Set<Long>?>(null) }
    var showShuffleConfirm by remember { mutableStateOf(false) }
    // 切列表 / 换排序后原选中项可能已不在列表里，收敛一次比在渲染时过滤更省心
    LaunchedEffect(selectedPlaylistId, sorted.size) {
        if (selectedIds.isNotEmpty()) {
            val alive = sorted.mapTo(mutableSetOf()) { it.id }
            if (!alive.containsAll(selectedIds)) selectedIds = selectedIds intersect alive
        }
    }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        // 原来是裸 tween(220, FastOutSlowInEasing)：与其它"展开"动作的手感不一致
        animationSpec = Motion.standard(),
        label = "playlistArrow"
    )

    val currentPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId }
    val currentName = currentPlaylist?.name ?: stringResource(R.string.default_list)

    /**
     * 按字母索引跳转。
     *
     * 三段排序后同一个字母会出现两次（中文块的 A、英文块的 A），所以不能简单地取首个匹配：
     * 按"当前滚到哪一段"决定跳哪一段——已经在英文块里点 A 就跳英文的 A，
     * 否则跳中文的 A。这样两段都能被索引条够到，不必靠手滚。
     * 第三段（日韩/符号）的 initial 恒为 `#`，走 [SortKeyUtil.Tier.OTHER] 那条分支。
     */
    // 索引用哪一个字段的首字母：跟着当前排序字段走。
    // 按专辑排序时却用标题首字母跳，点 B 会落在某首标题以 B 开头的歌上，
    // 而它周围的专辑跟 B 毫无关系——索引条就成了装饰。
    fun initialOf(song: Song): String = when (sortMode) {
        SortMode.ALBUM -> SortKeyUtil.initial(SortKeyUtil.sortKey(song.displayAlbum))
        SortMode.ARTIST -> SortKeyUtil.initial(SortKeyUtil.sortKey(song.displayArtist))
        // 标题排序直接用扫描期算好的 initial，不重复转写
        else -> song.initial
    }

    // 字母 → 首个下标只随列表顺序算一次：拖拽时不再逐字母做 O(n) 全表扫
    // （ALBUM / ARTIST 排序下旧实现还会每首歌重算一次拼音）
    // 索引条不可见（多选 / 洗牌 / 非名称排序）时不需要算；尤其不能让自定义拖拽
    // 每换一格都触发一次 631 项的首字母预计算。
    val letterFirstIndex: Map<String, Int> = if (alphabetVisible) {
        remember(sorted, sortMode) {
            SortKeyUtil.firstIndexByInitial(sorted) { initialOf(it) }
        }
    } else {
        emptyMap()
    }

    fun jumpTo(letter: String) {
        val target = letterFirstIndex[letter] ?: return
        // 标准实现是瞬时跳转（上游 IndexBarPage 也是 scrollToItem）：气泡弹簧 / 震动 /
        // 字母模糊替换才是索引条的动效，列表滚动不该逐字母"追手指"
        scope.launch { listState.scrollToItem(target) }
    }

    /**
     * 洗牌：把当前列表打乱，并**同步重建播放队列**。
     *
     * 队列也要跟着换，否则会出现"列表里 A 在第 3 位，但播到 A 的时候下一首按旧顺序走"。
     * 当前正在播的那一首仍然留在原位、进度不动（`PlaybackController.shuffleQueue`
     * 的语义），只是因为列表顺序变了，它在列表里的位置会跟着变——这是用户点随机后
     * 期待看到的结果。
     */
    fun doShuffle() {
        val shuffled = sorted.shuffled()
        library.applyShuffle(selectedPlaylistId, shuffled)
        // 队列按新顺序重建；当前曲目用 controller 侧的能力保住在播的那一首
        controller.playListShuffled(shuffled, listId = selectedPlaylistId)
        scope.launch { listState.glideToItem(0, density) }
        AppSnackbar.show(context, R.string.shuffle_done)
    }

    // ---------- 从其它 Tab 切回列表：首帧不要播列表动效 ----------
    // Tab 切换会销毁并重建组合，列表项对 LazyColumn 来说算"首次出现"，
    // animateItem 的淡入会把当屏所有行重播一次——用户看到的就是"切回来列表闪了一下"。
    // 等一帧（让首帧按无动画布局画出去）再打开动效，之后的排序/显示变化照常有动画。
    var listAnimated by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        listAnimated = true
    }

    // ---------- 双指拖选：从按下那一行开始刷 ----------
    /** 刷选是否正在进行（松手即 false） */
    var selectActive by remember { mutableStateOf(false) }
    /** 两指此刻按在列表上的位置（屏幕坐标 → 列表自身坐标，见手势注释）；NaN = 没按住 */
    var selectHoldY by remember { mutableFloatStateOf(Float.NaN) }
    /** 上一次已经翻到哪一行：只用来算"这一帧新扫过了哪几行" */
    var selectLastRow by remember { mutableIntStateOf(-1) }
    /** 双指按住中：行不能再亮起按下反馈（否则会先亮一圈涟漪再被打断） */
    var twoFingerDown by remember { mutableStateOf(false) }

    /** 列表内容坐标 y → 行下标；-1 = 落在行外（间隙 / 列表底部之外） */
    fun rowIndexAt(y: Float): Int =
        listState.layoutInfo.visibleItemsInfo
            .firstOrNull { y >= it.offset && y < it.offset + it.size }
            ?.index ?: -1

    /**
     * 翻转 [lo]..[hi] 这一段：没选的变选中、已选的变取消。
     *
     * 判定挂**被经过的那一行自己的状态**上，与手势方向无关：
     * 未选中的歌，上滑下滑都选中它；已选中的歌，上滑下滑都取消它。
     * 于是"往下刷是选、往回刷是撤销"是自然结果——回退时经过的正是刚选上的那些行。
     *
     * 不能写成"按区间整体设成选中/取消"（第一版就是这样）：
     * 起手行未选时整段都是"选中"模式，往回刷碰到的还是刚选中的行，
     * 只会把它们再设成选中一次，看着就是"越刷越多、取消不掉"（实测）。
     */
    fun toggleRows(lo: Int, hi: Int) {
        if (lo < 0 || hi < lo || hi >= sorted.size) return
        // 一次结构复制 + 就地增删。原来是 `(selectedIds - ids) + (ids - selectedIds)`：
        // 每跨过一行就要做三次全量集合运算（两次差集各自新建一份 HashSet）。
        // 手指快速刷过 20 行 ≈ 20 次 × 三次全量，全部落在主线程的帧里。
        val next = selectedIds.toMutableSet()
        for (i in lo..hi) {
            val id = sorted[i].id
            // 选中的取消、没选的选上：与被经过的那一行自己的状态有关，与手势方向无关
            if (!next.remove(id)) next.add(id)
        }
        selectedIds = next
    }

    /**
     * 把"从上一次停住的行到当前行"这一段翻转掉。
     * 区间**不含**上一次那一行：它已经翻过了，再翻一次就变回去了
     * （手指在原行上抖一下，那一行会闪一下）。
     */
    fun toggleTo(y: Float) {
        val cur = rowIndexAt(y)
        val last = selectLastRow
        if (cur < 0) return
        if (last < 0) {
            selectLastRow = cur
            return
        }
        if (cur == last) return
        if (cur > last) toggleRows(last + 1, cur) else toggleRows(cur, last - 1)
        selectLastRow = cur
    }

    // ---------- 刷选停在上/下三分之一处，列表持续滚动 ----------
    // 以前只有"手指在动才滚"：手指一停、或者滑到屏幕外面，列表就不动，
    // 长列表里想选到屏外只能反复抬手重按，非常难用。
    // 现在按区域给速度：越过上/下三分之一的边界就开始滚，越靠边越快；
    // 手指不动，列表也会一直滚，滚过去的新行照样逐个翻转。
    LaunchedEffect(selectActive) {
        if (!selectActive) return@LaunchedEffect
        val maxStepPx = with(density) { 9.dp.toPx() }
        while (selectActive) {
            withFrameNanos { }
            val y = selectHoldY
            if (y.isNaN()) continue
            val info = listState.layoutInfo
            val top = info.viewportStartOffset.toFloat()
            val bottom = info.viewportEndOffset.toFloat()
            // 触发带 = 视口高度的 1/3，与需求一致（上 1/3 / 下 1/3）
            val band = ((bottom - top) / 3f).coerceAtLeast(1f)
            val depth = when {
                y < top + band -> -((top + band - y) / band)
                y > bottom - band -> (y - (bottom - band)) / band
                else -> 0f
            }
            if (depth == 0f) continue
            // 刚过线也要有速度（0.25 起步），否则"停在边界上"看着像没反应
            val magnitude = 0.25f + 0.75f * kotlin.math.abs(depth).coerceAtMost(1f)
            val step = maxStepPx * magnitude * if (depth < 0f) -1f else 1f
            if (listState.dispatchRawDelta(step) != 0f) {
                // 列表动了 → 手指底下换了一行，继续按新行翻转
                toggleTo(y)
            }
        }
    }

    // ---------- 自定义排序：长按拖拽重排 ----------
    // 只在「自定义 + 默认列表 + 非多选 + 没洗过牌」时可用：
    // 洗过牌的列表顺序由随机结果决定，拖了也留不住，等于白拖。
    val customDragEnabled = sortMode == SortMode.CUSTOM &&
        selectedPlaylistId == Playlist.DEFAULT_ID &&
        !selectionMode &&
        shuffleOrder == null

    // 整个拖拽期间 onMove 必须是同一个实例，所以直接闭包引用 dragState
    //（remember 出来的对象，跨重组不变，换成参数传进来就会丢状态）
    val reorder = remember(listState) {
        ReorderState(listState) { from, to ->
            dragState.move(from, to)
        }
    }
    // 长按后松手那一下同时会被 clickable 当成点击（拖拽检测器不消费抬起事件）。
    // 用时间戳而不是布尔量挡它：布尔量在"这次点击没被触发"时会残留下来，吞掉下一次真实点击。
    var lastDragEndAt by remember { mutableLongStateOf(0L) }

    fun finishDrag() {
        if (!reorder.dragging) return
        reorder.release(scope)
        lastDragEndAt = System.currentTimeMillis()
        onCustomOrderChange(dragState.currentIds())
    }

    // 拖到上下边缘时自动滚动：六七百首的列表，不自动滚就只能在一屏之内挪位置。
    //
    // 判定用「这一行**真的越出**视口」而不是「离边缘不到 N dp」：
    // 后者会在长按那一刻就误触发——用户按住屏幕最上面的那一行（它的位移本来就是 0），
    // 判定直接成立，于是一动不动就把列表一路滚到顶部（实测过，滚了整整五行）。
    //
    // 越界才滚还有个好处：天然自限。滚一下就把它推回视口内，overTop 随之归零，
    // 于是"手指不继续推就不再滚"，不会一路飞出去。
    LaunchedEffect(reorder.dragging) {
        if (!reorder.dragging) return@LaunchedEffect
        val maxRate = with(density) { 96.dp.toPx() }
        while (isActive) {
            withFrameNanos { }
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == reorder.draggingIndex }
                ?: continue
            val top = item.offset + reorder.dragOffset
            val bottom = top + item.size
            // >0 表示行顶已经越过视口顶 / 行底越过视口底
            val overTop = info.viewportStartOffset - top
            val overBottom = bottom - info.viewportEndOffset
            // 0.22 是试出来的比率：越界越深滚得越快，上限 maxRate
            val delta = when {
                overTop > 0f -> -(overTop.coerceAtMost(maxRate) * 0.22f)
                overBottom > 0f -> overBottom.coerceAtMost(maxRate) * 0.22f
                else -> 0f
            }
            if (delta != 0f) reorder.onScrolled(listState.scrollBy(delta))
        }
    }

    // 浮层必须留在同一窗口才能"真模糊"——跨窗口的 Popup 拿不到背后画面。
    // 于是把浮层画成同层的兄弟节点，而不是 Popup。
    //
    // **这里不再有 haze**：真模糊由 `backdrop` 库（RenderEffect）提供，
    // 而这些浮层在**内容采集节点内部**，采样它同样会构成渲染树环引用 → native crash，
    // 所以它们走实心面（`FloatingSurface` 默认 Solid）。
    var dropdownOrigin by remember { mutableStateOf(Offset.Zero) }
    var dropdownHeight by remember { mutableIntStateOf(0) }
    var sortOrigin by remember { mutableStateOf(Offset.Zero) }
    var sortSize by remember { mutableStateOf(IntSize.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    // 锚点用 positionInRoot（窗口坐标），而浮层坐标是相对本容器的：
    // 本容器在 AppScaffold 的 statusBars padding 之内，两者差一个状态栏高度（实测 40dp）
    var containerOrigin by remember { mutableStateOf(Offset.Zero) }

    // 用普通 Box + onSizeChanged 而不是 BoxWithConstraints：
    // 后者是 SubcomposeLayout，子组合里的浮层拿不到正确的全局坐标，
    // 表现就是浮层锚点对不齐。
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .onGloballyPositioned { containerOrigin = it.positionInRoot() }
    ) {
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
        // 顶部：列表选择器（点击弹出浮层）+ 搜索
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 顶部区域双击 → 按手势绑定返回列表顶部（不消费点击，搜索与选择器照常可用）
                .topAreaDoubleTap { scope.launch { listState.glideToItem(0, density) } }
                .padding(start = Space.gutter, end = Space.gutter, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Top
        ) {
            // 浮层的锚点：宽度由这个 Box 决定，浮层照抄，视觉上"从卡片里长出来"
            Box(
                modifier = Modifier
                    .weight(1f)
                    .onSizeChanged { anchorWidth = it.width }
                    .onGloballyPositioned { coords ->
                        dropdownOrigin = coords.positionInRoot()
                        dropdownHeight = coords.size.height
                    }
            ) {
                FloatingSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(Radius.card),
                    shadow = Elevation.card
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expanded = !expanded }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = currentName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            // 单一图标 + 旋转，比换两个 ImageVector 多一帧的过渡感
                            imageVector = AppIcons.chevronDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(Size.iconNormal)
                                .rotate(arrowRotation)
                        )
                    }
                }

            }
            IconButton(
                onClick = onSearchClick,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Icon(
                    imageVector = AppIcons.search,
                    contentDescription = stringResource(R.string.action_search),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(Size.iconNormal)
                )
            }
        }

        // 数量 + 多选 + 排序。行高 48dp 与触控下限对齐：以前整行只有 28dp、图标 20dp 还不可点。
        // 普通态与多选态**共用同一行、同一组槽位**，只有槽内内容切换——
        // 这样进出多选时下方的列表不跳，切换本身交给槽位内的上下滑动 + 淡化。
        ListToolRow(
            selectionMode = selectionMode,
            count = selectedIds.size,
            total = sorted.size,
            allSelected = sorted.isNotEmpty() && selectedIds.size == sorted.size,
            shuffleEnabled = sorted.size >= 2,
            onShuffle = { showShuffleConfirm = true },
            onEnterSelection = { inSelection = true },
            onExit = ::exitSelection,
            onToggleAll = {
                selectedIds = if (sorted.isNotEmpty() && selectedIds.size == sorted.size) {
                    emptySet()
                } else {
                    sorted.mapTo(mutableSetOf()) { it.id }
                }
            },
            onAddToPlaylist = { showBulkPlaylistPicker = true },
            onHide = {
                onHideSongs(selectedIds)
                exitSelection()
            },
            onSortClick = { showSortMenu = true },
            sortAnchor = Modifier.onGloballyPositioned { coords ->
                sortOrigin = coords.positionInRoot()
                sortSize = coords.size
            },
            onDoubleTapTop = { scope.launch { listState.glideToItem(0, density) } }
        )

        if (sorted.isEmpty()) {
            // 还没扫完就先留白：直接显示「没有找到本地音乐」会在启动那一瞬间闪一下，
            // 用户看到的是"先说没有、0.3 秒后又有了"，比空白难受得多。
            // 扫描完成（completed）之后才允许下"确实没有歌"的结论。
            if (!scanCompleted) {
                Box(modifier = Modifier.fillMaxSize())
            } else if (selectedPlaylistId != Playlist.DEFAULT_ID && songs.isNotEmpty()) {
                // 自建列表为空 ≠ 媒体库为空：这时提示"没有找到本地音乐"会让人以为歌都没了
                EmptyState(
                    message = stringResource(R.string.playlist_empty),
                    hint = stringResource(R.string.playlist_empty_hint),
                    icon = AppIcons.playlistPlay
                )
            } else {
                LibraryEmptyState(
                    hasSource = mediaSource.hasAnySource,
                    onOpenMediaSource = onOpenMediaSource
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    // 双指拖选手势挂在**列表自己**身上：这样回调里的 y 就是列表内容坐标，
                    // 与 visibleItemsInfo 的 offset 同一套基准，不必再在窗口坐标之间换算。
                    // 松手（或两指少了一根）就结束这一段：多选态与已选项都留着，交给用户继续操作。
                    modifier = Modifier.twoFingerDragSelect(
                        enabled = multiSelectGesture,
                        onStart = { y ->
                            inSelection = true
                            selectActive = true
                            selectHoldY = y
                            val idx = rowIndexAt(y)
                            selectLastRow = idx
                            // 起手那一行立刻翻转：按住哪一行、哪一行就先亮/先灭，
                            // 用户才知道"现在从这儿开始刷"，也才知道这一趟是在选还是在取消
                            if (idx >= 0 && idx < sorted.size) {
                                toggleRows(idx, idx)
                            }
                        },
                        onDrag = { y, dy ->
                            selectHoldY = y
                            // 列表跟着手指一起滚。系数 0.6 而不是 1：手指自己也在动，
                            // 1:1 时手指扫过内容的速度会翻倍，按不住。
                            // 「停在边缘不动也滚」交给上面那个 LaunchedEffect。
                            listState.dispatchRawDelta(dy * 0.6f)
                            toggleTo(y)
                        },
                        onEnd = {
                            selectActive = false
                            selectHoldY = Float.NaN
                            selectLastRow = -1
                        },
                        // 双指一按住就把行的按下反馈收掉：否则会先亮一圈涟漪再被打断
                        onMultiTouchChange = { twoFingerDown = it }
                    ),
                    // 底部留出胶囊高度：内容会滚到胶囊背后被毛玻璃糊住；
                    // 右侧让出 24dp 给字母索引。40dp 时三点按钮与字母之间空了 56dp，
                    // 三点孤零零飘在中间（用户反馈"间距过大"）；24dp 后视觉间隙约 12dp。
                    contentPadding = PaddingValues(
                        end = if (alphabetVisible) 24.dp else 0.dp,
                        bottom = LocalBottomInset.current + 8.dp
                    )
                ) {
                    // key 走 rowSlots（普通 List 下标读取，不触发快照订阅）；拖拽模式下每格 key 稳定，
                    // 换位时只有被移动的两行内容真正变化；contentType 全部同质
                    items(
                        count = sorted.size,
                        key = { index -> rowSlots[index] },
                        contentType = { 0 }
                    ) { index ->
                        val song = sorted[index]
                        // 拖拽过程中 index 会跟着换位变，回调里必须读"当前"下标，
                        // 闭包捕获旧下标会让下一次换位从错误的位置算起
                        val liveIndex by rememberUpdatedState(index)
                        val dragged = reorder.draggingIndex == index
                        // 长按 500ms 触发 dragStart，这一步把行放大到 1.05 并压上阴影。
                        // 浮起程度 lift 由 ReorderState 的 settling 决定：
                        //   起手 → 1（140ms 起）；松手 → 同帧回到 0，用的是落位弹簧那条 spec，
                        //   于是"缩小回落"和"位移归零"一起收尾。
                        //   旧版两件事分开做（位移先收、缩放后缩 160ms），看着就是"卡了一下"。
                        val lift by animateFloatAsState(
                            targetValue = if (dragged && !reorder.settling) 1f else 0f,
                            animationSpec = if (reorder.settling) {
                                settleSpring()
                            } else {
                                // 走 token：拖起/放下的 140ms 也要按「高级视觉动效」缩放
                                Motion.scaled(140)
                            },
                            label = "dragLift"
                        )
                        SongRow(
                            // 注意这里不能写 `Modifier.animateListItem(...)`——它是 LazyItemScope
                            // 的扩展，接收者是当前 lambda，不是 Modifier。
                            modifier = Modifier
                                .then(
                                    when {
                                        !customDragEnabled -> animateListItem(index, animated = listAnimated)
                                        // 拖着的那一行：不做位移动画（槽位跳格由 dragOffset 抵消），
                                        // 改成"抬起来"——放大、加深阴影、盖到其它行之上
                                        dragged -> Modifier
                                            .zIndex(1f)
                                            .graphicsLayer {
                                                translationY = reorder.dragOffset
                                                val scale = 1f + 0.05f * lift
                                                scaleX = scale
                                                scaleY = scale
                                            }
                                            .shadow(
                                                Elevation.floating,
                                                RoundedCornerShape(Radius.card)
                                            )
                                            .background(
                                                MaterialTheme.colorScheme.surface,
                                                RoundedCornerShape(Radius.card)
                                            )
                                        // 其余行：180ms 让位
                                        else -> animateReorderItem()
                                    }
                                )
                                .then(
                                    if (customDragEnabled) {
                                        Modifier.pointerInput(song.id) {
                                            detectDragGesturesAfterLongPress(
                                                // 长按超时用系统值（500ms），与需求一致
                                                onDragStart = { reorder.start(liveIndex) },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    reorder.dragBy(amount.y)
                                                },
                                                onDragEnd = { finishDrag() },
                                                onDragCancel = { finishDrag() }
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }
                                ),
                            song = song,
                            onClick = {
                                when {
                                    // 长按拖拽松手的那一下不算点击，否则拖完顺带播放了
                                    customDragEnabled &&
                                        System.currentTimeMillis() - lastDragEndAt < 350L -> Unit
                                    selectionMode -> toggleSelection(song.id)
                                    else -> {
                                        controller.play(sorted, index, listId = selectedPlaylistId)
                                        // 点歌即进播放页：用户点一首歌的意图是"我要听这首"，
                                        // 停在列表上只能靠底栏高亮猜有没有生效
                                        onOpenPlayer()
                                    }
                                }
                            },
                            onMoreClick = { onSongMore(song) },
                            isPlaying = song.id == currentRowId,
                            // 暂停时跳动条要停：isPlaying 表示"当前是这一首"，不是"正在出声"。
                            // queuedHere 为假时这一行只是本列表的记忆，没有在出声，同样要停。
                            audioActive = queuedHere && audioPlaying,
                            selectionMode = selectionMode,
                            selected = song.id in selectedIds,
                            // 多选中长按仍然可以切换选中（顺手）。
                            // 普通态给的是空 lambda 而不是 null：null 时 combinedClickable 会把
                            // "按住不放再松手"当成点击（长按多选取消之后，按住 1 秒会直接把歌播了）；
                            // 空 lambda 让系统在长按超时时吃掉这次手势，什么都不发生。
                            // 自定义排序下不传，长按留给拖拽。
                            onLongClick = when {
                                selectionMode -> ({ toggleSelection(song.id) })
                                customDragEnabled -> null
                                else -> ({ })
                            },
                            // 双指按住时把按下反馈收掉：否则两指落下的几十毫秒里
                            // 行会先亮一圈涟漪再被手势打断，看着像误触
                            pressSuppressed = twoFingerDown
                        )
                    }
                }
                if (alphabetVisible) AlphabetIndex(
                    onLetterSelected = { jumpTo(it) },
                    descending = sortDescending,
                    // 触摸条仍比标准的 20dp 宽一档：原来贴死右边缘，用户反馈"过于靠右"，
                    // 左移一档后触摸区右端刚好落在三点按钮槽位之外，不会抢走三点的点击。
                    // 标准版改的是紧凑布局与气泡动效，宽度保留这一处的调校。
                    barWidth = 28.dp,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
                // 定位浮层单独成一个组合作用域（F-05）：`layoutInfo` / `playingIndex`
                // 的读取只让这一小块失效，跳转或滚动时不再整屏重组 LazyColumn 与可见行。
                LocateOverlay(
                    listState = listState,
                    sorted = sorted,
                    queuedHereState = queuedHereState,
                    playingIdState = playingIdState,
                    lastPlayedIdState = lastPlayedIdState,
                    selectionMode = selectionMode,
                    onLocate = { index ->
                        scope.launch { listState.glideToItem(index, density) }
                    }
                )
            }
        }

    }
        }
        // ---------- 页内浮层 ----------
        // 三处都从 Popup 改成同层 overlay：省掉 Popup 独立窗口在深色模式下的取色不一致，
        // 也让浮层与页面处在同一个合成层里（玻璃件的阴影/高光才不会断在窗口边界上）。
        //
        // 遮罩与开合动效由 AppMenuOverlay 自己管：它会在关闭时保留组合到退场结束，
        // 页面这层只负责接返回键（Popup 的 focusable 原先自动吃返回，换成同层后得自己接）。
        BackHandler(enabled = expanded || showSortMenu || showBulkPlaylistPicker) {
            expanded = false
            showSortMenu = false
            showBulkPlaylistPicker = false
        }

        val gapPx = with(density) { 8.dp.toPx() }
        val yPx = dropdownOrigin.y + dropdownHeight + gapPx
        // 下方空间不够就压高度并内部滚动，而不是翻到上方：列表选择器贴着列表顶部，
        // 翻上去会盖住它自己的触发器，用户反而不知道点开了什么
        val gutterPx = with(density) { Space.gutter.toPx() }
        // 换算到容器坐标再算剩余高度：yPx 是窗口坐标，直接减容器高度会多扣一个状态栏
        val yInContainer = yPx - containerOrigin.y
        val available = with(density) {
            (containerSize.height - yInContainer - gutterPx)
                .coerceAtLeast(160.dp.toPx())
                .toDp()
        }
        AppMenuOverlay(
            visible = expanded,
            onDismissRequest = { expanded = false },
            panelOffset = IntOffset(
                (dropdownOrigin.x - containerOrigin.x).toInt(),
                (dropdownOrigin.y + dropdownHeight + gapPx - containerOrigin.y).toInt()
            ),
            // 宽度照抄触发器：视觉上仍是从这张卡片里长出来
            width = with(density) { anchorWidth.toDp() },
            growFrom = AppMenuGrow.TopCenter,
            maxHeight = minOf(420.dp, available),
        ) {
            // 默认列表永远排第一且没有「移除」——它是"全部歌曲"的别名，删不掉
            PlaylistOption(
                name = stringResource(R.string.default_list),
                selected = selectedPlaylistId == Playlist.DEFAULT_ID,
                onClick = {
                    library.selectPlaylist(Playlist.DEFAULT_ID)
                    expanded = false
                }
            )
            playlists.forEach { playlist ->
                PlaylistOption(
                    name = playlist.name,
                    selected = selectedPlaylistId == playlist.id,
                    onClick = {
                        library.selectPlaylist(playlist.id)
                        expanded = false
                    },
                    onRemove = { removeTarget = playlist; showRemoveConfirm = true }
                )
            }
            // 末项永远是「新建列表」
            PlaylistOption(
                name = stringResource(R.string.playlist_new),
                selected = false,
                showAddIcon = true,
                onClick = {
                    expanded = false
                    newName = ""
                    showCreateDialog = true
                }
            )
        }

        val sortGapPx = with(density) { 4.dp.toPx() }
        // 屏幕边距用菜单标准的 12dp（原来是页面 gutter 16dp，浮层比页面内容更贴边一点）
        val marginPx = with(density) { AppMenuDefaults.ScreenMargin.toPx() }
        val popupWidthPx = with(density) { AppMenuDefaults.Width.toPx() }
        val windowWidthPx = containerSize.width.toFloat()
        // 右缘对齐排序按钮，再夹进左右安全边距：按钮本身离屏幕右边只有 4dp，
        // 严格对齐会让浮层贴边
        val xPx = (sortOrigin.x + sortSize.width - popupWidthPx - containerOrigin.x)
            .coerceAtLeast(marginPx)
            .coerceAtMost(windowWidthPx - popupWidthPx - marginPx)
        val sortYPx = sortOrigin.y + sortSize.height + sortGapPx
        AppMenuOverlay(
            visible = showSortMenu,
            onDismissRequest = { showSortMenu = false },
            panelOffset = IntOffset(
                (xPx - containerOrigin.x).toInt(),
                (sortYPx - containerOrigin.y).toInt()
            ),
            width = AppMenuDefaults.Width,
            growFrom = AppMenuGrow.TopEnd,
        ) {
            // 方向开关放在字段之上：先定"哪头在前"，再挑"比什么"，
            // 这样切换字段时用户已经看见方向，不会选完才发现是从小到大。
            // 自定义顺序下不显示：那个顺序是用户拖出来的，没有"升/降"可言。
            if (sortMode != SortMode.CUSTOM) {
                SortDirectionToggle(
                    descending = sortDescending,
                    onChange = onSortDescendingChange,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(Modifier.height(6.dp))
            }
            SortMode.entries.forEach { mode ->
                SortOptionRow(
                    label = stringResource(mode.labelRes()),
                    selected = mode == sortMode,
                    onClick = {
                        showSortMenu = false
                        if (mode == SortMode.CUSTOM) {
                            // 以"现在看到的顺序"作为自定义的起点：否则一进自定义，
                            // 列表会先跳回扫描顺序，用户刚才看的那一屏全乱了
                            val seed = if (customOrder.isEmpty()) {
                                sorted.map { it.id }
                            } else {
                                customOrder
                            }
                            dragState.resetToIds(seed)
                            if (customOrder != seed) onCustomOrderChange(seed)
                            // 随机顺序会盖住自定义顺序（见 sorted 的分支），先清掉，
                            // 不然拖了半天列表纹丝不动
                            library.clearShuffle(selectedPlaylistId)
                        }
                        onSortModeChange(mode)
                    }
                )
            }
        }

        // 批量加入歌单：居中玻璃浮层。再弹一个 bottom sheet 会把列表遮掉大半，
        // 而此刻用户正需要看着选中数量来决定加到哪个列表
        AppMenuOverlay(
            visible = showBulkPlaylistPicker,
            onDismissRequest = { showBulkPlaylistPicker = false },
            panelOffset = IntOffset.Zero,
            width = AppMenuDefaults.Width,
            growFrom = AppMenuGrow.Center,
            centered = true,
        ) {
            Text(
                text = stringResource(R.string.playlist_add_to),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = AppMenuDefaults.ItemHorizontal, top = 6.dp, bottom = 6.dp)
            )
            playlists.forEach { playlist ->
                PlaylistPickRow(name = playlist.name) {
                    showBulkPlaylistPicker = false
                    onAddSongsToPlaylist(playlist, selectedIds)
                    // 批量动作完成即退出多选：留在"不带选中项的多选态"没有意义
                    exitSelection()
                }
            }
            PlaylistPickRow(
                name = stringResource(R.string.playlist_new),
                isCreate = true
            ) {
                showBulkPlaylistPicker = false
                bulkCreatePending = selectedIds
                newName = ""
                showCreateDialog = true
            }
        }
    }

    // 一直组合、只翻 visible：关闭时 composable 若被移除，退场动画就没机会跑
    run {
        AppDialog(
            visible = showShuffleConfirm,
            onDismissRequest = { showShuffleConfirm = false },
            title = stringResource(R.string.shuffle_confirm_title),
            message = stringResource(R.string.shuffle_confirm_message, sorted.size),
            actions = listOf(
                AppDialogAction(stringResource(R.string.action_cancel), AppDialogRole.Cancel),
                AppDialogAction(stringResource(R.string.action_confirm), AppDialogRole.Primary) {
                    doShuffle()
                },
            )
        )
    }

    run {
        AppDialog(
            visible = showCreateDialog,
            onDismissRequest = { showCreateDialog = false; newName = ""; bulkCreatePending = null },
            title = stringResource(R.string.playlist_new),
            content = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.playlist_name_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            actions = listOf(
                AppDialogAction(stringResource(R.string.action_cancel), AppDialogRole.Cancel),
                AppDialogAction(
                    label = stringResource(R.string.action_confirm),
                    role = AppDialogRole.Primary,
                    enabled = newName.isNotBlank(),
                ) {
                    val name = newName
                    val pending = bulkCreatePending
                    if (pending != null) {
                        // 批量新建：创建与加歌都交给上层，失败提示也只能在那里拼（要带上列表名）
                        onCreatePlaylistAndAddSongs(name, pending)
                        exitSelection()
                    } else {
                        scope.launch {
                            val created = library.createPlaylist(name)
                            val message = if (created == null) {
                                context.getString(R.string.playlist_name_exists)
                            } else {
                                context.getString(R.string.playlist_created, created.name)
                            }
                            AppSnackbar.show(context, message)
                        }
                    }
                },
            )
        )
    }
    // 内容取自 removeTarget，可见性取 showRemoveConfirm：
    // 关闭动画的 160ms 里 target 若被置空，卡片上的列表名会先变成空字符串
    val removingTarget = removeTarget
    run {
        AppDialog(
            visible = showRemoveConfirm,
            onDismissRequest = { showRemoveConfirm = false },
            title = stringResource(R.string.playlist_remove_title),
            message = stringResource(R.string.playlist_remove_message, removingTarget?.name.orEmpty()),
            actions = listOf(
                AppDialogAction(stringResource(R.string.action_cancel), AppDialogRole.Cancel),
                AppDialogAction(
                    label = stringResource(R.string.action_confirm),
                    role = AppDialogRole.Destructive,
                ) {
                    // 关闭动画期间 target 仍有效（onDismissRequest 在 onClick 之后才翻）
                    removingTarget?.let { target ->
                        scope.launch {
                            library.removePlaylist(target.id)
                            AppSnackbar.show(context, context.getString(R.string.playlist_removed, target.name))
                        }
                    }
                },
            )
        )
    }
}

/**
 * 选择器里的一行。
 *
 * 「移除」只出现在自建列表上：默认列表是"全部歌曲"的别名，没有可移除的对象。
 * 点击整行=切换，点「移除」只弹确认不切换，所以两个 clickable 必须分开挂。
 */
@Composable
private fun PlaylistOption(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    showAddIcon: Boolean = false
) {
    // 行高 / 选中块 / 按压反馈统一走 AppMenuRow（样式照「动效与界面标准」的菜单项）
    AppMenuRow(
        onClick = onClick,
        selected = selected,
        // 右侧要放「移除」和「+」：end 少给 8dp，按钮自己带内边距，视觉左右仍是 16dp
        contentPadding = PaddingValues(start = AppMenuDefaults.ItemHorizontal, end = 8.dp),
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            color = AppMenuDefaults.contentColor(selected),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (onRemove != null) {
            Text(
                text = stringResource(R.string.media_source_remove),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .clip(RoundedCornerShape(Radius.small))
                    .clickable(onClick = onRemove)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        if (showAddIcon) {
            Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AppIcons.add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Size.iconNormal)
                )
            }
        }
    }
}

@StringRes
private fun SortMode.labelRes(): Int = when (this) {
    SortMode.TITLE -> R.string.sort_by_title
    SortMode.ALBUM -> R.string.sort_by_album
    SortMode.ARTIST -> R.string.sort_by_artist
    SortMode.DATE_ADDED -> R.string.sort_by_date_added
    SortMode.FILE_SIZE -> R.string.sort_by_file_size
    SortMode.DURATION -> R.string.sort_by_duration
    SortMode.PLAY_COUNT -> R.string.sort_by_play_count
    SortMode.CUSTOM -> R.string.sort_by_custom
}

/**
 * 「定位到当前播放」浮层。
 *
 * 单独抽出来的唯一目的是**缩小失效范围**：`playingIndex`（队列快照变化时重算）与
 * `locateVisible`（滚动时 `layoutInfo` 变化）原先和 `LazyColumn` 在同一个组合作用域里，
 * 布尔值一翻转就会把整个 Box（含列表与所有可见行）重新组合。现在这些读取只发生在
 * 这个小浮层内部，列表内容不受影响。
 *
 * 按钮的显隐时机、位置、样式与原先逐项一致。
 */
@Composable
private fun BoxScope.LocateOverlay(
    listState: LazyListState,
    sorted: List<Song>,
    queuedHereState: State<Boolean>,
    playingIdState: State<Long?>,
    lastPlayedIdState: State<Long?>,
    selectionMode: Boolean,
    onLocate: (Int) -> Unit
) {
    // 优先定位"真的在播的那首"；没有在播的歌时定位本列表的记忆行。
    // 播放中 playingId 每 500ms 变一次队列快照；indexOfFirst 移进 derivedStateOf：
    // 只有"目标 id 或列表顺序变了"才重算，普通重组不再扫全表。
    val playingIndexState = remember(sorted) {
        derivedStateOf {
            val id = if (queuedHereState.value) playingIdState.value else lastPlayedIdState.value
            if (id == null) -1 else sorted.indexOfFirst { it.id == id }
        }
    }
    val playingIndex = playingIndexState.value
    // 滚动时 layoutInfo 每帧都变，直接读会让整段重新组合；
    // 这里只关心"目标在不在屏幕上"这个布尔值，包一层让它只在翻转时才重组。
    val locateVisible by remember(playingIndex) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            playingIndex >= 0 && visible.isNotEmpty() &&
                visible.none { it.index == playingIndex }
        }
    }
    if (playingIndex >= 0 && !selectionMode && locateVisible) {
        LocateButton(
            onClick = { onLocate(playingIndex) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                // 必须让出底栏高度：内容区是铺满全屏的（edge-to-edge），
                // 只写 16dp 会把圆钮压到底栏胶囊背后，看不见也点不到。
                // end 从 20dp 抬到 34dp：28dp 宽的字母条就在最右侧，
                // 20dp 时圆钮右缘和字母条只差 8dp，视觉上贴在一起。
                .padding(end = 34.dp, bottom = LocalBottomInset.current + 12.dp)
        )
    }
}

/**
 * 浮在列表右下角的「定位到当前播放」小圆钮。
 *
 * 尺寸 30dp（2026-12-06 从 36dp 再收一档，用户反馈"略微缩小"）：它是个辅助动作，
 * 实心圆片压在列表上会盖住歌名右端。触控面积仍按 44dp 给足——
 * 视觉 30dp、可点 44dp，视觉重量降下来了，但按得着。
 *
 * 用实心主色而不是玻璃：列表本身是浅灰底，浮层玻璃在深色下会与底栏胶囊糊成一片，
 * 分不清哪个是导航、哪个是按钮。
 */
@Composable
private fun LocateButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 22.dp),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .shadow(Elevation.floating, CircleShape)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.locate,
                contentDescription = stringResource(R.string.action_locate_playing),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/** 排序浮层里的一行：选中项用主色 + 勾，未选中用正文色 */
@Composable
private fun SortOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    AppMenuRow(onClick = onClick, selected = selected) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = AppMenuDefaults.contentColor(selected),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            // 勾 20dp：与标准稿 Material 布局一致
            Icon(
                imageVector = AppIcons.check,
                contentDescription = stringResource(R.string.action_selected),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * 升序 / 降序两段开关。
 *
 * 移植自 Lucian UX/UI #416「Tabs」的滑块做法（MIT）：容器 4dp 内边距 + 14dp 圆角，
 * 滑块 10dp 圆角、白底、内描边 + 双层投影；滑块位移用 `cubic-bezier(.3,1.25,.45,1)`，
 * 控制点 y 大于 1 会轻微超调，落位时有"橡皮归位"的手感。
 * 去程/回程时长不对称（620ms / 380ms）也是原设计的意图：拖出去慢、弹回来快。
 */
@Composable
private fun SortDirectionToggle(
    descending: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val radius = RoundedCornerShape(14.dp)
    val thumbRadius = RoundedCornerShape(10.dp)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(radius)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), radius)
            .padding(4.dp)
    ) {
        val segWidth = maxWidth / 2
        val offset by animateDpAsState(
            targetValue = if (descending) segWidth else 0.dp,
            // 620/380 是两端位移长度不同时的补偿（走的路更长就多给点时间）
            animationSpec = Motion.scaled(
                durationMillis = if (descending) 620 else 380,
                easing = CubicBezierEasing(0.3f, 1.25f, 0.45f, 1f)
            ),
            label = "sortThumb"
        )
        Box(
            modifier = Modifier
                .offset(x = offset)
                .width(segWidth)
                .fillMaxHeight()
                .shadow(1.dp, thumbRadius)
                .background(MaterialTheme.colorScheme.surface, thumbRadius)
        )
        Row(modifier = Modifier.fillMaxSize()) {
            SortDirectionLabel(
                text = stringResource(R.string.sort_ascending),
                selected = !descending,
                modifier = Modifier.weight(1f)
            ) { onChange(false) }
            SortDirectionLabel(
                text = stringResource(R.string.sort_descending),
                selected = descending,
                modifier = Modifier.weight(1f)
            ) { onChange(true) }
        }
    }
}

@Composable
private fun SortDirectionLabel(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

/**
 * 工具行：数量 + 多选 + 排序。
 *
 * 普通态与多选态**共用同一行、同一组槽位**，只有槽里内容换掉。
 * 这样进出多选时下方列表不跳一格——如果换成"两条高度相同的行互相替换"，
 * 行本身是新的，`LazyColumn` 之外的那一叠内容仍然会闪一下。
 *
 * 槽内切换交给 [SlotSwitch]：上下滑动 + 淡化。为什么不给整行做交叉淡化：
 * 整行淡化时图标位置会跟着换，视觉上是"整排东西消失又出现"；
 * 分槽切换则是"每个位置换了张脸",位置本身是连续的。
 */
@Composable
private fun ListToolRow(
    selectionMode: Boolean,
    count: Int,
    total: Int,
    allSelected: Boolean,
    shuffleEnabled: Boolean,
    onShuffle: () -> Unit,
    onEnterSelection: () -> Unit,
    onExit: () -> Unit,
    onToggleAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onHide: () -> Unit,
    onSortClick: () -> Unit,
    sortAnchor: Modifier,
    onDoubleTapTop: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(Size.toolRowHeight)
            // 顶部区域双击 → 回到列表顶部（不消费点击，行内按钮照常可用）
            .topAreaDoubleTap(onDoubleTapTop)
            .padding(start = Space.gutter - 12.dp, end = Space.gutter - 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左槽（48dp 定宽）：普通态=随机，多选态=关闭
        SlotSwitch(
            selected = selectionMode,
            modifier = Modifier.size(Size.toolRowHeight)
        ) { sel ->
            if (sel) {
                IconButton(onClick = onExit, modifier = Modifier.size(Size.toolRowHeight)) {
                    Icon(
                        imageVector = AppIcons.close,
                        contentDescription = stringResource(R.string.action_exit_selection),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(Size.iconNormal)
                    )
                }
            } else {
                IconButton(
                    onClick = onShuffle,
                    // 一首歌洗牌没有意义
                    enabled = shuffleEnabled,
                    modifier = Modifier.size(Size.toolRowHeight)
                ) {
                    Icon(
                        imageVector = AppIcons.shuffle,
                        contentDescription = stringResource(R.string.action_shuffle),
                        tint = if (shuffleEnabled) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(Size.iconNormal)
                    )
                }
            }
        }
        // 计数：普通态"共 N 首"、多选态"已选 N 首"。
        // 多选态用主色 + 更大字号：此刻用户的眼睛就在这个数字上（决定还能不能继续选）
        SlotSwitch(
            selected = selectionMode,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            alignment = Alignment.CenterStart
        ) { sel ->
            if (sel) {
                Text(
                    text = stringResource(R.string.selection_count, count),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp)
                )
            } else {
                // 「共 N 首」拆成三段渲染：数字单独做成计数器式的滚动（删除歌曲 / 重新扫描
                // 媒体库让数量变化时，从旧值滚到新值）。前后两段仍取自同一条译好的整句模板
                // ——`songs_count` 用 0 格式化再切一刀，各语言的语序与量词都留在原文里，
                // 比新增 prefix/suffix 两条资源更不容易翻错。切不出来（某语言的句子里还有别的 0）
                // 就退回整句静态渲染，绝不让计数显示错。
                val template = stringResource(R.string.songs_count, 0)
                val zeroIndex = template.indexOf('0')
                val countDescription = stringResource(R.string.songs_count, total)
                if (zeroIndex >= 0 && template.count { it == '0' } == 1) {
                    val style = MaterialTheme.typography.bodySmall
                        .copy(fontWeight = FontWeight.SemiBold)
                    Row(
                        // 数字是 Canvas 画的，读屏要把这三段合并成一句「共 631 首」念出来
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .clearAndSetSemantics {
                                contentDescription = countDescription
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = template.substring(0, zeroIndex),
                            style = style,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        CounterText(
                            value = total,
                            style = style,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = template.substring(zeroIndex + 1),
                            style = style,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.songs_count, total),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }
        }
        // 右槽组：普通态=多选+排序，多选态=全选+加入歌单+隐藏。
        // 这组宽度会变（文字按钮比图标宽），所以让它自己带 sizeTransform 动一下宽度；
        // 左侧的图标与计数是定宽/权重，不会被这头的宽度变化推走。
        val specs = rememberSlotSpecs()
        AnimatedContent(
            targetState = selectionMode,
            modifier = Modifier.clipToBounds(),
            transitionSpec = { slotTransition(targetState, specs) },
            contentAlignment = Alignment.CenterEnd,
            label = "toolRightGroup"
        ) { sel ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sel) {
                    // 工具行里的文字按钮：Small 档（36dp 视觉 / 48dp 触控），与旁边的图标键同高
                    AppButton(
                        text = stringResource(
                            if (allSelected) R.string.action_select_none
                            else R.string.action_select_all
                        ),
                        variant = AppButtonVariant.Text,
                        size = AppButtonSize.Small,
                        onClick = onToggleAll
                    )
                    IconButton(onClick = onAddToPlaylist, modifier = Modifier.size(Size.toolRowHeight)) {
                        Icon(
                            imageVector = AppIcons.playlistAdd,
                            contentDescription = stringResource(R.string.playlist_add_to),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(Size.iconNormal)
                        )
                    }
                    IconButton(onClick = onHide, modifier = Modifier.size(Size.toolRowHeight)) {
                        Icon(
                            imageVector = AppIcons.hiddenSongs,
                            contentDescription = stringResource(R.string.action_hide_song),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(Size.iconNormal)
                        )
                    }
                } else {
                    IconButton(onClick = onEnterSelection, modifier = Modifier.size(Size.toolRowHeight)) {
                        Icon(
                            imageVector = AppIcons.multiSelect,
                            contentDescription = stringResource(R.string.action_multi_select),
                            // 与左侧「随机」、中间「共 N 首」同一个灰（onSurfaceVariant）：
                            // 这一行里图标比文字黑一档，看着像两个不同层级的元素，实际它们平级
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(Size.iconNormal)
                        )
                    }
                    IconButton(
                        onClick = onSortClick,
                        modifier = Modifier
                            .size(Size.toolRowHeight)
                            .then(sortAnchor)
                    ) {
                        Icon(
                            imageVector = AppIcons.sort,
                            contentDescription = stringResource(R.string.action_sort),
                            // 同样统一成行内的灰。原来这里用主色标"排序不是默认值"，
                            // 但整行就这一个蓝图标，读起来更像"可点的按钮"而不是"状态提示"，
                            // 当前排序法在排序菜单里已经有勾选标记可以看
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(Size.iconNormal)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 槽位切换用的四条 spec。
 *
 * 为什么打包成一个对象：`transitionSpec` 的 lambda **不是** @Composable 上下文，
 * 没法在里面调 `Motion.standard()`（它要读 `LocalReduceMotion`）。
 * 所以 spec 必须在组合期先算好，再作为闭包变量被 lambda 捕获。
 */
private class SlotSpecs(
    val slideIn: FiniteAnimationSpec<IntOffset>,
    val fadeIn: FiniteAnimationSpec<Float>,
    val slideOut: FiniteAnimationSpec<IntOffset>,
    val fadeOut: FiniteAnimationSpec<Float>
)

@Composable
private fun rememberSlotSpecs(): SlotSpecs {
    val reduce = LocalReduceMotion.current
    // 档位一变这套 spec 就要重算：`remember` 的 key 里必须带上系数，
    // 否则用户把"极致"调成"较少"之后，槽位切换还是按旧节奏走（实测过）。
    val factor = Motion.scaleFactor()
    return remember(reduce, factor) {
        if (reduce) {
            SlotSpecs(snap(), snap(), snap(), snap())
        } else {
            // 进入 240ms、退出 160ms：退出永远比进入快，否则"关掉"要等它慢慢走完
            SlotSpecs(
                Motion.tweenAt(factor, Motion.Duration.normal, Motion.Curve.emphasized),
                Motion.tweenAt(factor, Motion.Duration.normal, Motion.Curve.emphasized),
                Motion.tweenAt(factor, Motion.Duration.fast, Motion.Curve.exit),
                Motion.tweenAt(factor, Motion.Duration.fast, Motion.Curve.exit)
            )
        }
    }
}

/**
 * 槽位内的上下切换：新内容从下往上进、旧内容往上走，配淡化。
 *
 * 方向跟着 targetState 走——进多选是一套，退多选是反的一套，
 * 用户的体感是"翻过去"和"翻回来"，而不是两个内容各自随机滑动。
 */
private fun slotTransition(selected: Boolean, specs: SlotSpecs): ContentTransform {
    val dir = if (selected) 1 else -1
    val enter = slideInVertically(animationSpec = specs.slideIn) { h -> h * dir } +
        fadeIn(animationSpec = specs.fadeIn)
    val exit = slideOutVertically(animationSpec = specs.slideOut) { h -> -h * dir } +
        fadeOut(animationSpec = specs.fadeOut)
    // 直接构造而不走 using(null)：using 是 androidx.compose.animation 里的顶层扩展，
    // 得单独 import；传 null 的语义就是「尺寸不做动画」
    return ContentTransform(enter, exit, sizeTransform = null)
}

/**
 * 一个槽位 + 槽内的上下切换。
 *
 * `using(null)`（关掉 SizeTransform）是刻意的：槽位大小由外层布局决定（定宽 / 权重 / 内容包裹），
 * 让 AnimatedContent 自己动尺寸的话，切换过程中槽会先缩到旧内容宽度再长回来，
 * 整行图标会左右抖一下。
 */
@Composable
private fun SlotSwitch(
    selected: Boolean,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    content: @Composable (Boolean) -> Unit
) {
    val specs = rememberSlotSpecs()
    AnimatedContent(
        targetState = selected,
        // clipToBounds 是必须的：滑动中的内容会超出槽位边界，不裁就会盖到相邻槽和列表首行上
        modifier = modifier.clipToBounds(),
        transitionSpec = { slotTransition(targetState, specs) },
        contentAlignment = alignment,
        label = "toolSlot"
    ) { sel ->
        // 槽内**自己撑满**再对齐，而不是把对齐交给 AnimatedContent：
        // AnimatedContent 的容器高度是"内容测出来多高就多高"，文字行高一变（bodySmall ↔ titleMedium），
        // 容器就跟着变，文字永远贴着容器顶边——真机上看到的就是"共 N 首/已选 N 首 太靠上"。
        // 撑满之后槽高由外层 48dp 工具行决定，两段文字都稳定居中。
        Box(Modifier.fillMaxSize(), contentAlignment = alignment) {
            content(sel)
        }
    }
}

/** 批量歌单浮层里的一行：行高 / 选中块沿用菜单项，末项「新建列表」用主色区分动作 */
@Composable
private fun PlaylistPickRow(name: String, isCreate: Boolean = false, onClick: () -> Unit) {
    AppMenuRow(onClick = onClick) {
        Icon(
            imageVector = if (isCreate) AppIcons.add else AppIcons.playlistPlay,
            contentDescription = null,
            tint = if (isCreate) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(Size.iconSmall)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isCreate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
