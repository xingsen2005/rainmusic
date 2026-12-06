package com.xingsen.rainmusic.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 液态玻璃材质 token。
 *
 * 数值来源：Lucian UX/UI Prompt #474「Glass music player」与官方 `--ux-glass*` 令牌
 * （https://lucianlabs.dev/uxui-prompt/#474 ，MIT）。原始 CSS：
 *
 * ```css
 * background: light-dark(rgba(255,255,255,.5), rgba(28,26,40,.42));
 * backdrop-filter: blur(22px) saturate(1.7);
 * box-shadow: inset 0 0 0 1px var(--ux-glass-line),   /* 边缘亮线 */
 *             inset 0 1px 0 light-dark(rgba(255,255,255,.9), rgba(255,255,255,.14)), /* 顶部高光 */
 *             0 24px 44px -26px var(--ux-shadow-strong);  /* 大散射投影 */
 * --ux-glass: rgba(255,255,255,.58) / .07
 * --ux-glass-line: rgba(255,255,255,.85) / .18
 * --ux-shadow-strong: rgba(40,30,80,.3) / rgba(0,0,0,.72)
 * ```
 *
 * 与 CSS 的差异（Compose 能力边界，不硬凑）：
 * - `backdrop-filter` 的 **saturate(1.7) 做不到**：Android 没有"对背后内容提饱和度"的 API。
 * - **真模糊（blur）在当前环境取不到**。项目用的 haze 1.6.10 已按官方结构接入
 *   （`AppScaffold` 里 content 包 `hazeSource`、底栏/浮层用 `hazeEffect`），但真机实测
 *   **完全没有模糊输出**：把面色 alpha 调成 0 之后，浮层背后的封面与文字依然清晰可辨，
 *   底栏也一样。因此玻璃改为「实心磨砂」——面色提到 92/90%，靠下列三项做出材质感：
 *   1dp 亮线（玻璃厚度）+ 顶部 1dp 高光（光从上方来）+ 带紫的大散射投影（不再用 M3 那层
 *   在灰底上发脏的阴影）。这条路子同样出自 Lucian：#001 的实心玻璃按钮靠的就是这套边缘光学。
 * - `box-shadow` 的**负 spread 做不到**：改用 `Modifier.shadow` 的 spotColor 压暗边缘，
 *   扩散范围用 elevation 近似。
 */
data class GlassColors(
    /** 面上端色（受光面） */
    val face: Color,
    /** 面下端色（背光面）：与 [face] 组成垂直渐变，玻璃的"体积感"主要来自这道渐变 */
    val faceDeep: Color,
    /** 1dp 边缘亮线（玻璃的"厚度"） */
    val line: Color,
    /** 顶部 1dp 高光：光从上方来 */
    val highlight: Color,
    /** 大散射投影色 */
    val shadow: Color,
    /** 弹层遮罩 */
    val scrim: Color
)

/** 浅色：面色取「几乎不透光的白」，靠亮线/高光/带紫投影做出玻璃感 */
val LightGlass = GlassColors(
    // 92% 而非 CSS 的 56%：见下方 haze 实测结论——真模糊拿不到时，56% 的白只会"透字"，
    // 读起来像没做完的半透明层；92% 既保留一点透光，又保证文字永远压得住背景
    face = Color(0xFFFFFFFF),        // 受光面上端
    faceDeep = Color(0xFFFBFCFE),    // 只压半档：落差再大，20dp 圆角的长卡片下半截就会显脏
    line = Color(0xD9FFFFFF),        // 白 85%
    highlight = Color(0xE6FFFFFF),   // 白 90%
    shadow = Color(0x4D281E50),      // rgba(40,30,80,.30)
    scrim = Color(0x2E000000)        // 黑 18%
)

/** 深色：面色用略微带紫的近黑，避免纯黑面在暗底上"消失" */
val DarkGlass = GlassColors(
    face = Color(0xFF242130),        // 受光面上端（比纯黑略紫）
    faceDeep = Color(0xFF1D1A28),    // 只压半档（理由同上）
    line = Color(0x2EFFFFFF),        // 白 18%
    highlight = Color(0x24FFFFFF),   // 白 14%
    shadow = Color(0xB8000000),      // 黑 72%
    scrim = Color(0x52000000)        // 黑 32%
)

/**
 * 用 `staticCompositionLocalOf` 而不是 `compositionLocalOf`：
 * 它在主题切换时整体重组一次就够了，不需要细粒度追踪读取——玻璃 token 每帧都在读，
 * 动态版本的快照开销反而更贵。
 */
val LocalGlass = staticCompositionLocalOf { LightGlass }
