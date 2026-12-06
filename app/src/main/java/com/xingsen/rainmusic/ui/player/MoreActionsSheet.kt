package com.xingsen.rainmusic.ui.player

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import android.widget.Toast
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.data.MoreAction
import com.xingsen.rainmusic.data.MoreActionsConfig
import com.xingsen.rainmusic.data.Playlist
import com.xingsen.rainmusic.data.model.Song
import com.xingsen.rainmusic.playback.PlaybackController
import com.xingsen.rainmusic.playback.QueueState
import com.xingsen.rainmusic.playback.SleepTimerController
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.common.songCoverUri
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.TimeFormatter
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.common.GlassSheet
import com.xingsen.rainmusic.ui.common.GlassDialog

/** 菜单项最小高度：比列表行（56dp）紧一档，十项菜单才不会撑成一屏半 */
private val SheetItemMinHeight = 50.dp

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
    moreActions: MoreActionsConfig = MoreActionsConfig.Default
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSongInfo by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showAbLoop by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val queue by controller.queue.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val currentPlaylist = playlists.firstOrNull { it.id == currentPlaylistId }

    GlassSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        // 新建列表的名称输入框：挂在最外层，弹窗本身是独立窗口，不会被 sheet 内容切换影响
        if (showCreateDialog) {
            GlassDialog(
                onDismissRequest = { showCreateDialog = false },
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
                            showCreateDialog = false
                            onCreatePlaylistAndAdd(name)
                            onDismiss()
                        }
                    ) { Text(stringResource(R.string.action_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateDialog = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        // 永久删除的二次确认：系统确认弹窗（Android 11+）说的是"允许此应用删除"，措辞偏技术，
        // 这里先用用户能读懂的话把后果讲清楚，再交给系统去要权限
        if (showDeleteConfirm) {
            GlassDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text(stringResource(R.string.delete_forever_title)) },
                text = { Text(stringResource(R.string.delete_forever_message, song.title)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDeleteConfirm = false
                            onDelete()
                            onDismiss()
                        }
                    ) {
                        Text(
                            stringResource(R.string.action_delete),
                            // 走 colorScheme.error 而不是硬编码 DangerText：
                            // 后者是浅色专用值（#C23538），深色底上对比只有 3:1
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        if (showSongInfo) {
            SheetHeader(title = stringResource(R.string.sheet_song_info), onClose = onDismiss)
            SongInfoSheet(song = song)
            return@GlassSheet
        }
        if (showSleepTimer) {
            SheetHeader(title = stringResource(R.string.sheet_sleep_timer), onClose = onDismiss)
            SleepTimerSheet(timer = timer, onDismiss = onDismiss)
            return@GlassSheet
        }
        if (showAbLoop) {
            SheetHeader(title = stringResource(R.string.ab_loop), onClose = { showAbLoop = false })
            AbLoopSheet(controller = controller, queue = queue)
            return@GlassSheet
        }
        if (showPlaylistPicker) {
            SheetHeader(title = stringResource(R.string.playlist_add_to), onClose = onDismiss)
            PlaylistPicker(
                playlists = playlists,
                onPick = { playlist ->
                    onAddToPlaylist(playlist)
                    onDismiss()
                },
                onCreate = {
                    newName = ""
                    showCreateDialog = true
                }
            )
            return@GlassSheet
        }

        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            SheetHeader(title = stringResource(R.string.sheet_more_actions), onClose = onDismiss)

            // 歌曲卡片
            FloatingSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.gutter, vertical = 6.dp),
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
                    .padding(horizontal = Space.gutter, vertical = 4.dp),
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
                    moreActions.visibleActions().forEach { action ->
                        when (action) {
                            MoreAction.ADD_TO_PLAYLIST -> {
                                ActionItem(
                                    stringResource(R.string.playlist_add_to),
                                    AppIcons.playlistAdd,
                                    neutral
                                ) { showPlaylistPicker = true }
                                if (currentPlaylist != null) {
                                    ActionItem(
                                        label = stringResource(R.string.playlist_remove_from),
                                        icon = AppIcons.playlistRemove,
                                        tint = neutral
                                    ) {
                                        onRemoveFromCurrentPlaylist()
                                        onDismiss()
                                    }
                                }
                            }

                            MoreAction.PLAY_NEXT -> ActionItem(
                                stringResource(R.string.action_play_next),
                                AppIcons.playlistPlay,
                                neutral
                            ) { controller.playNext(song); onDismiss() }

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
                            ) { showSongInfo = true }

                            MoreAction.SLEEP_TIMER -> ActionItem(
                                stringResource(R.string.sheet_sleep_timer),
                                AppIcons.timer,
                                neutral
                            ) { showSleepTimer = true }

                            // 没在循环时进面板设两点；正在循环时这一项就是「停止」，
                            // 用户不必再进面板点一次按钮
                            MoreAction.AB_LOOP -> if (!queue.reversing) {
                                val looping = queue.abLooping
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
                                        showAbLoop = true
                                    }
                                }
                            }

                            MoreAction.REVERSE -> ActionItem(
                                label = stringResource(R.string.action_reverse),
                                icon = AppIcons.reverse,
                                tint = if (queue.reversing) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    neutral
                                },
                                labelColor = if (queue.reversing) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            ) {
                                val wasReversing = queue.reversing
                                controller.toggleReverse()
                                // 开启时先把"要等几秒"讲清楚：解码整首歌是 1–3 秒的静默，
                                // 不提示就像点了没反应
                                Toast.makeText(
                                    context,
                                    if (wasReversing) R.string.reverse_off else R.string.reverse_preparing,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }

                            MoreAction.SHARE -> ActionItem(
                                stringResource(R.string.action_share),
                                AppIcons.share,
                                neutral
                            ) {
                                onShare()
                                onDismiss()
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
                                onDismiss()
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
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        FloatingSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.gutter, vertical = 4.dp),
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
private fun AbLoopSheet(controller: PlaybackController, queue: QueueState) {
    val context = LocalContext.current
    val position = queue.positionMs

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        FloatingSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.gutter, vertical = 4.dp),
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
                        value = queue.abA,
                        modifier = Modifier.weight(1f)
                    ) { controller.setAbStart() }
                    AbPointButton(
                        label = stringResource(R.string.ab_point_b),
                        value = queue.abB,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (!controller.setAbEnd()) {
                            Toast.makeText(context, R.string.ab_b_gap, Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (queue.abLooping) {
                    OutlinedButton(
                        // 与菜单项里的「停止 A-B 循环」同一个语义：连两点一起作废
                        onClick = { controller.clearAb() },
                        modifier = Modifier.fillMaxWidth().height(Size.buttonHeight),
                        shape = RoundedCornerShape(Radius.button)
                    ) {
                        Text(
                            text = stringResource(R.string.ab_loop_stop),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                } else {
                    val ready = queue.abA != null && queue.abB != null
                    Button(
                        onClick = {
                            if (!controller.startAbLoop()) {
                                Toast.makeText(context, R.string.ab_need_both, Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = ready,
                        modifier = Modifier.fillMaxWidth().height(Size.buttonHeight),
                        shape = RoundedCornerShape(Radius.button)
                    ) {
                        Text(
                            text = stringResource(R.string.ab_start),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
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
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(Size.buttonHeight),
        shape = RoundedCornerShape(Radius.button),
        contentPadding = PaddingValues(horizontal = 8.dp)
    ) {
        Text(
            text = if (value == null) {
                label
            } else {
                "$label  ${TimeFormatter.duration(value)}"
            },
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1
        )
    }
}

/** 弹窗头部：标题 + 圆形关闭按钮 */
@Composable
private fun SheetHeader(title: String, onClose: () -> Unit) {    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Space.gutter, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.close,
                contentDescription = stringResource(R.string.action_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Size.iconSmall)
            )
        }
    }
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