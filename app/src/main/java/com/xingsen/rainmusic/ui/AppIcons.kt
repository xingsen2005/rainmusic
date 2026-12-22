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
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.HideImage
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
import androidx.compose.material.icons.filled.MyLocation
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
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Image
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
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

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
    /** 进入多选：清单+勾。不用复选框——复选框在列表页会被读成"这一行可勾选" */
    val multiSelect = Icons.Filled.Checklist
    val check = Icons.Filled.Check
    val add = Icons.Filled.Add
    /** 定位到当前播放曲目：准星造型，比"向下箭头"更能表达"跳到这一首" */
    val locate = Icons.Filled.MyLocation

    /**
     * 编辑元数据：带横线的便签，明确是"改文字内容"。
     * 用 Filled.Edit 会与"重命名"混为一谈（本应用没有重命名，但不能让用户以为有）。
     */
    val editNote = Icons.Outlined.EditNote

    val image = Icons.Outlined.Image
    val imageClear = Icons.Filled.HideImage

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

    // ---------- 更多操作里的时间轴类功能 ----------
    /**
     * 倒放：用「快退」的实心双箭头。Material 没有"倒着播"的图标，
     * 双箭头在这个菜单里不会被误读成"上一首"（上一首是单箭头 + 竖线）。
     */
    val reverse = Icons.Filled.FastRewind

    /**
     * A-B 循环：一条轨道 + 两个向下标记。
     *
     * 造型刻意与播放页进度条上的 A / B 标记一致（同一个符号在两个位置出现，
     * 用户点完菜单再看进度条能对上）。Material 的 Repeat 已经给了播放模式，
     * 这里复用会让"循环这一首"和"循环这一段"变成同一个图标。
     */
    val abLoop: ImageVector = ImageVector.Builder(
        name = "abLoop",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // 轨道
        path(fill = SolidColor(Color.White)) {
            moveTo(2f, 17f); lineTo(22f, 17f); lineTo(22f, 19f); lineTo(2f, 19f); close()
        }
        // A 标记
        path(fill = SolidColor(Color.White)) {
            moveTo(5f, 6f); lineTo(11f, 6f); lineTo(11f, 12f)
            lineTo(8f, 15f); lineTo(5f, 12f); close()
        }
        // B 标记
        path(fill = SolidColor(Color.White)) {
            moveTo(13f, 6f); lineTo(19f, 6f); lineTo(19f, 12f)
            lineTo(16f, 15f); lineTo(13f, 12f); close()
        }
    }.build()

    // ---------- 媒体来源 ----------
    val folder = Icons.Filled.Folder
    val dragHandle = Icons.Filled.Menu
    val musicNote = Icons.Filled.MusicNote
}
