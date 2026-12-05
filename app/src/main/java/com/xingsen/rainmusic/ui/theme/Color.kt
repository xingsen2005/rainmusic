package com.xingsen.rainmusic.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 设计 token（来源：Pixso 设计稿 `2_SLPmLxPJsfFcpDo35zeg` 的 `$style/Light|Dark` 变量组）。
 *
 * 约定：
 * - 品牌色与语义色直接取设计稿值；
 * - 文字色沿用设计稿"黑色叠透明度"的做法（90/60/38%），而不是写死三个灰值，
 *   这样深色模式换白色底即可自动反相；
 * - 承担小字号文本的语义色额外提供 `XxxText` 加深版（同色相，对比度 ≥ 4.5:1）：
 *   设计稿的 alert/confirm 原色对白底只有 2.3–3.7:1，只适合做图标与色块。
 */

// ---------- Light ----------
val Bg = Color(0xFFF1F3F5)          // background_secondary
val CardBg = Color(0xFFFFFFFF)      // comp_background_list_card
val Primary = Color(0xFF0A59F7)     // brand
val Danger = Color(0xFFE83B3D)      // alert
val Warning = Color(0xFFED6F21)     // warning
val Confirm = Color(0xFF64BB5C)     // confirm

val TextPrimary = Color(0xE6000000)   // 90%
val TextSecondary = Color(0x99000000) // 60%
val TextTertiary = Color(0x61000000)  // 38%
val DividerColor = Color(0x14000000)  // 8%

/**
 * 进度条轨道 / 开关关闭态底色。
 *
 * 原值 #D5D9DF 对页面底色 #F1F3F5 只有 1.27:1，4dp 的轨道几乎看不见；
 * 改为 #A6AEBB 后为 2.0:1（深色模式 #3A404B 对 #0E1013 为 1.83:1），
 * 与浅灰底形成可辨认的边界，但仍明显弱于 #0A59F7 的填充段（白底 5.55:1），不抢视觉权重。
 */
val TrackBg = Color(0xFFA6AEBB)

/**
 * 次要按钮（浅底 + 主色文字）的底色。
 *
 * 不能直接用 `surfaceVariant`——那套主题把它映射成了页面底色 `#F1F3F5`，
 * 铺上去和背景完全融为一体，按钮看起来只剩一行悬空的蓝字。
 * 原型该按钮是 `#E6E8E9`，比页面底色深一档，圆角轮廓才立得住。
 */
val SecondaryButtonBg = Color(0xFFE6E8E9)

// 小字场景的加深版语义色（保持色相）
val DangerText = Color(0xFFC23538)
val WarningText = Color(0xFFB4441A)
val ConfirmText = Color(0xFF2F7A34)

// ---------- Dark ----------
val BgDark = Color(0xFF0E1013)
val CardBgDark = Color(0xFF1B1E22)
val PrimaryDark = Color(0xFF8AB4FF)
val DangerDark = Color(0xFFFF8A80)
val WarningDark = Color(0xFFFFB86B)
val ConfirmDark = Color(0xFF7BC47F)

val TextPrimaryDark = Color(0xE6FFFFFF)
val TextSecondaryDark = Color(0x99FFFFFF)
val TextTertiaryDark = Color(0x61FFFFFF)
val DividerColorDark = Color(0x1FFFFFFF)
val TrackBgDark = Color(0xFF3A404B)

/** 深色下的次要按钮底色：比卡片 #1B1E22 深、比页面 #0E1013 浅，夹在中间才能看出形状 */
val SecondaryButtonBgDark = Color(0xFF272B30)

val DangerTextDark = Color(0xFFFF8A80)
val WarningTextDark = Color(0xFFFFB86B)
val ConfirmTextDark = Color(0xFF7BC47F)
