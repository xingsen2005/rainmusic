package com.xingsen.rainmusic.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.DarkGlass
import com.xingsen.rainmusic.ui.theme.DividerColor
import com.xingsen.rainmusic.ui.theme.atTier
import com.xingsen.rainmusic.ui.theme.lerpTo
import com.xingsen.rainmusic.ui.theme.LocalGlass
import com.xingsen.rainmusic.ui.theme.LocalMaterialLevel
import com.xingsen.rainmusic.ui.theme.GlassTierSpec
import com.xingsen.rainmusic.ui.theme.Radius
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.isRuntimeShaderSupported
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.shapes.RoundedRectangularShape

/**
 * 真折射通道的**基准**参数。真正的取值 = 基准 × [GlassTierSpec] 的档位系数。
 *
 * **量纲是像素，不是比例**：`lens()` 的第二个参数在着色器里是
 * `refractedCoord = coord + d * grad`，`d` 直接加到采样坐标上——
 * 也就是说它是**采样位移的像素值**。传 0.25 意味着"把背景挪动四分之一像素"，
 * 着色器照跑，但肉眼绝对看不出来（这正是之前"底栏只有毛玻璃"的原因）。
 *
 * 取值参考上游 `LiquidBottomTabs`：`lens(24.dp, 24.dp)`。
 */
private val RefractionHeightDp = 24.dp
private val RefractionAmountDp = 18.dp
private val BlurRadiusDp = 18.dp

/**
 * 折射量随按下的增强倍数：静止 1.00 倍 → 按下 1.60 倍。
 *
 * 液态玻璃的"被按住"读感主要来自**折射变强**（背景弯得更狠），
 * 而不是面变亮——面变亮是普通按钮的做法。
 */
private const val RefractionAmountPressBoost = 0.6f

/**
 * 库自带镜面高光 / 内阴影的强度（真折射路径下才启用）。
 *
 * 这两件是**真光学件**：高光走 SDF 梯度（随形状边缘变化），
 * 内阴影是玻璃的"厚度"。此前项目把它们全传 null、自己手绘描边，
 * 于是边缘读起来像"控件描边"而不是"玻璃"。
 */
private const val LibraryHighlightAlpha = 0.45f
private const val LibraryInnerShadowAlpha = 0.22f
private val LibraryInnerShadowRadius = 8.dp

/**
 * 真折射背景源的全局通道（P2）：[AppScaffold] 在采集节点上提供，
 * 迷你条 / 返回键等后代玻璃件直接读它，不必逐层透传（返回键有 16 个调用点，
 * 参数透传会在每个详情页漏）。`AppScaffold` 之外读到的恒为 null → 走实心磨砂。
 */
val LocalLayerBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * 玻璃材质的三档：决定"这块面板有多像玻璃"。
 *
 * - [Glass]：真模糊 + 56% 面色。浮在内容之上、背后有东西可透的容器都用它。
 * - [Solid]：不模糊的纯色面。用于背后没有内容可透的位置（例如贴在页面底色上的说明卡），
 *   免得为了模糊而模糊——透明 56% 的白色贴在 #F1F3F5 上只会显得发灰。
 * - [Tinted]：玻璃 + 一层 12% 主色，用于需要"属主"身份的容器（当前播放的一条、选中项）。
 */
enum class GlassVariant { Glass, Solid, Tinted }

/**
 * 液态玻璃面板：模糊 → 饱和度提升 → 面 → 折射 → 镜面高光 → 内阴影 → 亮边 → 焦散 → 投影。
 *
 * 层序不能换（后画的压先画的）：
 * 1. 投影在最外层（`shadow` 不裁剪、不参与内容绘制）；
 * 2. 模糊只作用于"背后的世界"，因此要在 clip 之后、border 之前；
 * 3. **折射环与内阴影带属于"玻璃的厚度"，必须在内容之下**——所以用 `drawBehind` 而不是
 *    `drawWithContent`。用后者会把边缘渐变画到文字上面（1dp 时看不出，3dp 的内阴影会糊住行首）；
 * 4. 亮线与高光属于玻璃表面，画在面色之上（现有的 `topHighlight` / `bottomShade` 是
 *    `drawWithContent`，压在最外 1dp，那一带本来就没有内容）；
 * 5. 内容在最里层，靠 [contentPadding] 与边缘拉开距离，否则文字会压住亮线。
 *
 * #### 档位
 *
 * 走真模糊 / 真折射的条件不再写死门槛，而是查 [GlassTierSpec]：
 * 档 1 起有真模糊（静态磨砂），档 2 起有真折射，档 3 起带色散。
 * 每一档的折射量 / 折射带 / 模糊半径 / 面透明度都按档连续——
 * 用户拖滑块时看到的是"玻璃逐渐变淡"，不是"玻璃突然没了"。
 *
 * @param press 按下进度 0..1（**不是** [glow]）：驱动"去霜 + 全套光学件升满"。
 *   与 [glow] 的区别：`glow` 是"变亮"通道（底栏高光随滚动也用它），
 *   `press` 是液态材质的相变（面变透、折射变强、环变亮、内阴影加深）。两者可同时存在，互不覆盖。
 *
 *   **它是函数而不是数值**：按下进度在拖动时每帧都在变，
 *   写成普通入参就意味着整块玻璃每帧重组一次（组合期读）。
 *   改成函数后所有使用点都落在**绘制期**，拖动期间零重组。
 * @param rimWidth 折射环宽度；null 取材质档算出的值（档 4 为 2dp）。
 *   返回键这类小圆钮要传 1.5dp——同一档位下它比底栏窄一档。
 * @param refractionAmount 折射量（**像素**）；null 取默认 18dp。
 *   必须是 dp 量级的小数值——传 0.25 这种"比例"会让折射彻底消失。
 * @param layerBlock 绘制期变换（缩放 / 位移）钩子：在**绘制**阶段生效，不触发重组。
 *   底栏的"按下即放大镜"用它把背后的内容放大。
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.card),
    variant: GlassVariant = GlassVariant.Glass,
    tint: Color = Color.Unspecified,
    shadow: Dp = 20.dp,
    /**
     * 按下辉光 0..1：顶高光 ×(1+0.6g)、亮线 ×(1+0.3g)。
     *
     * 玻璃面上的按压不能用 M3 的涟漪——涟漪是实心色块，玻璃是半透明光学件，两种材质语言打架
     * （返回键原先就是系统 ripple，在磨砂面上显脏）。改成"光学件变亮"才对得上材质。
     * 浅色主题的高光基线已经 90%，乘出来会撞到 1.0 上限，所以视觉增量在深色主题更明显——
     * 这是刻意接受的：浅色下亮度本就没有多少余量。
     */
    glow: Float = 0f,
    /** 按下进度 0..1。**函数形式**：绘制期才求值，拖动时不触发重组。 */
    press: () -> Float = { 0f },
    rimWidth: Dp? = null,
    innerShadeWidth: Dp? = null,
    /**
     * 真折射的折射高度（lens 的 refractionHeight）：null 取默认 24dp。
     * 返回键这类小圆钮按 §23.15 传 16dp——面小，24dp 的折射带会吃掉近一半面积。
     */
    refractionHeight: Dp? = null,
    /**
     * 真折射的折射量（lens 的 refractionAmount，单位**像素**）；null 取默认 18dp。
     *
     * 这是整套玻璃里最容易被写错的一个参数：着色器把它当作采样坐标的位移量，
     * 0.25 这样的"比例"等于没有折射。
     */
    refractionAmount: Dp? = null,
    /** 真折射模糊半径：null 取默认 18dp；返回键传 12dp。 */
    refractionBlur: Dp? = null,
    /**
     * 真折射背景源（`rememberLayerBackdrop()`，由 [com.xingsen.rainmusic.ui.AppScaffold] 采集整页内容）。
     *
     * 给了它**并且**当前材质档开了模糊/折射时，这块玻璃改走 `vibrancy()` + `blur()` + `lens()`：
     * 背景先提饱和度、再模糊、最后折射，面随之变透（面 alpha 按档折算），
     * 边缘光随背后内容变化——这是"真折射"与现有实心磨砂的分水岭（§18.11 判据）。
     *
     * 分档降级（`GlassTierSpec` 是唯一真相来源）：
     * - 档 4：blur + vibrancy + lens（真折射 + 色散）
     * - 档 3：blur + vibrancy + lens（真折射，无色散）
     * - 档 2：blur + vibrancy + lens（弱折射，无色散）
     * - 档 1：blur + vibrancy（静态磨砂，无折射）
     * - 档 0 / 没有采样源 / API < 31：**分层降级**（半透面 + 斜射高光 + 颗粒 + 边缘光学件）
     *
     * 任一条件不满足就当 null 处理；**没有运行时回调**，
     * `isRuntimeShaderSupported()` 在绘制期每次现查。
     */
    backdrop: LayerBackdrop? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    /**
     * 强制走**深色玻璃**token 的混合系数 0..1。
     *
     * 播放页的底色是"模糊封面 + 压暗遮罩"，整体是暗的；底栏胶囊浮在上面，
     * 而浅色主题下的玻璃面是"几乎不透光的白"——白面 + 白图标会互相抵消，
     * 图标彻底看不见。播放页是独立语境，那一处必须换成暗面。
     *
     * **为什么是系数而不是布尔**：切页时胶囊面若整块硬换（暗 ⇄ 亮），
     * 而图标颜色在淡，两件事对不上——面在跳、字在淡，看着像两段动画错开。
     * 用同一个系数插值整套餐具 token（面色 / 亮线 / 高光 / 折射环 / 内阴影 / 投影），
     * 面与字才是一起淡过去的。
     *
     * 深色 token 同样按材质档缩放（[DarkGlass.atTier]），光学件强度与主题下保持一致。
     */
    darkMix: Float = 0f,
    /**
     * 绘制期的图层变换：底栏"按下即放大镜"用它把背后的内容放大。
     *
     * 放在**绘制**阶段而不是组合阶段，是为了不改重组：拖动时每帧的缩放值都在变，
     * 走重组会让整条底栏每帧重组一次。
     */
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val materialLevel = LocalMaterialLevel.current
    val tier = materialLevel.tier.toFloat()
    // 档位 → 渲染参数的**唯一**映射（纯函数，可单测）
    val spec: GlassTierSpec = remember(materialLevel) { GlassTierSpec.of(materialLevel.tier) }
    val glass = if (darkMix <= 0f) {
        LocalGlass.current
    } else {
        val dark = remember(tier) { DarkGlass.atTier(tier) }
        LocalGlass.current.lerpTo(dark, darkMix)
    }
    // Composable 读取必须在 Modifier 链之外算好：Modifier.then 的参数不是 @Composable 上下文
    val tintLayer = if (variant == GlassVariant.Tinted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        Color.Transparent
    }
    // §18.9 撤销：不再随封面变色。面色 = Solid 且显式给了 tint 时用 tint（调用方自定的卡片色），
    // 否则一律取主题 token
    val faceBase = if (variant == GlassVariant.Solid) {
        tint.takeIf { it != Color.Unspecified } ?: glass.face
    } else {
        glass.face
    }
    val line = if (variant == GlassVariant.Solid) DividerColor else glass.line

    // 材质档 0 的纯色板：亮线宽 0、高光 alpha 0、投影系数 0。
    // 三条都要真的"什么都不画"，否则档 0 与档 1 看不出区别，用户会以为开关坏了。
    val lineWidth = if (variant == GlassVariant.Solid) 1.dp else glass.lineWidth
    val lineColor = if (line.alpha > 0f) {
        line.copy(alpha = (line.alpha * (1f + 0.3f * glow)).coerceAtMost(1f))
    } else {
        line
    }
    val highlightColor = if (glass.highlight.alpha > 0f) {
        glass.highlight.copy(alpha = (glass.highlight.alpha * (1f + 0.6f * glow)).coerceAtMost(1f))
    } else {
        glass.highlight
    }

    // 液态附加件只给"真玻璃"：Solid 是实心板，加环会变成描边卡片，语义不对
    val liquidOn = variant == GlassVariant.Glass

    // ── 真折射通道 ─────────────────────────────────────────────────────
    // **门槛不再写死**：档位语义由 [GlassTierSpec] 给（档 1 模糊 / 档 2 折射 / 档 3 色散）。
    // 上一版写死 `tier >= 3`，于是档 2 落进"有面有亮线有投影、却没折射"的语义空洞。
    val blurOn = backdrop != null && liquidOn &&
        spec.blurEnabled &&
        isRenderEffectSupported()
    // lens 需要 AGSL（API 33+）；库在不支持时是静默 no-op，不会崩
    val lensOn = blurOn && spec.refractionEnabled &&
        isRuntimeShaderSupported() && shape.supportsLens()
    val refractBackdrop = if (blurOn) backdrop else null

    // 面 alpha 折算：有真模糊/折射时面要"透"（背后已经有糊过的内容）；
    // 没有真模糊时反而要**更实**一点，但也不能实成一块白卡片（见下面的分层降级）。
    val faceScale = when {
        variant == GlassVariant.Solid -> 1f
        blurOn -> spec.faceScale
        else -> spec.fallbackFaceScale
    }
    val faceTop = faceBase
    val faceBottom = glass.faceDeep

    val density = LocalDensity.current
    // 折射 / 模糊的基准值（像素）。档位系数在绘制期乘上去。
    val amountBasePx = with(density) { (refractionAmount ?: RefractionAmountDp).toPx() }
    val heightBasePx = with(density) { (refractionHeight ?: RefractionHeightDp).toPx() }
    val blurBasePx = with(density) { (refractionBlur ?: BlurRadiusDp).toPx() }

    /**
     * 绘制期的折射量：静止 = 基准 × 档位系数，按下再放大 1.6 倍
     * （"被按住"读感来自背景弯得更狠）。
     */
    val amountPxNow: () -> Float = {
        amountBasePx * spec.refractionAmountFactor *
            (1f + RefractionAmountPressBoost * press())
    }
    val heightPxNow: Float = heightBasePx * spec.refractionHeightFactor
    val blurPxNow: Float = blurBasePx * spec.blurRadiusFactor

    /**
     * 画"面"。**绘制期才求 press**：按下去霜是材质相变的一部分，
     * 每帧变一次的东西不能进组合期。
     */
    val drawFace: DrawScope.() -> Unit = {
        val p = press()
        // 按下"去霜"：面只减 6pp。没有真模糊时透出来的是**清晰背景**而不是模糊背景，
        // 减多了不是"清透"而是"透字"。
        val frost = 1f - 0.06f * p
        val top = faceTop.copy(alpha = faceTop.alpha * faceScale * frost)
        val bottom = faceBottom.copy(alpha = faceBottom.alpha * faceScale * frost)
        drawRect(brush = Brush.verticalGradient(listOf(top, bottom)))
    }

    val base = modifier
        // ambient 比 spot 淡一半：环境光从四周来、方向光只在上方，两者同值会显得"发肿"
        //
        // 投影浓度也乘 shadowScale，而不是只乘 elevation：浅色主题里"面"几乎全白，
        // 亮线与高光都压在白面上看不出，**投影深度是唯一还能一眼分辨材质档的地方**。
        // 只改 elevation 时档 1 与档 4 的差别要盯两秒才分得出，浓度一起降就一眼能看出"这块浮得浅"。
        .shadow(
            elevation = shadow * glass.shadowScale,
            shape = shape,
            clip = false,
            ambientColor = glass.shadow.copy(alpha = glass.shadow.alpha * 0.5f * glass.shadowScale),
            spotColor = glass.shadow.copy(alpha = glass.shadow.alpha * glass.shadowScale)
        )
        .clip(shape)
        // 真折射：先提饱和度再模糊最后折射，画在面之下（drawBackdrop 内部自己会 clip + offscreen）
        .then(
            if (refractBackdrop != null) {
                Modifier.drawBackdrop(
                    backdrop = refractBackdrop,
                    shape = { shape },
                    // effects 是第 3 个参数且无默认值，必须显式命名传入（放尾 lambda
                    // 会映射到 onDrawFront，编译器报 "No value passed for parameter 'effects'"）
                    effects = {
                    // ① **必须先给 padding**（给折射留出"向外采样"的余量）。
                    //
                    // 库的机制：折射把采样点往形状**外**推（最多推 amount 像素），
                    // 而录制的图层默认只有形状那么大 —— 于是边缘那一圈采到的是**空白**，
                    // 看上去就是"边缘没有掰弯"，只剩一圈发灰的边。
                    //
                    // 更绕的是：库里的 `blur()` 会把 padding 抬到模糊半径，
                    // 而 `lens()` 又会把 padding **减去折射带宽度**。
                    // 所以必须在这里显式给足：
                    //   padding = 折射量 + 折射带宽度 → lens() 减掉折射带宽度后 = 折射量，
                    //   正好够它往外采那么多像素。
                    if (lensOn) {
                        padding = amountPxNow() + heightPxNow
                    }
                    // ② 饱和度提升：iOS 液态玻璃的"通透感"大半来自这一层。
                    vibrancy()
                    // ③ 先模糊（API 31+）再折射（API 33+）；折射吃的是模糊后的内容。
                    blur(blurPxNow)
                    // ④ 折射：量纲是**像素**。按下时折射量放大（背景弯得更狠）。
                    if (lensOn) {
                        lens(
                            refractionHeight = heightPxNow,
                            refractionAmount = amountPxNow(),
                            depthEffect = true,
                            chromaticAberration = spec.chromaticAberration
                        )
                    }
                    },
                    // 镜面高光：库自带的 SDF 高光，随形状边缘变化，比手绘描边更像玻璃。
                    // 只在真折射路径启用——降级路径没有真光学件可依附，手绘描边仍然保留。
                    highlight = if (lensOn) {
                        {
                            Highlight.Default.copy(
                                alpha = (LibraryHighlightAlpha * (1f + 0.5f * press())).coerceAtMost(1f)
                            )
                        }
                    } else {
                        null
                    },
                    // 投影仍用 Modifier.shadow（它的 elevation 与主题 token 联动），这里只关掉库的
                    shadow = null,
                    // 内阴影：玻璃的"厚度"。此前是手绘描边，真折射路径下交给库。
                    innerShadow = if (lensOn) {
                        {
                            InnerShadow(
                                radius = LibraryInnerShadowRadius,
                                alpha = (LibraryInnerShadowAlpha * (1f + 0.8f * press())).coerceAtMost(1f)
                            )
                        }
                    } else {
                        null
                    },
                    // 绘制期变换（放大镜等）
                    layerBlock = layerBlock,
                    // 面色画在折射内容之上、镜面高光之下：库的高光是"画完内容再叠上去"的，
                    // 面色若走 Modifier.background 就会把高光盖掉，所以这里改走 onDrawSurface。
                    // （这一段整体只在 refractBackdrop != null 的分支里，所以恒为真）
                    onDrawSurface = { drawFace() }
                )
            } else {
                Modifier
            }
        )
        // 没有真折射时，面走普通背景；有真折射时面已经在 onDrawSurface 里画过了。
        // 面用 drawBehind 而不是 background：background 的画刷在**组合期**就固定了，
        // 按下去霜就传不到绘制期。
        .then(
            if (refractBackdrop == null) {
                Modifier.drawBehind { drawFace() }
            } else {
                Modifier
            }
        )
        // ── 降级路径的"层次"（API 24–30 或没有采样源）───────────────────
        // 没有 RenderEffect 就拿不到真模糊，背后是**清晰**的内容。
        // 面若还压到 0.98，用户看到的就是一块白卡片（审计点名的缺陷 3）。
        // 这里补三层，让它读起来是"有厚度的磨砂板"而不是"白色矩形"：
        //   ① 左上斜射高光（体积感）
        //   ② 细颗粒（磨砂的颗粒感）
        //   ③ 边缘光学件（折射环 + 内阴影，下面统一画）
        .then(
            if (!blurOn && liquidOn) {
                Modifier
                    .drawBehind {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.16f),
                                    Color.White.copy(alpha = 0.05f),
                                    Color.Transparent
                                ),
                                center = Offset(0f, 0f),
                                radius = size.minDimension * 1.6f
                            )
                        )
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.04f)
                                )
                            )
                        )
                    }
                    .then(Modifier.grainOverlay())
            } else {
                Modifier
            }
        )
        // 折射环 + 内阴影带 + 按下焦散画在内容之下（drawBehind），否则会糊住行首文字
        .then(
            Modifier.drawBehind {
                val p = press()
                // 光学件从 0.85 份升到 1.00 份：0.85 的倒数是 1.176，boost 在 press=1 时正好抵消静止态的折扣
                val boost = 1f + 0.176f * p
                // 用 outline → Path 再 drawPath，而不是 drawOutline：
                // 后者在 ui-graphics 里没有 DrawScope 扩展（编译期找不到），
                // 而 `drawPath` 是 DrawScope 的成员，任何形状都吃
                val path = shape.createOutline(size, layoutDirection, this).toPath()
                // 真折射路径下，边缘光学交给**库**（SDF 镜面高光 + 内阴影）；
                // 项目手绘的折射环与它职责重叠，两条同时画会变成"双层亮线"。
                val rimA = if (liquidOn && !lensOn) (glass.rimAlpha * boost).coerceIn(0f, 1f) else 0f
                val rimW = if (liquidOn && !lensOn) (rimWidth ?: glass.rimWidth) else 0.dp
                val innerA = if (liquidOn && !lensOn) (glass.innerShadeAlpha * boost).coerceIn(0f, 1f) else 0f
                val innerW = if (liquidOn && !lensOn) (innerShadeWidth ?: glass.innerShadeWidth) else 0.dp
                // 内阴影带：从边缘往里压一道暗，避免边缘过曝。
                // 宽度给两倍是因为 Stroke 以路径为中心向两侧各画一半，外侧那一半会被 clip 裁掉。
                if (innerA > 0f && innerW > 0.dp) {
                    drawPath(
                        path = path,
                        // §18.10：内阴影颜色随主题 token（深色下不是纯黑）
                        color = glass.innerShadeColor.copy(alpha = glass.innerShadeColor.alpha * innerA * 0.55f),
                        style = Stroke(width = innerW.toPx() * 2f)
                    )
                }
                // 折射环：上缘亮、下缘只留 45%——光从上方来。
                // 这条方向性是"一块玻璃"与"一圈描边"的分水岭。
                if (rimA > 0f && rimW > 0.dp) {
                    // 环颜色随主题 token；token 自身的 alpha 表达"颜色浓度"，
                    // 与 rimA（rimAlpha × boost 的动程）相乘才是最终浓度
                    val rim = glass.rimColor
                    drawPath(
                        path = path,
                        brush = Brush.verticalGradient(
                            0f to rim.copy(alpha = rim.alpha * rimA),
                            0.35f to rim.copy(alpha = rim.alpha * rimA * 0.55f),
                            1f to rim.copy(alpha = rim.alpha * rimA * 0.45f)
                        ),
                        style = Stroke(width = rimW.toPx() * 2f)
                    )
                }
                // ── 按下焦散（弧光）──────────────────────────────────────
                // 光穿过玻璃厚度后聚在下缘的那道亮弧。它是液态玻璃最有辨识度的细节，
                // 也是本项目里最后一个"定义了却从不绘制"的 token（`GlassColors.causticAlpha`）。
                // 只在按下时出现，且**下缘最亮**——与折射环的"上缘最亮"正好相反，
                // 两条同时在才读得出"光从上面来、被玻璃折到了下面"。
                val caustic = glass.causticAlpha * spec.causticFactor
                if (caustic > 0f && p > 0f) {
                    val arc = (caustic * p * boost).coerceIn(0f, 1f)
                    drawPath(
                        path = path,
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            0.86f to Color.White.copy(alpha = arc),
                            1f to Color.White.copy(alpha = arc * 0.55f)
                        ),
                        style = Stroke(width = (rimW.takeIf { it > 0.dp } ?: glass.rimWidth).toPx() * 3f)
                    )
                }
            }
        )

    Box(
        modifier = base
            .then(if (tintLayer != Color.Transparent) Modifier.background(tintLayer) else Modifier)
            .then(if (lineWidth > 0.dp && lineColor.alpha > 0f) Modifier.border(lineWidth, lineColor, shape) else Modifier)
            // 顶部高光 / 底部暗线属于"玻璃的厚度"：真折射路径下由库的高光 + 内阴影接管，
            // 再叠一层手绘的会糊成一条白边（上面已经有 1dp 亮线了）。
            .then(if (highlightColor.alpha > 0f && !lensOn) Modifier.topHighlight(highlightColor) else Modifier)
            // 底边暗线属于"玻璃的厚度"，档 0 的纯色板不该有
            .then(if (lineWidth > 0.dp && !lensOn) Modifier.bottomShade() else Modifier)
            .padding(contentPadding),
        content = content
    )
}

/**
 * 细颗粒层：**没有真模糊时**用来把"实心白面"变成"磨砂面"。
 *
 * 真模糊（API 31+）背后本来就是糊的，颗粒是多余的噪点；
 * 但 API 24–30 上背后是清晰内容，面又必须压住文字，
 * 中间这一层噪声就是"这是磨砂玻璃"的最直接信号。
 *
 * 图案是**固定种子的伪随机**（每次启动都一样）：玻璃的磨砂纹理不该在每次
 * 重组 / 重绘时都换一副面孔，那会让面板看起来在"闪"。
 */
private fun Modifier.grainOverlay(): Modifier = drawBehind {
    val shader = grainShader()
    drawRect(brush = ShaderBrush(shader), alpha = 0.55f)
}

/** 48×48 的磨砂噪声贴图，重复铺满。只生成一次。 */
private val GrainShader: Shader by lazy {
    val size = 48
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    // 固定种子：噪声图案必须在所有帧、所有设备上一致
    val rnd = java.util.Random(0x5EEDL)
    for (x in 0 until size) {
        for (y in 0 until size) {
            // alpha 0..44：足够看出颗粒，又不至于把面弄脏
            val a = rnd.nextInt(45)
            // **明暗各一半**：磨砂玻璃的颗粒是"一半吃光、一半散光"，
            // 只用白色噪点画在白色玻璃面上等于什么都没画（浅色主题里尤其如此）。
            val color = if (rnd.nextBoolean()) {
                android.graphics.Color.argb(a, 255, 255, 255)
            } else {
                android.graphics.Color.argb(a, 70, 72, 88)
            }
            bmp.setPixel(x, y, color)
        }
    }
    ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated)
}

private fun grainShader(): Shader = GrainShader

/**
 * 这个形状能不能走真折射。
 *
 * 库的 `lens()` 只认圆角矩形系（[CornerBasedShape] / [RoundedRectangularShape]），
 * 遇到别的形状会**直接抛异常**。玻璃面板的形状由调用方给，
 * 所以这里先判一次，不支持的形状安静地退回"只有模糊没有折射"。
 */
private fun Shape.supportsLens(): Boolean =
    this is CornerBasedShape || this is RoundedRectangularShape

/**
 * 底部 1dp 暗线：等价于 CSS 的 `inset 0 -1px 0 rgba(0,0,0,.06)`。
 *
 * 玻璃的"厚"是上亮下暗成对出现的——只有顶部高光时，下边缘会显得像是切开的纸。
 */
private fun Modifier.bottomShade(): Modifier = drawWithContent {
    drawContent()
    val h = 1.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color(0x10000000)),
            startY = size.height - h,
            endY = size.height
        ),
        topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - h),
        size = GeometrySize(size.width, h)
    )
}

/**
 * 顶部 1dp 高光：等价于 CSS 的 `inset 0 1px 0 rgba(255,255,255,.9)`。
 *
 * 用 1dp 垂直渐变而不是纯色线：渐变让亮线自然消失在两侧圆角里，
 * 纯色线在圆角处会断出一个突兀的直角色块。
 */
private fun Modifier.topHighlight(color: Color): Modifier = drawWithContent {
    drawContent()
    val h = 1.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(color, Color.Transparent),
            startY = 0f,
            endY = h
        ),
        size = GeometrySize(size.width, h)
    )
}

/**
 * [Outline] → [Path]：`drawPath` 只吃 Path，而形状是任意的（胶囊 / 圆 / 圆角矩形 / 自定义）。
 *
 * 三种 Outline 分支都要覆盖：漏掉 Generic 的话，任何自绘 Shape 会静默没有折射环。
 */
private fun Outline.toPath(): Path = Path().apply {
    when (this@toPath) {
        is Outline.Rectangle -> addRect(rect)
        is Outline.Rounded -> addRoundRect(roundRect)
        is Outline.Generic -> addPath(path)
    }
}
