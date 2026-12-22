package com.xingsen.rainmusic.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
 * - `box-shadow` 的**负 spread 做不到**：改用 `Modifier.shadow` 的 spotColor 压暗边缘，
 *   扩散范围用 elevation 近似。
 * - `backdrop-filter` 的 **saturate(1.7)** 现在**做得到**了：底稿里引的液态玻璃库
 *   （`io.github.kyant0:backdrop`）自带 `vibrancy()`（饱和度 ×1.5）与
 *   `colorControls(brightness, contrast, saturation)`，走 RenderEffect（API 31+）。
 *   底栏 / 迷你播放条的真玻璃通道已经启用它——见 `GlassSurface`。
 *
 * （更正记录：此前这里写的是"Android 没有提饱和度的 API"，那是**错的**，
 *  错因是把"系统没有"当成了"库里也没有"。）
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
    val scrim: Color,
    /** 边缘亮线的线宽：材质档 0/1 为 0（无亮线），2 档 0.5dp，3 档起 1dp */
    val lineWidth: Dp = 1.dp,
    /** 散射投影的强度系数：档 0 为 0（无投影），档 4 为 1（原值） */
    val shadowScale: Float = 1f,
    /**
     * 折射环（内侧渐变描边）宽度：玻璃的"厚"在边缘折光时的读数。
     *
     * 与 [line] 的分工：亮线是**最外缘的一根 1dp 亮线**（像倒角的高光），
     * 折射环是**从边缘往里的一段渐变**（像光穿过玻璃厚度的偏折）。
     * 只有亮线时玻璃是"一张硬卡片"；补上折射环才有"一块玻璃"的体积。
     */
    val rimWidth: Dp = 2.dp,
    /** 折射环峰值 alpha（上缘 ×1.0 / 下缘 ×0.45 在绘制侧施加方向性） */
    val rimAlpha: Float = 0.55f,
    /** 内阴影带宽度：折射环内侧再压一道暗，避免边缘过曝 */
    val innerShadeWidth: Dp = 3.dp,
    /** 内阴影带峰值 alpha */
    val innerShadeAlpha: Float = 0.10f,
    /**
     * 折射环的颜色（§18.10 观感修正）：环不再硬编码白色——深色下白环是"发亮描边"，
     * 要的是"微弱轮廓光"。深色基线给近白低透明，且在 `atTier` 处再乘 0.35 衰减。
     */
    val rimColor: Color = Color.White,
    /** 内阴影带的颜色：随主题走（深色下用更深的紫黑而不是纯黑） */
    val innerShadeColor: Color = Color.Black,
    /**
     * 按下焦散（弧光）峰值 alpha：只在按下时出现，档 0/1 恒为 0。
     *
     * 焦散是"光穿过玻璃厚度后聚在下缘"的那道亮弧——它是液态玻璃最有辨识度的一个细节，
     * 也是本项目里最后一个**定义了却从不绘制**的 token（见 `GlassSurface` 的焦散绘制）。
     *
     * **为什么是 0.30 而不是 0.08**：玻璃面在真折射档上只有 34% 不透明，
     * 底下透出来的本来就是浅色；8% 的白弧压在浅色上等于没有。
     * 0.30 才够读出"下缘被点亮"——这一下就是"手按在玻璃上"的全部说服力。
     */
    val causticAlpha: Float = 0.30f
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
    scrim = Color(0x2E000000),       // 黑 18%
    rimColor = Color(0xE6FFFFFF),    // 白 90%：浅色下环要亮才读得出"折光"
    // 带紫的深色（与投影同族）满 alpha：浓度与原纯黑一致，只换色相
    innerShadeColor = Color(0xFF281450)
)

/** 深色：面色用略微带紫的近黑，避免纯黑面在暗底上"消失" */
val DarkGlass = GlassColors(
    face = Color(0xFF242130),        // 受光面上端（比纯黑略紫）
    // §18.10 第 4 条：落差拉到 ~12 级（原 7 级）——深色下玻璃要有"上亮下暗"的体积感，
    // 不能是"一圈亮环 + 一块纯色"。浅色不动（白面落差大了下半截显脏）。
    faceDeep = Color(0xFF181524),    // (24,21,36)：与 face 差 12 级
    line = Color(0x2EFFFFFF),        // 白 18%
    highlight = Color(0x24FFFFFF),   // 白 14%
    // §18.10 第 4 条：深色投影降浓度（72% → 60%）——深底上 72% 的黑投影糊成一团，
    // 体积感靠面落差表达，投影只负责"浮起来"
    shadow = Color(0x99000000),      // 黑 60%
    scrim = Color(0x52000000),       // 黑 32%
    // §18.10 观感：深色下环是"微弱轮廓光"不是"发亮描边"——低透明近白，atTier 再 ×0.35
    rimColor = Color(0x52C8C4E0),
    // 黑 90%：浓度与原纯黑接近（0.9×0.55 ≈ 0.50 vs 原 0.55），能读出厚度又不发死
    innerShadeColor = Color(0xE6000000)
)

/**
 * 两套玻璃 token 之间的线性插值。
 *
 * **为什么需要它**：播放页的底栏要用**暗面**，其它页面用主题面。
 * 如果只是"亮面 ⇄ 暗面"地整体换掉（Boolean 切换），胶囊面会在切页那一帧整块跳变——
 * 文字在淡，面在跳，两件事对不上。插值之后面与字能一起淡。
 *
 * 颜色按 sRGB 分量插值，宽度与浓度按标量插值。
 */
fun GlassColors.lerpTo(other: GlassColors, fraction: Float): GlassColors {
    val f = fraction.coerceIn(0f, 1f)
    fun dp(a: Dp, b: Dp): Dp = a + (b - a) * f
    fun fl(a: Float, b: Float): Float = a + (b - a) * f
    return GlassColors(
        face = lerp(face, other.face, f),
        faceDeep = lerp(faceDeep, other.faceDeep, f),
        line = lerp(line, other.line, f),
        highlight = lerp(highlight, other.highlight, f),
        shadow = lerp(shadow, other.shadow, f),
        scrim = lerp(scrim, other.scrim, f),
        lineWidth = dp(lineWidth, other.lineWidth),
        shadowScale = fl(shadowScale, other.shadowScale),
        rimWidth = dp(rimWidth, other.rimWidth),
        rimAlpha = fl(rimAlpha, other.rimAlpha),
        innerShadeWidth = dp(innerShadeWidth, other.innerShadeWidth),
        innerShadeAlpha = fl(innerShadeAlpha, other.innerShadeAlpha),
        rimColor = lerp(rimColor, other.rimColor, f),
        innerShadeColor = lerp(innerShadeColor, other.innerShadeColor, f),
        causticAlpha = fl(causticAlpha, other.causticAlpha)
    )
}

/**
 * 用 `staticCompositionLocalOf` 而不是 `compositionLocalOf`：
 * 它在主题切换时整体重组一次就够了，不需要细粒度追踪读取——玻璃 token 每帧都在读，
 * 动态版本的快照开销反而更贵。
 */
val LocalGlass = staticCompositionLocalOf { LightGlass }

// ---------------------------------------------------------------------------
// 材质档（设置 → 用户界面 → 高级视觉动效 → 材质效果，5 档）
// ---------------------------------------------------------------------------

/**
 * 面 alpha 的档位系数（**没有真模糊时**的面浓度）。
 *
 * 这一列刻意只走 100% → 98%：它描述的是"背后没有模糊兜底"时的保守值，
 * 保证文字永远压得住背景。真正的通透度交给 [GlassTierSpec.faceScale]——
 * 那一列只在**确实有真模糊/真折射**时才生效（背后已经被糊过了，面可以透到底）。
 *
 * （上一版这里写的是"haze 取不到模糊所以只走 100% → 97%"，
 *  依据是 haze 1.6.10；现在真模糊由 `backdrop` 库提供，haze 已整条链路移除。）
 */
private val TierFaceAlpha = floatArrayOf(1f, 1f, 0.99f, 0.985f, 0.98f)

/** 边缘亮线相对主题基线的系数（浅色基线 85%、深色 18%，乘出来正好落在规格稿的 60/75/85%） */
private val TierLineFactor = floatArrayOf(0f, 0.45f, 0.70f, 0.88f, 1f)

/** 顶部高光相对基线的系数（浅色基线 90%，0.55 → 49.5% ≈ 规格稿的 50%） */
private val TierHighlightFactor = floatArrayOf(0f, 0.28f, 0.55f, 0.80f, 1f)

/** 亮线线宽：档 0 没有亮线，1/2 档半像素，3 档起 1dp */
private val TierLineWidth = floatArrayOf(0f, 0.5f, 0.5f, 1f, 1f)

/** 散射投影强度（相对调用方传入的 elevation）：4/10/14/18dp 对 20dp 默认值取比例 */
private val TierShadowScale = floatArrayOf(0f, 0.28f, 0.52f, 0.78f, 1f)

// --- 液态材质四件（规格稿 §23.14）。档 0 全 0：低配机不做任何附加绘制 ---

/** 折射环峰值系数 */
private val TierRimFactor = floatArrayOf(0f, 0.45f, 0.70f, 0.88f, 1f)

/** 折射环宽度系数（2dp × 它；档 2 只有 1.5dp，档 4 才满宽） */
private val TierRefractFactor = floatArrayOf(0f, 0.50f, 0.75f, 0.90f, 1f)

/** 内阴影带系数（宽度与 alpha 同乘） */
private val TierInnerShadeFactor = floatArrayOf(0f, 0.45f, 0.65f, 0.85f, 1f)

/** 按下焦散系数：档 2 起才有弧光（档 2 只有 35%，档 4 满档） */
private val TierCausticFactor = floatArrayOf(0f, 0f, 0.35f, 0.70f, 1f)

/** 在 5 个档位之间线性取值；`tier` 可以是小数（档位切换时插值用） */
private fun Float.at(table: FloatArray): Float {
    val t = coerceIn(0f, 4f)
    val i = t.toInt().coerceAtMost(3)
    return table[i] + (table[i + 1] - table[i]) * (t - i)
}

/**
 * 按材质档产出玻璃 token。**这是材质档真正生效的唯一入口**：
 * `FloatingSurface` / `GlassSurface` 全项目 40 处调用都读 [LocalGlass]，
 * 在 Provider 处缩放一次，调用点一行都不用改。
 *
 * [tier] 取 0..4 的小数：0 = 纯色板（无亮线 / 无高光 / 无投影），4 = 液态玻璃。
 * 档 0 必须"看起来明显更素"，否则用户会以为开关坏了——所以三件光学件全部归零，
 * 而不是留一点点。
 */
fun GlassColors.atTier(tier: Float): GlassColors {
    val faceAlpha = tier.at(TierFaceAlpha)
    val lineFactor = tier.at(TierLineFactor)
    val highlightFactor = tier.at(TierHighlightFactor)
    val rimFactor = tier.at(TierRimFactor)
    val refractFactor = tier.at(TierRefractFactor)
    val innerFactor = tier.at(TierInnerShadeFactor)
    val causticFactor = tier.at(TierCausticFactor)
    // §18.10 观感：深色主题下折射环整体衰减到 35%——浅色白环是"折光"，深色白环是"描边"，
    // 必须压到"盯着找才看得到"的轮廓光水平。深浅用 face 亮度判断（rimColor 自身是低透明色，
    // luminance 只算 RGB 判断不了主题）；内阴影不衰减（它是厚度，不是光）。
    val rimToneFactor = if (face.luminance() < 0.5f) 0.35f else 1f
    // 面上下端的落差也按档递增：档 0/1 几乎是纯色板，档 2 起才有"受光面/背光面"的体积感。
    // 用 tier/2 而不是 tier：浅色主题里白线压在白面上本来就看不出，体积感是少数几个
    // 还能分辨档位的地方，不能在第 1 档就顶满。
    val deep = lerp(face, faceDeep, (tier / 2f).coerceIn(0f, 1f))
    return copy(
        face = face.copy(alpha = face.alpha * faceAlpha),
        faceDeep = deep.copy(alpha = deep.alpha * faceAlpha),
        line = line.copy(alpha = line.alpha * lineFactor),
        highlight = highlight.copy(alpha = highlight.alpha * highlightFactor),
        lineWidth = tier.at(TierLineWidth).dp,
        shadowScale = tier.at(TierShadowScale),
        // 宽度与 alpha 分开算：宽度乘 refract（档 2 只画 1.1dp），alpha 乘 rim
        rimWidth = (rimWidth.value * refractFactor).dp,
        rimAlpha = rimAlpha * rimFactor,
        // 环颜色随主题 token 走，且档 0/1 全 0（与 rimAlpha 同系数归零）
        rimColor = rimColor.copy(alpha = rimColor.alpha * rimToneFactor),
        innerShadeColor = innerShadeColor.copy(alpha = innerShadeColor.alpha * innerFactor),
        innerShadeWidth = (innerShadeWidth.value * innerFactor).dp,
        innerShadeAlpha = innerShadeAlpha * innerFactor,
        causticAlpha = causticAlpha * causticFactor
    )
}
