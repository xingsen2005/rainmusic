package com.xingsen.rainmusic.ui.theme

import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.Elevation

/**
 * 尺寸 token（来源：Pixso 设计稿 360×792dp 画板实测值）。
 *
 * 说明：设计稿按 360dp 画布标注；Android 设备多为 392–411dp，dp 数值**不做等比缩放**，
 * 多出的宽度由居中/留白吸收。
 *
 * 2026-12-03 调整：真机 411×914dp 下 48dp 行高显得稀疏、元素偏小，密度整体抬到消费级音乐 App
 * 的水平（56dp 行 / 48dp 封面 / 60dp 导航），代价是一屏少约 2 行。
 */
/**
 * 投影层级（2026-12-05 新增，阶段 1 的 1.5「卡片层次分级」）。
 *
 * 之前全项目 22 处写 `shadow = Elevation.card`：2dp 投影在 #F1F3F5 的灰底上几乎不可见，
 * 卡片与页面同层——这就是"整页像一块板"的直接原因。
 * 现在按"离用户多远"分三档，页面里不再出现裸数值：
 *
 * - [card]：贴在页面上的内容卡（主题色卡、设置分组卡）——只是轻轻抬起来；
 * - [panel]：主面板（底部导航、迷你播放条）——必须一眼看出是浮在内容之上；
 * - [floating]：浮层（下拉、排序、批量操作）——最高，因为它挡住了下面的内容。
 *
 * 不用 M3 的 `tonalElevation`：那套带主色调 tint，在灰底上会发脏。
 */
object Elevation {
    val flat = 0.dp
    val card = 6.dp
    val panel = 12.dp
    val floating = 20.dp
    val dialog = 24.dp
}

object Radius {
    /** 卡片 / 选择器 */
    val card = 20.dp

    /** 列表内的小色块 / 标签 */
    val small = 12.dp

    /** 底部弹层 */
    val sheet = 28.dp

    /** 底部导航胶囊、分段控件 */
    val pill = 40.dp

    /** 按钮 */
    val button = 20.dp

    /** 列表缩略图（48dp 封面） */
    val cover = 8.dp

    /** 大图封面（网格卡片、详情页头图） */
    val coverLarge = 16.dp

    /** 圆形头像 / 返回键 */
    val circle = 999.dp
}

object Size {
    /** 底部导航胶囊高度 */
    val bottomBarHeight = 60.dp

    /** 底部胶囊到底边的间距 */
    val bottomBarMargin = 8.dp

    /** 内容区需要为底部胶囊让出的高度（胶囊 + 间距 + 呼吸位） */
    val bottomBarInset = 78.dp

    /** 列表行最小高度：消费级密度，两行文本 + 上下各 6dp 呼吸 */
    val rowMinHeight = 56.dp

    /**
     * 歌曲行高度（2026-12-05 从 56dp 抬到 64dp）。
     *
     * 56dp 时 48dp 封面上下只剩 4dp，连续十几行在视觉上首尾相接成"贴图带"。
     * 64dp 给到上下各 8dp 呼吸，一屏仍能看 9–10 行——比继续加到 72dp 划算。
     */
    val songRowHeight = 64.dp

    /**
     * 艺术家 / 专辑等「资料列表」行高。与 [songRowHeight] 取同一个值：
     * 原来这里是 56dp（48dp 圆形头像 + 上下各 4dp），比歌曲行紧一档，
     * 两个页面来回切时疏密感对不上，看起来像"艺术家列表挤在一起"。
     */
    val mediaRowHeight = 64.dp

    /** 工具行（数量 / 排序 / 多选）高度：与 48dp 触控下限对齐，不再单列 44dp 容器 */
    val toolRowHeight = 48.dp

    /** 按钮高度 */
    val buttonHeight = 40.dp

    /** 歌曲行封面 */
    val songCover = 48.dp

    /** 列表图标 */
    val iconSmall = 20.dp

    /** 顶栏 / 主导航图标 */
    val iconNormal = 24.dp

    /** 强调图标（播放页上一首/下一首） */
    val iconLarge = 30.dp

    /** 顶部返回键视觉尺寸 */
    val backButton = 40.dp

    /** 顶部栏总高 */
    val topBarHeight = 56.dp

    /** 开关尺寸 */
    val switchWidth = 36.dp
    val switchHeight = 20.dp

    /** 播放页主按钮直径 */
    val playButton = 64.dp

    /** 滑块轨道粗细（静止 / 拖动） */
    val seekTrack = 8.dp
    val seekTrackActive = 10.dp

    /** 滑块推子直径（静止 / 拖动） */
    val seekThumb = 14.dp
    val seekThumbActive = 18.dp

    /** 滑块触控区高度：视觉只有 8dp，手指需要 48dp */
    val seekTouchHeight = 48.dp
}

object Space {
    /** 屏幕左右边距 / 列表内容边距（唯一内容栅格） */
    val gutter = 16.dp

    /** 沉浸页（播放页、详情页头图）的左右边距 */
    val gutterWide = 24.dp

    /** 卡片之间的间距 */
    val cardGap = 12.dp

    /** 行内水平内边距 */
    val rowHorizontal = 16.dp

    /** 卡片内部块间距 */
    val block = 12.dp

    /** 对话框内边距 */
    val dialog = 24.dp

    /** 对话框两侧留白：卡片宽 = min(屏宽, 560dp) − 2×这个值（原先是硬编码的 44dp） */
    val dialogGutter = 44.dp
}
