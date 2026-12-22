package com.xingsen.rainmusic.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.common.rememberAppSheetState
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.common.AppSnackbar
import com.xingsen.rainmusic.data.MoreAction
import com.xingsen.rainmusic.data.MoreActionsConfig
import com.xingsen.rainmusic.data.Playlist
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.playback.QueueState
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.AppSheetHeader
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.sheetContentInset
import com.xingsen.rainmusic.ui.common.songCoverUri
import com.xingsen.rainmusic.ui.common.trackVerticalScroll
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.TimeFormatter
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.common.AppButton
import com.xingsen.rainmusic.ui.common.AppButtonVariant
import com.xingsen.rainmusic.ui.common.GlassSheet
import com.xingsen.rainmusic.ui.common.AppDialog
import com.xingsen.rainmusic.ui.common.AppDialogAction
import com.xingsen.rainmusic.ui.common.AppDialogRole
import kotlinx.coroutines.launch

/** 菜单项最小高度：比列表行（56dp）紧一档，十项菜单才不会撑成一屏半 */
private val SheetItemMinHeight = 50.dp

/**
 * 子页切换的横向位移比例（相对弹层宽度）。
 *
 * 用比例不用 dp：弹层宽度随窗口变（分屏、平板），25% 在任何宽度下都是"推了一屏的四分之一"。
 * 这个值不能再小——10dp 级别的位移在 500ms 里根本看不出来，方向感就没了。
 */
private const val SheetPageShiftFraction = 0.25f

/**
 * 弹层内部的页面栈（同一时刻只有一页）。
 *
 * [depth] 决定切换方向：目标比当前深 = 下钻（新页从右进），比当前浅 = 返回（新页从左进）。
 * 用深度而不是"是不是 Menu"来判断，是为了让「歌曲信息 → 编辑元数据」这种二级下钻
 * 也能拿到正确的方向——只比较"是不是回到 Menu"的话，这两页之间切换会被当成返回。
 */
private sealed interface SheetPage {
    val depth: Int

    object Menu : SheetPage {
        override val depth = 0
    }

    object SongInfo : SheetPage {
        override val depth = 1
    }

    /** 从「歌曲信息」里下钻进来，所以比它深一层 */
    object EditMetadata : SheetPage {
        override val depth = 2
    }

    object SleepTimer : SheetPage {
        override val depth = 1
    }

    object AbLoop : SheetPage {
        override val depth = 1
    }

    object PlaylistPicker : SheetPage {
        override val depth = 1
    }
}


/**
 * 更多操作底部弹窗（原型：白色底 + 歌曲卡片 + 菜单卡片 + 圆形关闭按钮）。
 *
 * 条目顺序（固定 9 项 + 1 项条件项）：
 * 添加至歌单 / 下一首播放 / 艺术家 / 专辑 / 歌曲信息 / 定时停止 / 分享 / 隐藏歌曲 / 永久删除。
 * 「从该列表中移除」只在当前停在自建列表里时插在「添加至歌单」之后——
 * 两者同属歌单操作，拆开会让用户以为它们是两件事。
 *
 * 「定时」用的是原型里的「定时停止」，不是「定时关闭」：它停止的是播放，不是关闭应用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreActionsSheet(
    song: Song,
    controller: PlaybackController,
    timer: SleepTimerController,
    onDismiss: () -> Unit,
    onArtistClick: () -> Unit,
    onAlbumClick: () -> Unit,
    isHidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    /** 自建列表（不含默认列表）；为空时「添加至歌单」只给「新建列表」一条路 */
    playlists: List<Playlist> = emptyList(),
    /** 列表页当前选中的列表 id：只有在自建列表里才出现「从该列表中移除」 */
    currentPlaylistId: String = Playlist.DEFAULT_ID,
    onAddToPlaylist: (Playlist) -> Unit = {},
    onCreatePlaylistAndAdd: (String) -> Unit = {},
    onRemoveFromCurrentPlaylist: () -> Unit = {},
    onShare: () -> Unit = {},
    onDelete: () -> Unit = {},
    /** 菜单顺序与可见项（设置 → 更多操作排序）；默认值 = 出厂顺序 */
    moreActions: MoreActionsConfig = MoreActionsConfig.Default,
    /**
     * 是否从**主播放页**打开。
     *
     * false（列表 / 专辑 / 艺术家 / 搜索 / 流派 / 收藏 / 隐藏 等入口）时，
     * 「定时停止」「A-B 循环」「倒放」三项不出现：它们作用于当前播放的那一首，
     * 在"点的是这首歌"的场景里给出来只会被当成对这首歌生效。见 [MoreAction.playerOnly]。
     */
    fromPlayer: Boolean = false,
    /** 标签 / 封面写入成功后回调：宿主负责让媒体库与封面缓存重新读一遍 */
    onMetadataSaved: () -> Unit = {}
) {
    val sheetState = rememberAppSheetState()
    // 弹层内部只有"当前是哪一页"，没有 5 个互斥布尔：
    // 布尔量并行时，两个同时为真就只能靠 if 的书写顺序决定谁赢（改造前「编辑元数据必须
    // 排在歌曲信息之前」那条注释就是这么来的）。单一状态把这种隐式约束彻底消掉了。
    var page by remember { mutableStateOf<SheetPage>(SheetPage.Menu) }
    // 两个弹窗是独立窗口，不属于页面栈，继续用布尔
    var showCreateDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    // 只投影出弹层真正关心的几项：播放中 queue 每 500ms 因 positionMs 更新一次，
    // 直接订阅整份快照会让整个弹层 + 列表跟着重组。A-B 面板自己再订阅位置。
    val queueState = controller.queue.collectAsStateWithLifecycle()
    val isReversingState = remember { derivedStateOf { queueState.value.reversing } }
    val isReversing = isReversingState.value
    val abLoopingState = remember { derivedStateOf { queueState.value.abLooping } }
    val abLooping = abLoopingState.value
    val context = LocalContext.current

    val currentPlaylist = playlists.firstOrNull { it.id == currentPlaylistId }

    val pageTitle = when (page) {
        SheetPage.Menu -> stringResource(R.string.sheet_more_actions)
        SheetPage.SongInfo -> stringResource(R.string.sheet_song_info)
        SheetPage.EditMetadata -> stringResource(R.string.songinfo_edit_metadata)
        SheetPage.SleepTimer -> stringResource(R.string.sheet_sleep_timer)
        SheetPage.AbLoop -> stringResource(R.string.ab_loop)
        SheetPage.PlaylistPicker -> stringResource(R.string.playlist_add_to)
    }
    // 关闭语义沿用改造前的行为，不一并改：歌曲信息 / 定时 / 加入歌单是"看完就走"，收起整个弹层；
    // 编辑元数据、A-B 循环是从别处下钻进来的，关闭只回上一层
    // 收起整个弹层时**必须让 sheet 自己先滑下去**再摘掉：
    // M3 只在"点遮罩 / 下滑"这两条路径里替你 hide()，程序化关闭（点关闭圆钮、
    // 加歌单成功、下一首播放……）如果直接 dismiss()，整个 MoreActionsSheet 会被立刻
    // 移出组合，滑出动画一帧都看不到——表现就是"进弹层有动画、关弹层没有"。
    val scope = rememberCoroutineScope()
    val dismiss: () -> Unit = {
        scope.launch {
            sheetState.hide()
            onDismiss()
        }
    }

    val pageClose: () -> Unit = when (page) {
        SheetPage.EditMetadata -> ({ page = SheetPage.SongInfo })
        SheetPage.AbLoop -> ({ page = SheetPage.Menu })
        else -> dismiss
    }

    // spec 必须在组合期算好：transitionSpec 不是 @Composable 上下文，里面调不到 Motion.scaled
    val enterSlide = Motion.scaled<IntOffset>(Motion.Duration.slow)
    val enterFade = Motion.scaled<Float>(Motion.Duration.slow)
    val exitSlide = Motion.scaled<IntOffset>(Motion.Duration.fast, easing = Motion.Curve.exit)
    val exitFade = Motion.scaled<Float>(Motion.Duration.fast, easing = Motion.Curve.exit)
    val heightResize = Motion.scaled<IntSize>(Motion.Duration.normal)

    GlassSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 悬浮面板（「动效与界面标准」的半屏形态）：四角与屏幕圆角同心、离边 8dp、没有全屏档
        floating = true
    ) {
        // 新建列表的名称输入框：挂在最外层，弹窗本身是独立窗口，不会被 sheet 内容切换影响
        // 一直组合、只翻 visible：关闭瞬间若被移除，退场动画跑不完
        run {
            AppDialog(
                visible = showCreateDialog,
                onDismissRequest = { showCreateDialog = false },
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
                        onCreatePlaylistAndAdd(newName)
                        dismiss()
                    },
                )
            )
        }

        // 永久删除的二次确认：系统确认弹窗（Android 11+）说的是"允许此应用删除"，措辞偏技术，
        // 这里先用用户能读懂的话把后果讲清楚，再交给系统去要权限
        run {
            AppDialog(
                visible = showDeleteConfirm,
                onDismissRequest = { showDeleteConfirm = false },
                title = stringResource(R.string.delete_forever_title),
                message = stringResource(R.string.delete_forever_message, song.title),
                actions = listOf(
                    AppDialogAction(stringResource(R.string.action_cancel), AppDialogRole.Cancel),
                    // 破坏性动作按标准稿：灰底 + 红字（不是实心红），重心仍在"取消"上
                    AppDialogAction(
                        label = stringResource(R.string.action_delete),
                        role = AppDialogRole.Destructive,
                    ) {
                        onDelete()
                        dismiss()
                    },
                )
            )
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            // 顶栏：标题居中，只在右上角留一个关闭圆钮（标准稿是"左上关闭 + 右上确认"，
            // 这些面板选完即生效，没有"确认"这一步）
            AppSheetHeader(title = pageTitle, onClose = pageClose)

            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    // 下钻（深度变大）：新页从右侧推入、旧页向左退出；返回时两者方向整体互换。
                    // 位移只给 24dp，不给整屏宽——弹层本来就窄，整屏横移像在换 Activity；
                    // 层级感主要由"方向 + 标题交叉淡入"承担，位移只做提示。
                    val forward = targetState.depth > initialState.depth
                    ContentTransform(
                        targetContentEnter = slideInHorizontally(enterSlide) { width ->
                            if (forward) (width * SheetPageShiftFraction).toInt()
                            else -(width * SheetPageShiftFraction).toInt()
                        } + fadeIn(enterFade),
                        initialContentExit = slideOutHorizontally(exitSlide) { width ->
                            if (forward) -(width * SheetPageShiftFraction).toInt()
                            else (width * SheetPageShiftFraction).toInt()
                        } + fadeOut(exitFade),
                        // 关掉 AnimatedContent 自己的尺寸插值：两页高度差得远（歌曲信息是滚动长页），
                        // 让它插值会让每一帧都重新测量、上下同时露白
                        sizeTransform = null
                    )
                },
                // 但高度**不能直接跳**：弹层贴底，高度一变就是整块内容"往下掉"一下（实测 110px）。
                // 外面套一层 animateContentSize 把这次跳变摊成 240ms，看起来是弹层自己收起/展开。
                // 规格稿要求"高度固定不参与动画"，这里退一步：动画期间高度不动，
                // 动画结束再平滑收拢——比"高度一变就抖"好，也比"整页永远等高"省空间。
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = heightResize, alignment = Alignment.TopCenter),
                contentAlignment = Alignment.TopCenter,
                label = "sheetPage"
            ) { current ->
                when (current) {
                    SheetPage.SongInfo -> SongInfoSheet(
                        song = song,
                        onEditMetadata = { page = SheetPage.EditMetadata }
                    )

                    SheetPage.EditMetadata -> MetadataEditForm(
                        song = song,
                        initialGenre = null,
                        onSaved = {
                            // 正在播的这一首被就地改写了文件：先停一下，避免解码器读到的还是被截断的旧流
                            if (controller.queue.value.currentSong()?.id == song.id) controller.pause()
                            page = SheetPage.SongInfo
                            onMetadataSaved()
                            dismiss()
                        },
                        onClose = { page = SheetPage.SongInfo }
                    )

                    SheetPage.SleepTimer -> SleepTimerSheet(timer = timer, onDismiss = dismiss)

                    SheetPage.AbLoop -> AbLoopSheet(controller = controller, queueState = queueState)

                    SheetPage.PlaylistPicker -> PlaylistPicker(
                        playlists = playlists,
                        onPick = { playlist ->
                            onAddToPlaylist(playlist)
                            dismiss()
                        },
                        onCreate = {
                            newName = ""
                            showCreateDialog = true
                        }
                    )

                    // 菜单主体（歌曲卡片 + 菜单卡片）在 when 里排在最后，只是为了让上面的
                    // 下钻页先被读到；when 的分支顺序不影响命中
                    // 悬浮面板的高度被上下边距和状态栏卡住，小屏上十项菜单会超出一屏：
                    // 这里必须能滚，否则最后几项（分享 / 隐藏 / 永久删除）永远够不到
                    SheetPage.Menu -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .trackVerticalScroll()
                    ) {
                        // 歌曲卡片
                        FloatingSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sheetContentInset(), vertical = 6.dp),
                            shape = RoundedCornerShape(Radius.card),
                            shadow = Elevation.card
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CoverImage(
                                    uri = songCoverUri(song),
                                    kind = CoverKind.SONG,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(Size.songCover)
                                        .clip(RoundedCornerShape(Radius.cover))
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 12.dp)
                                ) {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${song.displayArtist} · ${song.displayAlbum}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // 菜单卡片
                        FloatingSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sheetContentInset(), vertical = 4.dp),
                            shape = RoundedCornerShape(Radius.card),
                            shadow = Elevation.card
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                // 图标统一中性色：菜单里只有"破坏性操作"才配用红色，
                                // 上一版给每个菜单项配一个品牌色（青/橙/橘红）会把普通操作误读成警告。
                                val neutral = MaterialTheme.colorScheme.onSurfaceVariant

                                // 顺序与哪些项可见，来自设置里的「更多操作排序」；
                                // 默认顺序就是用户给的那 11 项。
                                // 仍有两个"条件项"不参与排序，跟着各自的宿主走：
                                //   · 「从该列表中移除」只在自建列表出现（默认列表没有"移除"这个动作）
                                //   · 倒放期间不出现 A-B 循环（A/B 按原曲时间轴记，镜像后指向相反音频）
                                // 另有三项**按入口过滤**（定时 / A-B / 倒放）：只在主播放页给，
                                // 这里兜一个"只剩这三项时至少留下歌曲信息"，避免点开是空卡片
                                val actions = moreActions.visibleActions(fromPlayer = fromPlayer)
                                    .ifEmpty { listOf(MoreAction.SONG_INFO) }
                                actions.forEach { action ->
                                    when (action) {
                                        MoreAction.ADD_TO_PLAYLIST -> {
                                            ActionItem(
                                                stringResource(R.string.playlist_add_to),
                                                AppIcons.playlistAdd,
                                                neutral
                                            ) { page = SheetPage.PlaylistPicker }
                                            if (currentPlaylist != null) {
                                                ActionItem(
                                                    label = stringResource(R.string.playlist_remove_from),
                                                    icon = AppIcons.playlistRemove,
                                                    tint = neutral
                                                ) {
                                                    onRemoveFromCurrentPlaylist()
                                                    dismiss()
                                                }
                                            }
                                        }

                                        MoreAction.PLAY_NEXT -> ActionItem(
                                            stringResource(R.string.action_play_next),
                                            AppIcons.playlistPlay,
                                            neutral
                                        ) { controller.playNext(song); dismiss() }

                                        MoreAction.ARTIST -> ActionItem(
                                            stringResource(R.string.label_artist, song.displayArtist),
                                            AppIcons.artistsOn,
                                            neutral,
                                            onClick = onArtistClick
                                        )

                                        MoreAction.ALBUM -> ActionItem(
                                            stringResource(R.string.label_album, song.displayAlbum),
                                            AppIcons.albumsOn,
                                            neutral,
                                            onClick = onAlbumClick
                                        )

                                        MoreAction.SONG_INFO -> ActionItem(
                                            stringResource(R.string.sheet_song_info),
                                            AppIcons.info,
                                            neutral
                                        ) { page = SheetPage.SongInfo }

                                        MoreAction.SLEEP_TIMER -> ActionItem(
                                            stringResource(R.string.sheet_sleep_timer),
                                            AppIcons.timer,
                                            neutral
                                        ) { page = SheetPage.SleepTimer }

                                        // 没在循环时进面板设两点；正在循环时这一项就是「停止」，
                                        // 用户不必再进面板点一次按钮
                                        MoreAction.AB_LOOP -> if (!isReversing) {
                                            val looping = abLooping
                                            ActionItem(
                                                label = stringResource(
                                                    if (looping) R.string.ab_loop_stop else R.string.ab_loop
                                                ),
                                                icon = AppIcons.abLoop,
                                                tint = if (looping) MaterialTheme.colorScheme.primary else neutral,
                                                labelColor = if (looping) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
                                            ) {
                                                if (looping) {
                                                    // 停止即彻底作废区间：留着两点却不再循环，
                                                    // 进度条上会一直挂着看不懂的旗标
                                                    controller.clearAb()
                                                } else {
                                                    page = SheetPage.AbLoop
                                                }
                                            }
                                        }

                                        MoreAction.REVERSE -> ActionItem(
                                            label = stringResource(R.string.action_reverse),
                                            icon = AppIcons.reverse,
                                            tint = if (isReversing) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                neutral
                                            },
                                            labelColor = if (isReversing) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        ) {
                                            val wasReversing = controller.queue.value.reversing
                                            controller.toggleReverse()
                                            // 开启时先把"要等几秒"讲清楚：解码整首歌是 1–3 秒的静默，
                                            // 不提示就像点了没反应
                                            AppSnackbar.show(context, if (wasReversing) R.string.reverse_off else R.string.reverse_preparing)
                                        }

                                        MoreAction.SHARE -> ActionItem(
                                            stringResource(R.string.action_share),
                                            AppIcons.share,
                                            neutral
                                        ) {
                                            onShare()
                                            dismiss()
                                        }

                                        // 隐藏是"从所有列表里消失"，不是删除；图标刻意用 visibility 而不是垃圾桶
                                        MoreAction.HIDE_SONG -> ActionItem(
                                            label = stringResource(
                                                if (isHidden) R.string.action_unhide_song else R.string.action_hide_song
                                            ),
                                            icon = if (isHidden) AppIcons.hiddenSongsOn else AppIcons.hiddenSongs,
                                            tint = neutral
                                        ) {
                                            onToggleHidden()
                                            dismiss()
                                        }

                                        // 菜单里唯一一项红色：删掉的是文件本体，不可恢复
                                        MoreAction.DELETE -> ActionItem(
                                            label = stringResource(R.string.action_delete_forever),
                                            icon = AppIcons.deleteForever,
                                            tint = MaterialTheme.colorScheme.error,
                                            labelColor = MaterialTheme.colorScheme.error
                                        ) { showDeleteConfirm = true }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 歌单选择列表：只列自建列表，末项固定「新建列表」。
 *
 * 默认列表不出现在这里——它就是全部歌曲，往"全部"里"添加"没有意义。
 */
@Composable
private fun PlaylistPicker(
    playlists: List<Playlist>,
    onPick: (Playlist) -> Unit,
    onCreate: () -> Unit
) {
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    // 列表可能长过一屏（悬浮面板有高度上限），能滚才够得到末项的「新建列表」
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .trackVerticalScroll()
    ) {
        FloatingSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sheetContentInset(), vertical = 4.dp),
            shape = RoundedCornerShape(Radius.card),
            shadow = Elevation.card
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                playlists.forEach { playlist ->
                    ActionItem(playlist.name, AppIcons.playlistPlay, neutral) { onPick(playlist) }
                }
                ActionItem(stringResource(R.string.playlist_new), AppIcons.add, neutral, onClick = onCreate)
            }
        }
    }
}

/**
 * A-B 循环面板：把 A、B 两点定在"当前播放位置"，然后循环这一段。
 *
 * 为什么不做成在进度条上拖两个标记：弹层和播放页是两个界面，
 * 用户在弹层里根本看不到进度条，拖拽没有落点。这里改成"听到哪就定在哪"，
 * 想微调就播到目标位置再按一次——和 Sony/foobar 的做法一致，零学习成本。
 * 播放页的进度条只负责**显示**这段区间（半透明覆盖 + A/B 标记）。
 */
@Composable
private fun AbLoopSheet(controller: PlaybackController, queueState: State<QueueState>) {
    val context = LocalContext.current
    // 面板展示的是实时位置与 A/B 两点，只需要这几个字段，投影出来避免无关字段变化触发重组
    val positionState = remember { derivedStateOf { queueState.value.positionMs } }
    val position = positionState.value
    val abAState = remember { derivedStateOf { queueState.value.abA } }
    val abA = abAState.value
    val abBState = remember { derivedStateOf { queueState.value.abB } }
    val abB = abBState.value
    val abLoopingState = remember { derivedStateOf { queueState.value.abLooping } }
    val abLooping = abLoopingState.value

    Column(modifier = Modifier.fillMaxWidth()) {
        FloatingSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sheetContentInset(), vertical = 4.dp),
            shape = RoundedCornerShape(Radius.card),
            shadow = Elevation.card
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.ab_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(14.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AbPointButton(
                        label = stringResource(R.string.ab_point_a),
                        value = abA,
                        modifier = Modifier.weight(1f)
                    ) { controller.setAbStart() }
                    AbPointButton(
                        label = stringResource(R.string.ab_point_b),
                        value = abB,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (!controller.setAbEnd()) {
                            AppSnackbar.show(context, R.string.ab_b_gap)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (abLooping) {
                    // 与菜单项里的「停止 A-B 循环」同一个语义：连两点一起作废
                    AppButton(
                        text = stringResource(R.string.ab_loop_stop),
                        variant = AppButtonVariant.Outlined,
                        fillWidth = true,
                        onClick = { controller.clearAb() }
                    )
                } else {
                    val ready = abA != null && abB != null
                    AppButton(
                        text = stringResource(R.string.ab_start),
                        variant = AppButtonVariant.Primary,
                        fillWidth = true,
                        enabled = ready,
                        onClick = {
                            if (!controller.startAbLoop()) {
                                AppSnackbar.show(context, R.string.ab_need_both)
                            }
                        }
                    )
                }

                Text(
                    // 当前时间放在按钮下方：定 A/B 时要盯着它，放最上面反而离按钮最远
                    text = TimeFormatter.duration(position),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** A / B 点按钮：未设置显示标签，设置后标签后面跟时间，按钮本身就带状态 */
@Composable
private fun AbPointButton(label: String, value: Long?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AppButton(
        text = if (value == null) label else "$label  ${TimeFormatter.duration(value)}",
        variant = AppButtonVariant.Outlined,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun ActionItem(
    label: String,
    icon: ImageVector,
    tint: Color,
    labelColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 行距从 56dp / 竖内边距 8dp 收到 50dp / 5dp：
            // 十项菜单在一屏里堆下来时，8dp + 56dp 会让相邻项看起来是两簇
            .heightIn(min = SheetItemMinHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(Size.iconSmall)
        )
        Text(
            text = label,
            modifier = Modifier.padding(start = 14.dp),
            style = MaterialTheme.typography.titleMedium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}