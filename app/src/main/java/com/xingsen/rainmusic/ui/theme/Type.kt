package com.xingsen.rainmusic.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 字阶：对齐设计稿的 Font 变量组，并按真机 411×914dp 的观感整体上抬一档
 * （设计稿是 360dp 画布，直接照搬 px 换算出的 sp 在 QHD 屏上会显得又小又稀）。
 *
 * 关键决策：`labelMedium` 是使用最多的一档（列表副标题、计数、时间），
 * 从 12sp 提到 13sp；`labelSmall` 从 10sp 提到 11sp —— 10sp 在 560dpi 上已接近可读下限。
 *
 * 设计稿里 lineHeight 记为 1（画板自动行高），落地时按字号 ×1.35~1.4 取整，保证中文行距透气。
 * 字体族不指定自定义字体：设计稿用的思源黑体在 Android 上就是系统自带的 Noto Sans CJK，
 * 打包 TTF 只会增加 5–8MB 体积而不改变中文观感。
 */
private fun text(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp
)

val AppTypography = Typography(
    // Display —— 56 / 48 / 36
    displayLarge = text(56, 72, FontWeight.Medium),
    displayMedium = text(48, 62, FontWeight.Medium),
    displaySmall = text(36, 48, FontWeight.Medium),
    // Title —— 32 / 26 / 22（页面大标题用 headlineLarge，详情页标题用 headlineSmall）
    headlineLarge = text(32, 42, FontWeight.SemiBold),
    headlineMedium = text(26, 36, FontWeight.SemiBold),
    headlineSmall = text(22, 30, FontWeight.SemiBold),
    titleLarge = text(20, 28, FontWeight.SemiBold),
    titleMedium = text(16, 24, FontWeight.Medium),
    titleSmall = text(15, 21, FontWeight.Medium),
    // Subtitle → body
    bodyLarge = text(16, 26),
    bodyMedium = text(14, 21),
    bodySmall = text(13, 19),
    // Caption → label
    labelLarge = text(15, 21, FontWeight.Medium),
    labelMedium = text(13, 18, FontWeight.Medium),
    labelSmall = text(11, 15, FontWeight.Medium)
)

/**
 * M3 字阶之外的补充档位：M3 的 15 个槽位没有"比 headlineSmall 更醒目、但不是 display"
 * 的位置，而播放页曲名正需要这一档（26–28sp），否则曲名会和列表标题一个量级。
 */
object AppType {
    /** 播放页曲名 / 沉浸页大标题 */
    val accent = text(28, 36, FontWeight.SemiBold)
}
