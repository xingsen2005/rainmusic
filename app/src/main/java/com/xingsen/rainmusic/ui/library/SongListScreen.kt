package com.xingsen.rainmusic.ui.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.Playlist
import com.xingsen.rainmusic.data.SortMode
import com.xingsen.rainmusic.data.SortKeyUtil
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AlphabetIndex
import com.xingsen.rainmusic.ui.common.animateListItem
import com.xingsen.rainmusic.ui.common.EmptyState
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.LocalBottomInset
import com.xingsen.rainmusic.ui.common.LocalHazeState
import com.xingsen.rainmusic.ui.common.SongRow
import com.xingsen.rainmusic.ui.gesture.topAreaDoubleTap
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.viewmodel.LibraryViewModel
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.xingsen.rainmusic.ui.common.GlassSurface
import com.xingsen.rainmusic.ui.theme.LocalGlass
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.common.GlassDialog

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
    /** 播放次数（"按播放次数"排序要读它；从没播过的按 0 算） */
    playCounts: Map<Long, Int>,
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
    // 首次扫描完成过就再也不回到"加载中"：之后的空列表是真实结果，
    // 显示引导比显示空白有用
    val scanCompleted = scanState.completed || library.allSongs.value.isNotEmpty()
    // Tab 间切换会销毁组合，滚动位置从 ViewModel 恢复并在离开时回写
    val savedScroll = remember { library.scrollPositionFor("songs") }
    val listState = rememberLazyListState(savedScroll.first, savedScroll.second)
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
    val sorted = remember(displaySongs, selectedPlaylistId, sortMode, sortDescending, shuffleOrder, playCounts) {
        val ordered = if (shuffleOrder == null) {
            if (selectedPlaylistId == Playlist.DEFAULT_ID) {
                displaySongs.sortedWith(sortMode.comparator(sortDescending, playCounts))
            }
            else displaySongs
        } else {
            val byId = displaySongs.associateBy { it.id }
            // 用当前数据重建：被删掉的歌自然消失，新加的歌追加在末尾
            val restored = shuffleOrder.mapNotNull { byId[it] }
            val restoredIds = restored.mapTo(mutableSetOf()) { it.id }
            restored + displaySongs.filterNot { it.id in restoredIds }
        }
        ordered
    }
    // 正在播放的曲目在列表中以主色高亮。
    // 判定要区分两种"当前曲目"：
    //   1. 队列就是从本列表建起来的 → 用队列的当前曲目（真的在播，跳动条会动）；
    //   2. 队列来自别的列表 / 搜索结果 / 专辑页 → 用本列表自己的记忆，
    //      切回来能看见"上次听到哪儿"，而不是整页没有任何焦点。
    val queue by controller.queue.collectAsStateWithLifecycle()
    val queuedHere = queue.listId == selectedPlaylistId
    // 本列表上次播到哪首（按列表记忆，存在 playback_memory 里）
    var lastPlayedId by remember(selectedPlaylistId) { mutableStateOf<Long?>(null) }
    val currentRowId = if (queuedHere) queue.currentSong()?.id else lastPlayedId

    // 切回某个列表时读一次它的记忆，并滚到那一行——
    // 用户切回来就是想接着听，让他自己在一千首里找回刚才那首不现实。
    LaunchedEffect(selectedPlaylistId) {
        lastPlayedId = controller.lastSongIdForList(selectedPlaylistId)
    }
    // 队列真的落到本列表、开始播某首时立刻刷新记忆（不等 1.5s 的防抖写盘）：
    // 用户点完歌马上切走再切回来，也应该看见刚才点的那首
    LaunchedEffect(queuedHere, queue.currentSong()?.id) {
        if (queuedHere) queue.currentSong()?.id?.let { lastPlayedId = it }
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
    // 浮层宽度跟随触发器，展开时才能"从卡片里长出来"而不是悬在半空
    var anchorWidth by remember { mutableIntStateOf(0) }
    var showSortMenu by remember { mutableStateOf(false) }
    // 多选：集合非空即进入多选态，不另设布尔量——两处状态一旦不同步就会出"多选条在、选中却为零"的怪相
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val selectionMode = selectedIds.isNotEmpty()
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
    val letterOf: (Song) -> String = when (sortMode) {
        SortMode.ALBUM -> { song ->
            SortKeyUtil.initial(SortKeyUtil.sortKey(song.displayAlbum))
        }
        SortMode.ARTIST -> { song ->
            SortKeyUtil.initial(SortKeyUtil.sortKey(song.displayArtist))
        }
        // 标题排序直接用扫描期算好的 initial，不重复转写
        else -> { song -> song.initial }
    }

    fun jumpTo(letter: String) {
        val target = SortKeyUtil.targetIndex(sorted, letter, letterOf)
        if (target >= 0) {
            scope.launch { listState.animateScrollToItem(target) }
        }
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
        scope.launch { listState.animateScrollToItem(0) }
        Toast.makeText(context, R.string.shuffle_done, Toast.LENGTH_SHORT).show()
    }

    // 浮层必须留在同一窗口才能"真模糊"：haze 只采得到本窗口内先于自己绘制的内容，
    // 跨窗口的 Popup 拿不到背后画面（见 GlassSurface 里 blurred 的判定）。
    // 于是把内容包成 hazeSource、把浮层画成同层的兄弟节点，玻璃才有东西可糊。
    // 优先复用 AppScaffold 已注册的采集源（整页内容），拿不到时才自建一层
    val ambientHaze = LocalHazeState.current
    val ownHaze = remember { HazeState() }
    val listHaze = ambientHaze ?: ownHaze
    var dropdownOrigin by remember { mutableStateOf(Offset.Zero) }
    var dropdownHeight by remember { mutableIntStateOf(0) }
    var sortOrigin by remember { mutableStateOf(Offset.Zero) }
    var sortSize by remember { mutableStateOf(IntSize.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    // 锚点用 positionInRoot（窗口坐标），而浮层坐标是相对本容器的：
    // 本容器在 AppScaffold 的 statusBars padding 之内，两者差一个状态栏高度（实测 40dp）
    var containerOrigin by remember { mutableStateOf(Offset.Zero) }

    // 用普通 Box + onSizeChanged 而不是 BoxWithConstraints：
    // 后者是 SubcomposeLayout，子组合里再挂 hazeEffect 会拿不到正确的全局坐标，
    // 表现就是"只有半透明面色、完全没有模糊"（真机复现两次）。
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .onGloballyPositioned { containerOrigin = it.positionInRoot() }
    ) {
        // 与 AppScaffold 完全同构：source 用一个独立的 Box 包住内容，
        // 让 haze 有一个明确的"要采集的图层"；直接挂在 Column 上时采集不到（实测只有面色、没有模糊）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (ambientHaze == null) Modifier.hazeSource(ownHaze) else Modifier)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
        // 顶部：列表选择器（点击弹出浮层）+ 搜索
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 顶部区域双击 → 按手势绑定返回列表顶部（不消费点击，搜索与选择器照常可用）
                .topAreaDoubleTap { scope.launch { listState.animateScrollToItem(0) } }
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

        // 数量 + 排序。行高 48dp 与触控下限对齐：以前整行只有 28dp、图标 20dp 还不可点
        if (selectionMode) {
            SelectionToolRow(
                count = selectedIds.size,
                allSelected = selectedIds.size == sorted.size && sorted.isNotEmpty(),
                onExit = { selectedIds = emptySet() },
                onToggleAll = {
                    selectedIds = if (selectedIds.size == sorted.size) {
                        emptySet()
                    } else {
                        sorted.mapTo(mutableSetOf()) { it.id }
                    }
                },
                onAddToPlaylist = { showBulkPlaylistPicker = true },
                onHide = {
                    onHideSongs(selectedIds)
                    selectedIds = emptySet()
                }
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .topAreaDoubleTap { scope.launch { listState.animateScrollToItem(0) } }
                    .height(Size.toolRowHeight)
                    // 左起 -12dp：随机键的 48dp 触控框自带 12dp 内边距，左移一档后
                    // 图标左缘才落在 gutter 栅格线上，与上方列表选择器对齐
                    .padding(start = Space.gutter - 12.dp, end = Space.gutter - 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 随机：先弹确认窗再洗牌。
                // 洗牌是有破坏性的——它会把用户当前的列表顺序彻底打乱，而用户可能是
                // 顺手点到的。原来直接洗 + 一句 Toast，用户反馈"提示说洗了但列表没变"，
                // 现在两者都修：确认窗 + 洗的确实是列表本身。
                IconButton(
                    onClick = { if (sorted.size >= 2) showShuffleConfirm = true },
                    enabled = sorted.size >= 2,
                    modifier = Modifier.size(Size.toolRowHeight)
                ) {
                    Icon(
                        imageVector = AppIcons.shuffle,
                        contentDescription = stringResource(R.string.action_shuffle),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Size.iconSmall)
                    )
                }
                Text(
                    text = stringResource(R.string.songs_count, sorted.size),
                    // 加粗：这行是列表的"标题行"，同字号下 Medium 与下方曲名里的
                    // 艺术家名区分不开，用户反馈读不出它是小标题
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        // 随机键内部已有 12dp 右内边距，再 4dp 就是 16dp，与行内栅格一致
                        .padding(start = 4.dp)
                )
                Box(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        sortOrigin = coords.positionInRoot()
                        sortSize = coords.size
                    }
                ) {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.size(Size.toolRowHeight)
                    ) {
                        Icon(
                            imageVector = AppIcons.sort,
                            contentDescription = stringResource(R.string.action_sort),
                            tint = if (sortMode == SortMode.TITLE && !sortDescending) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(Size.iconSmall)
                        )
                    }
                }
            }
        }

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
                    // 底部留出胶囊高度：内容会滚到胶囊背后被毛玻璃糊住；
                    // 右侧让出 24dp 给字母索引。40dp 时三点按钮与字母之间空了 56dp，
                    // 三点孤零零飘在中间（用户反馈"间距过大"）；24dp 后视觉间隙约 12dp。
                    contentPadding = PaddingValues(
                        end = if (alphabetVisible) 24.dp else 0.dp,
                        bottom = LocalBottomInset.current + 8.dp
                    )
                ) {
                    itemsIndexed(sorted, key = { _, song -> song.id }) { index, song ->
                        SongRow(
                            // 隐藏/删除/换排序时，行位移动画；错峰让"谁动了"看得出来。
                            // 注意这里不能写 `Modifier.animateListItem(...)`——它是 LazyItemScope
                            // 的扩展，接收者是当前 lambda，不是 Modifier。
                            modifier = animateListItem(index),
                            song = song,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (song.id in selectedIds) {
                                        selectedIds - song.id
                                    } else {
                                        selectedIds + song.id
                                    }
                                } else {
                                    controller.play(sorted, index, listId = selectedPlaylistId)
                                    // 点歌即进播放页：用户点一首歌的意图是"我要听这首"，
                                    // 停在列表上只能靠底栏高亮猜有没有生效
                                    onOpenPlayer()
                                }
                            },
                            onMoreClick = { onSongMore(song) },
                            isPlaying = song.id == currentRowId,
                            // 暂停时跳动条要停：isPlaying 表示"当前是这一首"，不是"正在出声"。
                            // queuedHere 为假时这一行只是本列表的记忆，没有在出声，同样要停。
                            audioActive = queuedHere && queue.isPlaying,
                            selectionMode = selectionMode,
                            selected = song.id in selectedIds,
                            // 长按即入多选并选中这一首；已在多选中时长按＝取消，与点按一致
                            onLongClick = {
                                selectedIds = if (song.id in selectedIds) {
                                    selectedIds - song.id
                                } else {
                                    selectedIds + song.id
                                }
                            }
                        )
                    }
                }
                if (alphabetVisible) AlphabetIndex(
                    onLetterSelected = { jumpTo(it) },
                    descending = sortDescending,
                    // 28dp：左移一档（原来 20dp 贴死右边缘，用户反馈"过于靠右"），
                    // 同时让触摸条右端刚好落在三点按钮槽位之外，避免抢走三点的点击
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(28.dp)
                )
                // 定位当前曲目：优先定位"真的在播的那首"；没有在播的歌时定位本列表的记忆行，
                // 这样切回列表后想接着听上次那首也能一键回到。
                // 只在目标已滚出视野时出现——目标就在屏幕上时这个按钮没有任何用处。
                val locateTargetId = if (queuedHere) queue.currentSong()?.id else lastPlayedId
                val playingIndex = sorted.indexOfFirst { it.id == locateTargetId }
                // derivedStateOf：滚动时 layoutInfo 每帧都变，直接读会让整段重新组合；
                // 这里只关心"目标在不在屏幕上"这个布尔值，包一层让它只在翻转时才重组。
                val locateVisible by remember(playingIndex) {
                    derivedStateOf {
                        val visible = listState.layoutInfo.visibleItemsInfo
                        playingIndex >= 0 && visible.isNotEmpty() &&
                            visible.none { it.index == playingIndex }
                    }
                }
                if (playingIndex >= 0 && !selectionMode && locateVisible) {
                    LocateButton(                        onClick = {
                            scope.launch {
                                listState.animateScrollToItem(playingIndex)
                            }
                        },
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
        }

    }
        }
        // ---------- 页内浮层 ----------
        // 三处都从 Popup 改成同层 overlay：只有同窗口才拿得到 haze 的采集源，
        // 玻璃才有真模糊；顺带也省掉 Popup 独立窗口在深色模式下的取色不一致。
        val glassScrim = LocalGlass.current.scrim
        val anyOverlay = expanded || showSortMenu || showBulkPlaylistPicker
        // Popup 的 focusable 会自动吃掉返回键；换成页内 overlay 后得自己接住
        BackHandler(enabled = anyOverlay) {
            expanded = false
            showSortMenu = false
            showBulkPlaylistPicker = false
        }
        if (anyOverlay) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(glassScrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        expanded = false
                        showSortMenu = false
                        showBulkPlaylistPicker = false
                    }
            )
        }

        if (expanded) {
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
            GlassSurface(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (dropdownOrigin.x - containerOrigin.x).toInt(),
                            (dropdownOrigin.y + dropdownHeight + gapPx - containerOrigin.y).toInt()
                        )
                    }
                    .width(with(density) { anchorWidth.toDp() })
                    .heightIn(max = minOf(420.dp, available))
                    .verticalScroll(rememberScrollState()),
                shape = RoundedCornerShape(Radius.card),
                hazeState = listHaze,
                shadow = Elevation.floating
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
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
                            onRemove = { removeTarget = playlist }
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
            }
        }

        if (showSortMenu) {
            val gapPx = with(density) { 4.dp.toPx() }
            val marginPx = with(density) { Space.gutter.toPx() }
            val popupWidthPx = with(density) { 180.dp.toPx() }
            val windowWidthPx = containerSize.width.toFloat()
            // 右缘对齐排序按钮，再夹进左右安全边距：按钮本身离屏幕右边只有 4dp，
            // 严格对齐会让浮层贴边
            val xPx = (sortOrigin.x + sortSize.width - popupWidthPx - containerOrigin.x)
                .coerceAtLeast(marginPx)
                .coerceAtMost(windowWidthPx - popupWidthPx - marginPx)
            val yPx = sortOrigin.y + sortSize.height + gapPx
            GlassSurface(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (xPx - containerOrigin.x).toInt(),
                            (yPx - containerOrigin.y).toInt()
                        )
                    }
                    .width(180.dp),
                shape = RoundedCornerShape(Radius.card),
                hazeState = listHaze,
                shadow = Elevation.floating
            ) {
                Column(modifier = Modifier.width(180.dp).padding(vertical = 8.dp)) {
                    // 方向开关放在字段之上：先定"哪头在前"，再挑"比什么"，
                    // 这样切换字段时用户已经看见方向，不会选完才发现是从小到大
                    SortDirectionToggle(
                        descending = sortDescending,
                        onChange = onSortDescendingChange,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    SortMode.entries.forEach { mode ->
                        SortOptionRow(
                            label = stringResource(mode.labelRes()),
                            selected = mode == sortMode,
                            onClick = {
                                showSortMenu = false
                                onSortModeChange(mode)
                            }
                        )
                    }
                }
            }
        }

        // 批量加入歌单：居中玻璃浮层。再弹一个 bottom sheet 会把列表遮掉大半，
        // 而此刻用户正需要看着选中数量来决定加到哪个列表
        if (showBulkPlaylistPicker) {
            GlassSurface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(260.dp),
                shape = RoundedCornerShape(Radius.card),
                hazeState = listHaze,
                shadow = Elevation.dialog
            ) {
                Column(modifier = Modifier.width(260.dp).padding(vertical = 8.dp)) {
                    Text(
                        text = stringResource(R.string.playlist_add_to),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 6.dp)
                    )
                    playlists.forEach { playlist ->
                        PlaylistPickRow(name = playlist.name) {
                            showBulkPlaylistPicker = false
                            onAddSongsToPlaylist(playlist, selectedIds)
                            selectedIds = emptySet()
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
        }
    }

    if (showShuffleConfirm) {
        GlassDialog(
            onDismissRequest = { showShuffleConfirm = false },
            title = { Text(stringResource(R.string.shuffle_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.shuffle_confirm_message,
                        sorted.size
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showShuffleConfirm = false
                        doShuffle()
                    }
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showShuffleConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showCreateDialog) {
        GlassDialog(
            onDismissRequest = { showCreateDialog = false; newName = ""; bulkCreatePending = null },
            title = { Text(stringResource(R.string.playlist_new)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.playlist_name_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName
                        val pending = bulkCreatePending
                        showCreateDialog = false
                        newName = ""
                        bulkCreatePending = null
                        if (pending != null) {
                            // 批量新建：创建与加歌都交给上层，失败提示也只能在那里拼（要带上列表名）
                            onCreatePlaylistAndAddSongs(name, pending)
                            selectedIds = emptySet()
                        } else {
                            scope.launch {
                                val created = library.createPlaylist(name)
                                val message = if (created == null) {
                                    context.getString(R.string.playlist_name_exists)
                                } else {
                                    context.getString(R.string.playlist_created, created.name)
                                }
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false; newName = ""; bulkCreatePending = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    removeTarget?.let { target ->
        GlassDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text(stringResource(R.string.playlist_remove_title)) },
            text = { Text(stringResource(R.string.playlist_remove_message, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        removeTarget = null
                        scope.launch {
                            library.removePlaylist(target.id)
                            Toast.makeText(
                                context,
                                context.getString(R.string.playlist_removed, target.name),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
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

/**
 * 排序方式 → 比较器。自建列表不走这里：它的顺序是用户拖出来的，不能被重排。
 *
 * 统一走 `lowercase()` 而不是 `String.CASE_INSENSITIVE_ORDER`：后者的重载在
 * `compareBy/thenBy` 链式调用里推不出泛型，编译器会一路报"无法推断 T"。
 *
 * 标题升序用 [SortKeyUtil.comparator] 的三段规则（中文 → 其他语言 → `#`），
 * 与右侧字母索引的同序要求一致；专辑/艺术家两种排序也套同一套分段，
 * 否则"按专辑排"会把日韩专辑混到最前面。
 */
private fun SortMode.comparator(
    descending: Boolean,
    playCounts: Map<Long, Int>
): Comparator<Song> {
    // 名称类字段：中文与英文混排成一段 A-Z（中文走拼音键），其它语言收在末尾的 # 段。
    // 段顺序恒为升序，descending 只翻段内——否则 # 段会在降序时被顶到最前面。
    fun byName(nameOf: (Song) -> String): Comparator<Song> {
        val tier = compareBy<Song> { SortKeyUtil.tierOf(nameOf(it)).ordinal }
        return if (descending) {
            tier.thenByDescending { SortKeyUtil.secondaryKey(nameOf(it)) }
        } else {
            tier.thenBy { SortKeyUtil.secondaryKey(nameOf(it)) }
        }
    }

    fun byValue(value: (Song) -> Long): Comparator<Song> =
        if (descending) compareByDescending(value) else compareBy(value)

    return when (this) {
        SortMode.TITLE -> byName { it.title }.thenBy { it.title.lowercase() }
        SortMode.ALBUM -> byName { it.displayAlbum }
            .thenBy { it.track }
            .thenBy { it.sortKey.lowercase() }
        SortMode.ARTIST -> byName { it.displayArtist }
            .thenBy { it.displayAlbum.lowercase() }
            .thenBy { it.track }
            .thenBy { it.sortKey.lowercase() }
        SortMode.DATE_ADDED -> byValue { it.dateAddedSec }
        SortMode.FILE_SIZE -> byValue { it.sizeBytes }
        SortMode.DURATION -> byValue { it.durationMs }
        // 从没播过的按 0 排：升序时它们在最前，降序时在最后（"最常听的"排最前）
        SortMode.PLAY_COUNT -> byValue { (playCounts[it.id] ?: 0).toLong() }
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
private fun SortOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = AppIcons.check,
                contentDescription = stringResource(R.string.action_selected),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Size.iconSmall)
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
            animationSpec = tween(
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
 * 浮层定位：贴在锚点正下方；下方放不开就翻到上方，横向夹在屏幕安全边距内。
 *
 * 用自定义 [PopupPositionProvider] 而不是 `DropdownMenu`：后者的容器颜色与圆角是 M3 默认，
 * 要套这层玻璃得整体覆写，还不如自己算一次坐标。
 */
private class BelowAnchorProvider(
    private val density: Density,
    private val gap: Dp,
    private val margin: Dp
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        // Compose 1.9 起 windowSize 是 IntSize（只给宽高），不是 IntRect
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val gapPx = with(density) { gap.roundToPx() }
        val marginPx = with(density) { margin.roundToPx() }
        val maxRight = windowSize.width - popupContentSize.width - marginPx
        val x = anchorBounds.left.coerceAtMost(maxRight).coerceAtLeast(marginPx)
        val below = anchorBounds.bottom + gapPx
        val y = if (below + popupContentSize.height <= windowSize.height - marginPx) {
            below
        } else {
            (anchorBounds.top - gapPx - popupContentSize.height).coerceAtLeast(marginPx)
        }
        return IntOffset(x, y)
    }
}

/** 浮层定位：右缘与锚点右缘对齐（排序按钮在屏幕右侧，左对齐会溢出） */
private class BelowEndAlignedProvider(
    private val density: Density,
    private val gap: Dp,
    private val margin: Dp
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val gapPx = with(density) { gap.roundToPx() }
        val marginPx = with(density) { margin.roundToPx() }
        val rightAligned = anchorBounds.right - popupContentSize.width
        val x = rightAligned.coerceAtLeast(marginPx)
            .coerceAtMost(windowSize.width - popupContentSize.width - marginPx)
        val below = anchorBounds.bottom + gapPx
        val y = if (below + popupContentSize.height <= windowSize.height - marginPx) {
            below
        } else {
            (anchorBounds.top - gapPx - popupContentSize.height).coerceAtLeast(marginPx)
        }
        return IntOffset(x, y)
    }
}

/**
 * 多选条：替换工具行，高度与工具行一致——进出多选时下方列表不跳。
 *
 * 左起关闭（48dp）、计数、全选/取消全选、加入歌单、隐藏。
 * 不把「全选」做成图标：三个图标并排后"哪个是全选"要猜，而文字只有两个字。
 */
@Composable
private fun SelectionToolRow(
    count: Int,
    allSelected: Boolean,
    onExit: () -> Unit,
    onToggleAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onHide: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(Size.toolRowHeight)
            .padding(start = Space.gutter - 12.dp, end = Space.gutter - 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onExit, modifier = Modifier.size(Size.toolRowHeight)) {
            Icon(
                imageVector = AppIcons.close,
                contentDescription = stringResource(R.string.action_exit_selection),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(Size.iconNormal)
            )
        }
        Text(
            text = stringResource(R.string.selection_count, count),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onToggleAll, modifier = Modifier.height(Size.toolRowHeight)) {
            Text(
                text = stringResource(
                    if (allSelected) R.string.action_select_none else R.string.action_select_all
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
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
    }
}

/** 批量歌单浮层里的一行：48dp 触控高度，末项「新建列表」用主色区分动作 */
@Composable
private fun PlaylistPickRow(name: String, isCreate: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
