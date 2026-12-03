package com.xingsen.rainmusic.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 尺寸 token（来源：Pixso 设计稿 360×792dp 画板实测值）。
 *
 * 说明：设计稿按 360dp 画布标注；Android 设备多为 392–411dp，dp 数值**不做等比缩放**，
 * 多出的宽度由居中/留白吸收。
 *
 * 2026-12-03 调整：真机 411×914dp 下 48dp 行高显得稀疏、元素偏小，密度整体抬到消费级音乐 App
 * 的水平（56dp 行 / 48dp 封面 / 60dp 导航），代价是一屏少约 2 行。
 */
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

    /** 进度条轨道粗细 */
    val seekTrack = 4.dp

    /** 进度条滑块直径（静止 / 拖动） */
    val seekThumb = 10.dp
    val seekThumbActive = 14.dp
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
}
