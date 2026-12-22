package com.xingsen.rainmusic.ui.player

import androidx.compose.ui.unit.dp

/**
 * 曲名 / 艺名的**接力**（§23.21⑤）。
 *
 * ## 它解决什么
 *
 * 播放页与歌词页各有一份曲名 / 艺名：封面模式那份在大封面下面（大字号），
 * 歌词页那份在左上角小封面旁边（小字号）。两份**位置与字号都不同**，
 * 所以切页时它们只能靠淡入淡出交接。
 *
 * 原来的交接读起来是"突然消失 / 突然出现"，根因不在淡出淡入本身，
 * 而在**驱动它的那条曲线**：面板进度 `progress` 走的是 emphasized
 * （`cubic-bezier(.2,.8,.2,1)`），这条曲线**前段极快**——
 * 240ms 的进入动画里，`progress` 只用大约 28ms 就走完了 0→0.45。
 * 而封面模式的曲名正是按 `1 - progress/0.45` 淡出的，
 * 等于**两三帧之内**被抹掉；歌词页头部那份则跟着面板整体淡入，
 * 落点又换了一个地方，于是读作"突然出现"。
 *
 * ## 现在怎么做
 *
 * 给标题**单独一条匀速的接力进度**（`titleHandoff`）：
 * 1 = 封面模式那份在位，0 = 歌词页头部那份在位。
 *
 * 两份标题都按它走，并且**都朝页面顶部漂**：
 * 封面模式那份先退场（漂 24dp），歌词页头部那份后落位（从上方 24dp 落下来）。
 * 两段之间留一小段重叠（各自透明度都在 20% 以下），
 * 看上去是"交接"而不是"换页"。
 *
 * 接力进度用**线性**曲线（`Motion.scaled(..., easing = LinearEasing)`）：
 * 曲线本身要让整段动画都看得见，前段极快的曲线会把交接重新压成硬切。
 */

/** 封面模式那份从接力进度多少开始退场（低于它就完全看不见了） */
private const val CoverTitleFadeFrom = 0.40f

/** 歌词页头部那份从接力进度多少开始进场（高于它就完全看不见了） */
private const val HeaderTitleFadeFrom = 0.50f

/**
 * 接力时的漂移距离。
 *
 * 两份标题都朝页面顶部走：封面模式那份向上漂走，歌词页头部那份从上方落下来。
 * 方向一致才读得出"同一份文字换了位置"，方向不一致就是两个无关的东西在闪。
 */
internal val TitleHandoffRise = 24.dp

/**
 * 封面模式那份曲名 / 艺名的透明度（0 = 隐藏）。
 *
 * 接力进度从 1 走到 [CoverTitleFadeFrom] 的这一段里，它从 1 淡到 0。
 */
internal fun coverTitleAlpha(handoff: Float): Float =
    ((handoff - CoverTitleFadeFrom) / (1f - CoverTitleFadeFrom)).coerceIn(0f, 1f)

/**
 * 歌词页头部那份曲名 / 艺名的透明度（0 = 隐藏）。
 *
 * 接力进度从 [HeaderTitleFadeFrom] 走到 0 的这一段里，它从 0 淡到 1。
 * 两段有约 10% 的重叠，重叠处两份都在 20% 透明度以下，不会糊成"两个标题"。
 */
internal fun headerTitleAlpha(handoff: Float): Float =
    ((HeaderTitleFadeFrom - handoff) / HeaderTitleFadeFrom).coerceIn(0f, 1f)
