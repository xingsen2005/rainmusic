package com.xingsen.rainmusic.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.filled.VisibilityOff

/**
 * 图标集中定义，全部来自 `androidx.compose.material:material-icons-extended`。
 *
 * 为什么集中：原型里 40 个图标是逐一手绘的 SVG，线宽/端点/视觉重量都不统一；
 * 换成 Material Icons 后统一到 24dp 网格、2dp 描边，且同一含义只有一处定义，
 * 后续要换图标只需改这个文件。
 *
 * 命名约定：
 * - `Xxx` = 未选中（Outline 线性风格）；
 * - `XxxOn` = 选中态（Filled 实心），仅底部导航需要；
 * - 播放控制类直接用 Filled，因为播放器控件的行业惯例是实心。
 *
 * RTL：方向性图标（返回、下一首、队列、列表视图）用 AutoMirrored 变体，
 * 阿拉伯语等从右到左语言下会自动翻转。
 */
object AppIcons {

    // ---------- 底部导航 ----------
    val songs = Icons.AutoMirrored.Outlined.QueueMusic
    val songsOn = Icons.AutoMirrored.Filled.QueueMusic
    val albums = Icons.Outlined.GridView
    val albumsOn = Icons.Filled.GridView
    val playing = Icons.Outlined.PlayCircle
    val playingOn = Icons.Filled.PlayCircle
    val artists = Icons.Outlined.Person
    val artistsOn = Icons.Filled.Person
    val settings = Icons.Outlined.Settings
    val settingsOn = Icons.Filled.Settings

    // 可自由增删的扩展 Tab
    val favorites = Icons.Outlined.FavoriteBorder
    val favoritesOn = Icons.Filled.Favorite
    val stats = Icons.Outlined.BarChart
    val statsOn = Icons.Filled.BarChart
    val hiddenSongs = Icons.Outlined.VisibilityOff
    val hiddenSongsOn = Icons.Filled.VisibilityOff
    // 流派用「标签」而不是四宫格 Category：后者与「专辑」的 GridView 几乎同形
    val genres = Icons.Outlined.Sell
    val genresOn = Icons.Filled.Sell

    // ---------- 播放控制 ----------
    val play = Icons.Filled.PlayArrow
    val pause = Icons.Filled.Pause
    val previous = Icons.Filled.SkipPrevious
    val next = Icons.Filled.SkipNext
    val shuffle = Icons.Filled.Shuffle
    val repeatAll = Icons.Filled.Repeat
    val repeatOne = Icons.Filled.RepeatOne

    // ---------- 播放页信息区 ----------
    val favorite = Icons.Filled.Favorite
    val favoriteOutline = Icons.Outlined.FavoriteBorder
    val queue = Icons.AutoMirrored.Filled.QueueMusic
    val more = Icons.Filled.MoreVert
    val moreHorizontal = Icons.Filled.MoreHoriz

    // ---------- 侧边快捷功能按钮 ----------
    val equalizer = Icons.Filled.Equalizer
    val volumeUp = Icons.AutoMirrored.Filled.VolumeUp
    val volumeOff = Icons.AutoMirrored.Filled.VolumeOff
    val darkMode = Icons.Filled.DarkMode
    val lightMode = Icons.Filled.LightMode

    // ---------- 列表 / 排序 ----------
    val sort = Icons.AutoMirrored.Filled.Sort
    val viewList = Icons.AutoMirrored.Filled.ViewList
    val viewGrid = Icons.Filled.GridView
    val search = Icons.Filled.Search
    val emptySearch = Icons.Outlined.SearchOff
    val close = Icons.Filled.Close
    val check = Icons.Filled.Check
    val add = Icons.Filled.Add

    // ---------- 设置页 ----------
    val back = Icons.AutoMirrored.Filled.ArrowBack
    val chevronRight = Icons.AutoMirrored.Filled.KeyboardArrowRight
    val chevronDown = Icons.Filled.KeyboardArrowDown
    val chevronUp = Icons.Filled.KeyboardArrowUp
    val playlistAdd = Icons.AutoMirrored.Filled.PlaylistAdd
    val playlistRemove = Icons.Filled.RemoveCircleOutline
    val info = Icons.Outlined.Info
    val timer = Icons.Filled.Timer
    val share = Icons.Filled.Share
    val playlistPlay = Icons.AutoMirrored.Filled.PlaylistPlay
    // 永久删除用 DeleteForever 而不是垃圾桶：菜单里"移除"太多，
    // 只有一个图标明确带"不可恢复"的含义才不会被当成隐藏
    val deleteForever = Icons.Filled.DeleteForever

    // ---------- 媒体来源 ----------
    val folder = Icons.Filled.Folder
    val dragHandle = Icons.Filled.Menu
    val musicNote = Icons.Filled.MusicNote
}
