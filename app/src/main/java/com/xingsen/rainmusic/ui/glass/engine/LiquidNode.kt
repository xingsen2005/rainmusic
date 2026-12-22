// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package com.xingsen.rainmusic.ui.glass.engine

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import com.xingsen.rainmusic.ui.common.agsl.agslSharedOrRaw
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import com.kyant.backdrop.Backdrop
import kotlin.math.ceil
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.xingsen.rainmusic.ui.glass.BackdropBandState
import com.xingsen.rainmusic.ui.glass.GlassRenderFlags
import com.xingsen.rainmusic.ui.glass.GlassMotion
import com.xingsen.rainmusic.ui.glass.GlassScroll
import com.xingsen.rainmusic.ui.glass.motionKey
import com.xingsen.rainmusic.ui.glass.GlassStyle


/** 自研玻璃引擎 4 个 program 的缓存 key（`AgslWarmup` 用同一组 key 预热） */
internal const val LiquidClampKey = "liquid-clamp"
internal const val LiquidDownKey = "liquid-down"
internal const val LiquidFaceKey = "liquid-face"
internal const val LiquidFinishKey = "liquid-finish"

/** 一块玻璃的外观：样式、深浅（主题给的基准，自适应可能翻过去）、染色、要不要自适应 */
internal data class LiquidLook(val style: GlassStyle, val dark: Boolean, val tint: Color?, val adaptive: Boolean)

/**
 * 玻璃组里的一块（pt，以节点左上角为原点）：中心 [cx] [cy]、半宽半高（已乘按压形变）、圆角 [r]、
 * 和前面已经并起来的形状做光滑并集的半径 [k]；[w0] [h0] 是没按压时的宽高（配方按最小短边取）
 */
internal class LiquidShape(
    val cx: Float,
    val cy: Float,
    val hw: Float,
    val hh: Float,
    val r: Float,
    val k: Float,
    val w0: Float,
    val h0: Float,
)

/** 按压叠加层（pt）：矩阵层不透明度 [b]、光晕不透明度 [g]、光晕中心、sigma */
internal class LiquidPressFrame(val b: Float, val g: Float, val x: Float, val y: Float, val sigma: Float)

/**
 * 一帧的输入。[hold]（pt，以节点左上角为原点）是这块玻璃接下来会扫过的整个范围（菜单开合：按钮、面板、过冲、橡皮筋的并集）：
 * 给了就按它取样，形状在里面变来变去时取样和金字塔原样留用，只重跑面色和收尾（FlClash 的 hold 做法）
 */
internal class LiquidFrame(
    val look: LiquidLook,
    val shapes: List<LiquidShape>,
    val press: LiquidPressFrame?,
    val alpha: Float,
    val shadow: Float,
    val hold: Rect? = null,
    /** 选配方用的短边（pt）；null = 组里最小那块的短边。会变形的玻璃（菜单从按钮长出来）按变形后的尺寸给，途中不跳配方 */
    val recipeSide: Float? = null,
    /** 厚实玻璃的厚度（0 = 标准，1 = 厚实），见 [liquidRecipe] */
    val recipeThick: Float = 1f,
)

/** 面色区每 pt 的像素：贴边以外是低频的，按 2 倍算（3 倍屏上像素数约降到一半），贴边细节在全分辨率的收尾里画 */
private const val FaceResolution = 2f

/**
 * 运动档（[GlassMotion] / [GlassScroll] / 按压）：取样每 pt 的 texel、面色每 pt 的像素、收尾层的像素
 * 都减半，金字塔少一级。收尾层原先恒为全分辨率，占低档总量的约 79%，这里一并纳入后
 * 离屏像素约降到 1/4（取样 1/4 + 金字塔 1/4 + 面色 1/4 + 收尾 1/4）。
 */
private const val MotionBackScale = 0.25f

/** 低档时收尾层相对全分辨率的像素比例（0.5 = 折半） */
private const val MotionFinishScale = 0.5f

private const val MotionFaceResolution = 1f

/**
 * 一块（一组）液态玻璃，Android 13+。渲染节点：
 * 1. 取样：背后的内容按每 pt [backScale] 个 texel 录进第 0 级（CABackdropLayer.scale = 0.5 的做法），范围是玻璃外扩取样半径；
 * 2. 金字塔：第 1..N 级各录上一级缩小一半，挂 13 点下采样（N 按配方里最粗那路模糊取，clear 一般只要 1 级）；
 * 3. 面色：读 [面色区 | 0..N 级]，挂 [LIQUID_FACE_AGSL]；
 * 4. 收尾：比玻璃大一圈（投影、环形阴影），读 [收尾区 | 面色 | 第 0 级]，挂 [LIQUID_FINISH_AGSL]。
 * 输入没变时效果对象原样复用。[look] 自适应时每 250ms 读一次最小那级算背后亮度，翻转时回调 [onAdapt]
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun Modifier.liquidNode(
    page: Backdrop,
    face: Backdrop,
    frame: (Size, Float) -> LiquidFrame,
    onAdapt: (Boolean?) -> Unit,
    band: BackdropBandState? = null,
): Modifier = this then LiquidElement(page, face, frame, onAdapt, band)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private data class LiquidElement(
    val page: Backdrop,
    val face: Backdrop,
    val frame: (Size, Float) -> LiquidFrame,
    val onAdapt: (Boolean?) -> Unit,
    val band: BackdropBandState? = null,
) : ModifierNodeElement<LiquidGlassNode>() {
    override fun create(): LiquidGlassNode = LiquidGlassNode(page, face, frame, onAdapt, band)

    override fun update(node: LiquidGlassNode) {
        // 输入逐项比较：相等就不动节点，也不 invalidateDraw()。
        // 以前无条件 invalidateDraw()，而 GlassBody 的 frame lambda 每次重组都新建实例，
        // 任何无关状态变化都会让整条离屏链重录一遍（sample / 金字塔 / 面色 / 收尾）。
        val same = node.page == page && node.face == face && node.frame == frame && node.onAdapt == onAdapt && node.band == band
        if (same) return
        node.page = page
        node.face = face
        node.frame = frame
        node.onAdapt = onAdapt
        node.band = band
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "liquidGlass"
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LiquidGlassNode(
    var page: Backdrop,
    var face: Backdrop,
    var frame: (Size, Float) -> LiquidFrame,
    var onAdapt: (Boolean?) -> Unit,
    var band: BackdropBandState? = null,
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var canvas: GraphicsLayer? = null
    // 链路级别的离屏槽位按需增长：LiquidMaxLod 是上限（9 级），但单个玻璃节点真实需要的级数
    // 由配方决定（底栏这类短边 ~50dp 的块只要 2~3 级）。以前一上来就常驻 10 个槽位 × 4 张表，
    // 每个节点白白多 40 个引用槽。现在从 0 级开始，需要第 i 级时扩到 i+1，detach 时整体清空。
    private var levels = arrayOfNulls<GraphicsLayer>(1)
    private var downShaders = arrayOfNulls<RuntimeShader>(1)
    private var downEffects = arrayOfNulls<RenderEffect>(1)
    private var downSizes = arrayOfNulls<IntSize>(1)

    /** 保证槽位数组长度 ≥ need；不够就翻倍扩容（上限 LiquidMaxLod+1） */
    private fun ensureLodSlots(need: Int) {
        val cur = levels.size
        if (cur > need) return
        var n = cur
        while (n <= need) n = minOf(n * 2, LiquidMaxLod + 1)
        levels = levels.copyOf(n)
        downShaders = downShaders.copyOf(n)
        downEffects = downEffects.copyOf(n)
        downSizes = downSizes.copyOf(n)
    }
    private var clampShader: RuntimeShader? = null
    private val clampKey = FrameKey()
    private var faceLayer: GraphicsLayer? = null
    private var finishLayer: GraphicsLayer? = null
    private var faceShader: RuntimeShader? = null
    private var finishShader: RuntimeShader? = null
    private val faceKey = FrameKey()
    private var faceEffect: RenderEffect? = null
    private val finishKey = FrameKey()
    private var finishEffect: RenderEffect? = null
    private var position: Offset? = null

    // 配方缓存：配方由 (样式, 深浅, 短边, 厚度) 唯一决定，这四个入参不变就复用同一个实例。
    // 它每帧都要用（4 处 key 比较 + 两个着色器的 uniform），实测每帧省 1 个对象 + 3 个 FloatArray
    private var recipeCache: LiquidRecipe? = null
    private var recipeStyle: GlassStyle? = null
    private var recipeDark = false
    private var recipeSide = Float.NaN
    private var recipeThick = Float.NaN

    // 帧 key（零分配，见 [FrameKey]）：贴图 / 夹紧 / 面色 / 收尾各一份，形状字段共用 [shapeScratch]
    private val sKey = FrameKey()
    private val shapeScratch = FloatArray(LiquidMaxElements * 6)

    // 按扫过范围（LiquidFrame.hold）录好的取样和金字塔：范围、分辨率、相对来源的位置都没变就不重录。
    // 不重录时这几个图层的显示列表不变，HWUI 留着它们的离屏纹理；来源自己的内容变了照样顺着引用更新
    private var holdKey: List<Any?>? = null
    private var holdLod = 0
    /** T-RND-01：上一帧底端窗口 key（窗口变了取样要重算） */
    private var lastBandKey: List<Any?>? = null

    // 刚体运动判定：上一帧玻璃相对各份来源的位置（见 motionKey）；一样就不重录
    private var relKey: List<Any>? = null
    private val relScratch = ArrayList<Any>(4)

    // 整块在窗口外、这次没画：移动时要按窗口位置重新判断
    private var culled = false

    // 这一帧按运动档画了，运动结束时 GlassMotion 回调它按全分辨率重画
    private var lowered = false
    private val refresh: () -> Unit = {
        lowered = false
        relKey = null
        if (isAttached) invalidateDraw()
    }

    // 按压运动档：按压结束时按全分辨率重画
    private var pressMarked = false
    private val onPressEnd: () -> Unit = {
        pressMarked = false
        if (isAttached) invalidateDraw()
    }

    // 原"运动快照"（静止拍成位图、转场贴图）已移除：它需要 GlassMotion.begin() 才会被消费，
    // 而本项目没有调用 GlassMotionWhile → 拍好的位图（~3.3MB）永不被用且每次重绘都重启协程。
    // 转场降档改由 onMotionBegin 直接走运动档 + 结束 refresh 全分辨率重画
    private var watching = false

    // 列表滚动的开始 / 停下：换一次分辨率（clear 玻璃不降，不用重画）
    private var lastClear = false
    private val onScrollChange: () -> Unit = {
        if (isAttached && !lastClear && !culled) invalidateDraw()
    }
    private val onMotionBegin: () -> Unit = {
        // 转场期间：让这块玻璃按运动档重画，转场结束 refresh 按全分辨率重画
        if (isAttached && !lowered && !culled) {
            lowered = true
            GlassMotion.markLowered(refresh)
            invalidateDraw()
        }
    }

    // 自适应
    private var adaptJob: Job? = null
    private var adaptDark: Boolean? = null
    private var smoothed: Float? = null
    private var sampler: LiquidLumaSampler? = null
    private var lumaOuter: android.graphics.Rect? = null
    private var lumaInner: android.graphics.Rect? = null
    private var baseDark = false

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!page.isCoordinatesDependent && !face.isCoordinatesDependent) return
        val next = coordinates.positionInWindow()
        if (next == position) return
        position = next
        // 刚体运动：玻璃和它取样的来源在同一个移动的页里（侧推、缩放），相对位置没变，画出来一模一样。
        // 不重录：外面那层的页面缓存（离屏纹理）保持有效，这块玻璃的几个离屏 pass 一个都不用重跑
        if (!culled) {
            relScratch.clear()
            if (page.motionKey(coordinates, relScratch) && face.motionKey(coordinates, relScratch)) {
                val prev = relKey
                if (prev != null && prev == relScratch) return
                // 运动中冻结取样：转场期间玻璃相对背景在动（侧推时收起的底栏、一镜到底里被缩放代画的栏），
                // 不重新取样，上一帧的玻璃纹理跟着图层走；这段时间栏在快速滑走 / 被压暗盖住，取样旧一点看不出来。
                // 转场一结束按真实背景重画（GlassMotion 回调 refresh）
                if (prev != null && GlassMotion.active) {
                    if (!lowered) {
                        lowered = true
                        GlassMotion.markLowered(refresh)
                    }
                    return
                }
                relKey = ArrayList(relScratch)
            } else {
                relKey = null
            }
        }
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (size.width < 1f || size.height < 1f) return
        val dens = density
        val f = frame(size, dens)
        // take() 落在 Collection 上会 toList()：每帧一个新 ArrayList。只有真的超长时才切片
        val allShapes = f.shapes
        val shapes =
            if (allShapes.size > LiquidMaxElements) allShapes.subList(0, LiquidMaxElements) else allShapes
        if (shapes.isEmpty()) return
        // 完全透明（转场共享栏里没用上的槽位、淡没了的玻璃）：一个 pass 都不跑
        if (f.alpha <= 0.002f) return
        val look = f.look
        syncAdaptive(look)
        val dark = adaptDark ?: look.dark
        val hMin = (f.recipeSide ?: shapes.minOf { min(it.w0, it.h0) }).coerceAtLeast(1f)
        val recipe = cachedRecipe(look.style, dark, hMin, f.recipeThick)
        val context = requireGraphicsContext()
        val coords = requireLayoutCoordinates()
        val d = Density(dens, fontScale)

        // 出屏剔除：整块（含投影）在窗口外时一个 pass 都不跑；移回来时 onGloballyPositioned 会按窗口位置补画
        if (face.isCoordinatesDependent) {
            val root = currentValueOf(LocalView).rootView
            val pos = coords.positionInWindow()
            position = pos
            val pad = recipe.reach * dens
            culled = root.width > 0 && root.height > 0 &&
                (
                    pos.x - pad >= root.width || pos.y - pad >= root.height ||
                        pos.x + size.width + pad <= 0f || pos.y + size.height + pad <= 0f
                    )
            if (culled) {
                relKey = null
                return
            }
            // 记下这次画的时候玻璃相对各份来源的位置，之后的刚体运动 / 冻结判断都和它比
            relScratch.clear()
            relKey = if (page.motionKey(coords, relScratch) && face.motionKey(coords, relScratch)) ArrayList(relScratch) else null
        }
        // 运动档：只有转场中真的要重画的这块降质（不读成快照依赖，静止的玻璃不会因为转场开始被拉来重录）；
        // clear 玻璃几乎不模糊，降了看得出，不降
        val moving = GlassMotion.active && !recipe.clear
        if (moving && !lowered) {
            lowered = true
            GlassMotion.markLowered(refresh)
        }
        // 列表在滚：背后内容每帧都变，整条离屏链每帧都要重跑，同样按运动档画；停下时 GlassScroll 回调重画
        lastClear = recipe.clear
        val scrollLow = GlassScroll.active && !recipe.clear
        // 按压形变中（LiquidPress）：同样按运动档画；按压结束由 GlassPress 回调重画
        val pressLow = GlassMotion.pressActive && !recipe.clear
        if (pressLow && !pressMarked) {
            pressMarked = true
            GlassMotion.markPressLowered(onPressEnd)
        }
        val low = moving || scrollLow || pressLow
        val faceRes = if (low) MotionFaceResolution else FaceResolution
        // 收尾层也纳入降档：低档时按 0.5 像素比渲染（观感一致，像素数 1/4）
        val finishPixelScale = if (low) MotionFinishScale else 1f

        // 形状的外包框（pt）
        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        for (s in shapes) {
            x0 = min(x0, s.cx - s.hw)
            y0 = min(y0, s.cy - s.hh)
            x1 = max(x1, s.cx + s.hw)
            y1 = max(y1, s.cy + s.hh)
        }
        // 光滑并集在两块相接处会鼓出外包框（最多半径的 1/4，水滴贴着托盘边时鼓在边外）：
        // 面色、收尾都按外包框录，不放大的话鼓出去那截没有面色，画成一道黑弧
        val bulge = shapes.maxOf { it.k } / 4f
        if (bulge > 0f) {
            x0 -= bulge
            y0 -= bulge
            x1 += bulge
            y1 += bulge
        }

        // 形状的 6 个字段写进复用缓冲：贴图 / 面色 / 收尾三处 key 都从这里取，
        // 不再各造一遍 `listOf(6 个 Float)`（原来 sKey 与 shapeKey 各算一次，Float 逐个装箱）
        val shapeCount = shapes.size
        for (k in 0 until shapeCount) {
            val s = shapes[k]
            val b = k * 6
            shapeScratch[b] = s.cx
            shapeScratch[b + 1] = s.cy
            shapeScratch[b + 2] = s.hw
            shapeScratch[b + 3] = s.hh
            shapeScratch[b + 4] = s.r
            shapeScratch[b + 5] = s.k
        }
        val shapeFloats = shapeCount * 6

        if (!watching) {
            GlassMotion.watch(onMotionBegin)
            GlassScroll.watch(onScrollChange)
            watching = true
        }
        val pr = f.press
        // 透明度、投影强度不进 key：转场里栏在淡出 / 投影跟着变，贴图按透明度比例画就行
        sKey.clear()
        sKey.obj(recipe)
        sKey.floats(shapeScratch, shapeFloats)
        // 染色按 Color 的原始位存：`Color` 是 value class，塞进 `Any?` 会装箱
        val tint = look.tint
        sKey.int(if (tint == null) 1 else 0)
        if (tint != null) sKey.long(tint.value.toLong())
        sKey.int(if (pr == null) 1 else 0)
        if (pr != null) {
            sKey.float(pr.b)
            sKey.float(pr.g)
            sKey.float(pr.x)
            sKey.float(pr.y)
            sKey.float(pr.sigma)
        }
        sKey.float(dens)

        // 1. 取样：第 0 级覆盖外包框外扩取样半径，按 2^N 对齐（每级正好减半）
        //    网页版整页都是背景，取样半径不设上限；这里只录到窗口边（纯色画布录到节点边），再往外由 LIQUID_CLAMP 重复边上像素
        val bs = dens * (if (low) MotionBackScale else 0.5f)
        val margin = recipe.sampleReach()
        val bounds = sourceBounds(dens)
        // 取样范围：形状的外包框；给了扫过范围就并上它（开合途中范围不变，取样不用重录）
        val hold = f.hold
        val hx0 = if (hold == null) x0 else min(x0, hold.left)
        val hy0 = if (hold == null) y0 else min(y0, hold.top)
        val hx1 = if (hold == null) x1 else max(x1, hold.right)
        val hy1 = if (hold == null) y1 else max(y1, hold.bottom)
        val originX = max(hx0 - margin, min(bounds.left, hx0))
        val originY = max(hy0 - margin, min(bounds.top, hy0))
        val endX = min(hx1 + margin, max(bounds.right, hx1))
        val endY = min(hy1 + margin, max(bounds.bottom, hy1))
        val validW = ceil((endX - originX) * bs)
        val validH = ceil((endY - originY) * bs)
        // 扫过范围里形状变小时配方要的级数可能变少：多留几级不碍事（着色器按半径取级、夹到 uMaxLod），不为这个重录
        val nextHoldKey: List<Any?>? = if (hold == null) {
            null
        } else {
            listOf(originX, originY, validW, validH, bs, relKey, position, if (face.isCoordinatesDependent) null else size)
        }
        // T-RND-01：底端窗口变了（底栏位置变化 / 窗口量好）取样范围跟着重算，不能沿用上一帧的取样
        val bandNow = band?.takeIf { GlassRenderFlags.backdropBandEnabled && it.narrow }
        val bandKey: List<Any?>? = if (bandNow == null) null else {
            listOf(bandNow.band, position, if (face.isCoordinatesDependent) null else size)
        }
        val keepSampling = (nextHoldKey != null || bandNow != null) && nextHoldKey == holdKey &&
            levels[0] != null && neededLod(recipe, bs) <= holdLod &&
            bandKey == lastBandKey
        val maxLod = if (keepSampling) holdLod else neededLod(recipe, bs)
        ensureLodSlots(maxLod)
        val align = 1 shl maxLod
        val bw = alignUp(validW.toInt(), align)
        val bh = alignUp(validH.toInt(), align)
        val l0 = levels[0] ?: context.createGraphicsLayer().also {
            it.clip = true
            levels[0] = it
        }
        if (!keepSampling) {
            val drawSource = sourceDrawer(face, d, coords, context)
            l0.record(d, layoutDirection, IntSize(bw, bh)) {
                scale(bs / dens, bs / dens, Offset.Zero) {
                    translate(-originX * dens, -originY * dens) { drawSource() }
                }
            }
            holdKey = nextHoldKey
            holdLod = maxLod
        }
        lastBandKey = bandKey
        clampKey.clear()
        clampKey.float(validW)
        clampKey.float(validH)
        clampKey.int(bw)
        clampKey.int(bh)
        if (!clampKey.sameAsPrevious()) {
            if (validW < bw || validH < bh) {
                val sh = clampShader ?: agslSharedOrRaw(LiquidClampKey, LIQUID_CLAMP_AGSL).also { clampShader = it }
                sh.setFloatUniform("uValid", 0f, 0f, validW, validH)
                l0.renderEffect = RenderEffect.createRuntimeShaderEffect(sh, "content").asComposeRenderEffect()
            } else {
                l0.renderEffect = null
            }
        }
        // 2. 金字塔
        for (i in 1..maxLod) {
            val sz = IntSize(bw shr i, bh shr i)
            val layer = levels[i] ?: context.createGraphicsLayer().also {
                it.clip = true
                levels[i] = it
            }
            val prev = levels[i - 1]!!
            if (!keepSampling) layer.record(d, layoutDirection, sz) { scale(0.5f, 0.5f, Offset.Zero) { drawLayer(prev) } }
            if (downSizes[i] != sz) {
                val sh = downShaders[i] ?: agslSharedOrRaw(LiquidDownKey, LIQUID_DOWN_AGSL).also { downShaders[i] = it }
                sh.setFloatUniform("uSize", sz.width.toFloat(), sz.height.toFloat())
                downEffects[i] = RenderEffect.createRuntimeShaderEffect(sh, "content")
                layer.renderEffect = downEffects[i]!!.asComposeRenderEffect()
                downSizes[i] = sz
            }
        }

        // 3. 面色
        val facePad = 1.5f
        val faceOriginX = x0 - facePad
        val faceOriginY = y0 - facePad
        val faceW = ceil((x1 - x0 + facePad * 2f) * faceRes).toInt()
        val faceH = ceil((y1 - y0 + facePad * 2f) * faceRes).toInt()
        var laneWidth = faceW
        for (i in 0..maxLod) laneWidth += (bw shr i) + 2
        val atlasSize = IntSize(laneWidth, max(faceH, bh))
        val fl = faceLayer ?: context.createGraphicsLayer().also {
            it.clip = true
            faceLayer = it
        }
        fl.record(d, layoutDirection, atlasSize) {
            var x = faceW.toFloat()
            for (i in 0..maxLod) {
                val layer = levels[i]!!
                translate(x, 0f) { drawLayer(layer) }
                x += (bw shr i) + 2
            }
        }
        val common = CommonUniforms(shapes, faceW.toFloat(), bw, bh, originX, originY, bs, maxLod, recipe.clear, x0, y0, x1, y1)
        faceKey.clear()
        faceKey.obj(recipe)
        faceKey.floats(shapeScratch, shapeFloats)
        faceKey.int(faceW)
        faceKey.int(faceH)
        faceKey.int(bw)
        faceKey.int(bh)
        faceKey.float(originX)
        faceKey.float(originY)
        faceKey.int(maxLod)
        faceKey.float(faceRes)
        if (!faceKey.sameAsPrevious()) {
            val sh = faceShader ?: agslSharedOrRaw(LiquidFaceKey, LIQUID_FACE_AGSL).also { faceShader = it }
            common.apply(sh)
            sh.faceUniforms(recipe, bs, faceRes, faceOriginX, faceOriginY, faceW.toFloat())
            faceEffect = RenderEffect.createRuntimeShaderEffect(sh, "content")
            fl.renderEffect = faceEffect!!.asComposeRenderEffect()
        }

        // 4. 收尾：离屏层尺寸按 finishPixelScale 折半（低档），输出时再放大回原尺寸。
        //    着色器里 finW/finH 与 uDensity 用的都是折半后的像素尺度，所以画面几何保持一致
        val reach = recipe.reach
        val fx0 = x0 - reach
        val fy0 = y0 - reach
        val finDens = dens * finishPixelScale
        val finW = ceil((x1 - x0 + reach * 2f) * finDens).toInt()
        val finH = ceil((y1 - y0 + reach * 2f) * finDens).toInt()
        val faceX = finW + 2
        val l0X = faceX + faceW + 2
        val finishSize = IntSize(l0X + bw, max(finH, max(faceH, bh)))
        val out = finishLayer ?: context.createGraphicsLayer().also {
            it.clip = true
            finishLayer = it
        }
        out.record(d, layoutDirection, finishSize) {
            translate(faceX.toFloat(), 0f) {
                clipRect(0f, 0f, faceW.toFloat(), faceH.toFloat()) { drawLayer(fl) }
            }
            translate(l0X.toFloat(), 0f) { drawLayer(l0) }
        }
        val finishCommon = CommonUniforms(shapes, l0X.toFloat(), bw, bh, originX, originY, bs, maxLod, recipe.clear, x0, y0, x1, y1)
        val p = f.press
        finishKey.clear()
        finishKey.obj(recipe)
        finishKey.floats(shapeScratch, shapeFloats)
        finishKey.int(finW)
        finishKey.int(finH)
        finishKey.int(faceW)
        finishKey.int(bw)
        finishKey.int(bh)
        finishKey.float(originX)
        finishKey.float(originY)
        finishKey.int(if (tint == null) 1 else 0)
        if (tint != null) finishKey.long(tint.value.toLong())
        finishKey.float(f.alpha)
        finishKey.float(f.shadow)
        finishKey.int(if (p == null) 1 else 0)
        if (p != null) {
            finishKey.float(p.b)
            finishKey.float(p.g)
            finishKey.float(p.x)
            finishKey.float(p.y)
            finishKey.float(p.sigma)
        }
        finishKey.float(dens)
        finishKey.float(faceRes)
        finishKey.float(finishPixelScale)
        if (!finishKey.sameAsPrevious()) {
            val sh = finishShader ?: agslSharedOrRaw(LiquidFinishKey, LIQUID_FINISH_AGSL).also { finishShader = it }
            finishCommon.apply(sh)
            sh.finishUniforms(
                recipe, look, dens, finishPixelScale, fx0, fy0, finW.toFloat(), faceX.toFloat(), faceOriginX, faceOriginY,
                shapes, p, f, faceRes,
            )
            finishEffect = RenderEffect.createRuntimeShaderEffect(sh, "content")
            out.renderEffect = finishEffect!!.asComposeRenderEffect()
        }
        translate(fx0 * dens, fy0 * dens) {
            clipRect(0f, 0f, finW / finishPixelScale, finH / finishPixelScale) {
                scale(1f / finishPixelScale, 1f / finishPixelScale, Offset.Zero) { drawLayer(out) }
            }
        }
        // 自适应取样：窗口里玻璃外扩 max(16, .35h) 的范围，只算玻璃外面那圈
        if (look.adaptive) {
            val m = max(16f, 0.35f * hMin)
            val pos = position ?: coords.positionInWindow()
            fun r(l: Float, t: Float, rr: Float, b: Float) = android.graphics.Rect(
                (pos.x + l * dens).roundToInt(),
                (pos.y + t * dens).roundToInt(),
                (pos.x + rr * dens).roundToInt(),
                (pos.y + b * dens).roundToInt(),
            )
            lumaOuter = r(x0 - m, y0 - m, x1 + m, y1 + m)
            lumaInner = r(x0, y0, x1, y1)
        }
    }

    /**
     * 背景有内容的范围（本节点坐标，pt）：跟随位置的来源是整个窗口，纯色画布这类按节点尺寸铺的来源是节点本身
     *
     * T-RND-01：底栏玻璃传了 [band] 时，把范围再夹进底端窗口。
     *
     * **注意它通常并不真的收窄取样层**：调用方用 `max(hy0 - margin, min(bounds.top, hy0))`
     * 算上沿，而底栏窗口的上沿 = 玻璃上沿 − 64dp（`BackdropBandPad`），取样半径 `margin`
     * 一般只有 20–40dp，所以 `hy0 - margin` 更靠上，`bounds.top` 不起作用。
     * 这里夹紧的真正价值是**防御**：窗口量好之前（`narrow == false`）、或将来把余量调小、
     * 或玻璃被 `hold`（开合扫过范围）拉得比窗口更高时，取样不会越到窗口之外去白录像素。
     * 让底栏玻璃在滚动中不重录取样的是调用处的 `bandKey` 判据（见 `keepSampling`），不是这个矩形。
     */
    private fun DrawScope.sourceBounds(dens: Float): Rect {
        if (!face.isCoordinatesDependent) return Rect(0f, 0f, size.width / dens, size.height / dens)
        val root = currentValueOf(LocalView).rootView
        val pos = position ?: requireLayoutCoordinates().positionInWindow()
        if (root.width <= 0 || root.height <= 0) return Rect(-1e5f, -1e5f, 1e5f, 1e5f)
        val full = Rect(-pos.x / dens, -pos.y / dens, (root.width - pos.x) / dens, (root.height - pos.y) / dens)
        val b = band
        if (!GlassRenderFlags.backdropBandEnabled || b == null || !b.narrow) return full
        return Rect(
            max(full.left, (b.band.left - pos.x) / dens),
            max(full.top, (b.band.top - pos.y) / dens),
            min(full.right, (b.band.right - pos.x) / dens),
            min(full.bottom, (b.band.bottom - pos.y) / dens),
        )
    }

    /**
     * 取这一帧的配方：入参没变就复用同一个实例。
     *
     * 配方每帧都要用（4 处 key 比较 + 两个着色器的 uniform），而它由
     * (样式, 深浅, 短边, 厚度) 唯一决定——这四个不变就没有理由重新造一份
     * （`regularRecipe` 本身还要分配 3 个 FloatArray）。
     */
    private fun cachedRecipe(style: GlassStyle, dark: Boolean, h: Float, thick: Float): LiquidRecipe {
        val hit = recipeCache
        if (hit != null && recipeStyle == style && recipeDark == dark && recipeSide == h && recipeThick == thick) {
            return hit
        }
        val made = liquidRecipe(style, dark, h, thick)
        recipeCache = made
        recipeStyle = style
        recipeDark = dark
        recipeSide = h
        recipeThick = thick
        return made
    }

    /** 配方里最粗那路模糊要到第几级 */
    private fun neededLod(r: LiquidRecipe, bs: Float): Int {
        fun lod(radius: Float) = if (radius <= 0f) 0f else max(0f, log2(if (radius < 2f) radius * 0.5f + 1f else radius))
        val need = maxOf(lod(r.blurPt * bs * (r.blurAlpha[0].coerceAtLeast(1f))), lod(r.bleedBlurPt * bs), lod(r.bfRadiusPt * bs) + 1f)
        return ceil(need).toInt().coerceIn(1, LiquidMaxLod)
    }

    private fun alignUp(v: Int, a: Int) = ((v.coerceAtLeast(a) + a - 1) / a) * a

    private fun DrawScope.sourceDrawer(
        backdrop: Backdrop,
        d: Density,
        coords: LayoutCoordinates,
        context: GraphicsContext,
    ): DrawScope.() -> Unit {
        if (backdrop.isCoordinatesDependent) return { with(backdrop) { drawBackdrop(d, coords, null) } }
        // 纯色画布这类按当前画布尺寸铺的来源：先按节点尺寸录一层
        val layer = canvas ?: context.createGraphicsLayer().also { canvas = it }
        layer.record(d, layoutDirection, IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())) {
            with(backdrop) { drawBackdrop(d, coords, null) }
        }
        return { drawLayer(layer) }
    }

    /** 自适应：网页版 adapt.sample()，每 250ms 一次 */
    private fun syncAdaptive(look: LiquidLook) {
        baseDark = look.dark
        if (!look.adaptive) {
            adaptJob?.cancel()
            adaptJob = null
            if (adaptDark != null) {
                adaptDark = null
                onAdapt(null)
            }
            return
        }
        if (adaptJob?.isActive == true) return
        adaptJob = coroutineScope.launch {
            val sampler = sampler ?: LiquidLumaSampler().also { sampler = it }
            while (isActive) {
                delay(250)
                // 转场中不回读：PixelCopy 要等这一帧画完再拷，正在掉帧的时候只会更卡；背后亮度停下来再判断
                if (GlassMotion.active) continue
                val outer = lumaOuter ?: continue
                val inner = lumaInner ?: continue
                sampler.request(currentValueOf(LocalView), outer, inner)
                val luma = sampler.luma ?: continue
                val prev = smoothed
                val sm = if (prev == null) luma else 0.3f * prev + 0.7f * luma
                smoothed = sm
                val q = if (sm <= 0f) 0f else (min(sm, 1f) * 32f).roundToInt() / 32f
                val cur = adaptDark ?: baseDark
                val (lo, hi) = if (baseDark) 0.7f to 0.9f else 0.1f to 0.3f
                val next = if (q < lo) {
                    true
                } else if (q > hi) {
                    false
                } else {
                    cur
                }
                if (next != cur) {
                    adaptDark = if (next == baseDark) null else next
                    onAdapt(adaptDark)
                    invalidateDraw()
                }
            }
        }
    }

    override fun onDetach() {
        GlassMotion.forget(refresh)
        if (pressMarked) {
            pressMarked = false
            GlassMotion.forgetPressLowered(onPressEnd)
        }
        GlassMotion.unwatch(onMotionBegin)
        GlassScroll.unwatch(onScrollChange)
        watching = false
        lowered = false
        relKey = null
        culled = false
        adaptJob?.cancel()
        adaptJob = null
        val context = requireGraphicsContext()
        (listOfNotNull(canvas, faceLayer, finishLayer) + levels.filterNotNull()).forEach { context.releaseGraphicsLayer(it) }
        canvas = null
        // 释放完缩回 1 个槽位，等下次用到再长（避免节点常驻 10 个引用槽）
        levels = arrayOfNulls(1)
        downShaders = arrayOfNulls(1)
        downEffects = arrayOfNulls(1)
        downSizes = arrayOfNulls(1)
        faceLayer = null
        finishLayer = null
        faceKey.reset()
        faceEffect = null
        finishKey.reset()
        clampKey.reset()
        finishEffect = null
        recipeCache = null
        position = null
        smoothed = null
        holdKey = null
        lastBandKey = null
        if (adaptDark != null) {
            adaptDark = null
            onAdapt(null)
        }
    }
}

/** [FrameKey] 的容量：形状最多 [LiquidMaxElements] 块 × 6 个字段，另加十来个标量 */
private const val KeyFloats = LiquidMaxElements * 6 + 16
private const val KeyInts = 8
private const val KeyLongs = 4
private const val KeyObjects = 3

/**
 * 零分配的帧 key：把这一帧参与比较的标量写进**复用的 primitive 数组**，再和上一帧逐项比。
 *
 * 原来的写法是 `listOf(recipe, shapes.map { listOf(6 个 Float) }, tint, ...)`：
 * 每帧现造 n+2 个 List、每个 Float 都要装箱，单块玻璃每帧 100+ 个对象 —— 这类分配不会立刻掉帧，
 * 但会把 young GC 推到 2–4 秒一次，停顿正好落在滚动中。
 *
 * 现在对象在节点创建时一次分配好，之后每帧只写不新建。Float 按**位**比较，
 * 与原来 `List<Float>` 的相等语义一致（NaN 相等、±0 不等）。
 *
 * 两种用法：
 * - [sameAsPrevious]：和自己的上一帧比（夹紧 / 面色 / 收尾三处 uniform 是否要重设）。
 * - [copyFrom] + [sameAs]：把某一帧的内容存成"快照时的样子"，之后拿新的一帧和它比（贴图 key）。
 */
private class FrameKey {
    private val curFloats = FloatArray(KeyFloats)
    private val curInts = IntArray(KeyInts)
    private val curLongs = LongArray(KeyLongs)
    private val curObjects = arrayOfNulls<Any?>(KeyObjects)
    private val oldFloats = FloatArray(KeyFloats)
    private val oldInts = IntArray(KeyInts)
    private val oldLongs = LongArray(KeyLongs)
    private val oldObjects = arrayOfNulls<Any?>(KeyObjects)
    private var floatCount = 0
    private var intCount = 0
    private var longCount = 0
    private var objectCount = 0
    private var oldFloatCount = -1
    private var oldIntCount = -1
    private var oldLongCount = -1
    private var oldObjectCount = -1

    /** cur* 里有一整帧的内容，可以拿来和别的 key 比 */
    private var ready = false

    fun clear() {
        floatCount = 0
        intCount = 0
        longCount = 0
        objectCount = 0
    }

    fun float(v: Float) {
        curFloats[floatCount++] = v
    }

    fun int(v: Int) {
        curInts[intCount++] = v
    }

    fun long(v: Long) {
        curLongs[longCount++] = v
    }

    fun obj(v: Any?) {
        curObjects[objectCount++] = v
    }

    fun floats(src: FloatArray, count: Int) {
        src.copyInto(curFloats, floatCount, 0, count)
        floatCount += count
    }

    /** 与**这一帧之前**的内容比；不管结果如何都把这一帧记下来（下一帧比的就是它） */
    fun sameAsPrevious(): Boolean {
        var same = oldFloatCount == floatCount && oldIntCount == intCount &&
            oldLongCount == longCount && oldObjectCount == objectCount
        if (same) {
            for (k in 0 until floatCount) {
                if (curFloats[k].toRawBits() != oldFloats[k].toRawBits()) {
                    same = false
                    break
                }
            }
        }
        if (same) {
            for (k in 0 until intCount) {
                if (curInts[k] != oldInts[k]) {
                    same = false
                    break
                }
            }
        }
        if (same) {
            for (k in 0 until longCount) {
                if (curLongs[k] != oldLongs[k]) {
                    same = false
                    break
                }
            }
        }
        if (same) {
            for (k in 0 until objectCount) {
                if (curObjects[k] != oldObjects[k]) {
                    same = false
                    break
                }
            }
        }
        System.arraycopy(curFloats, 0, oldFloats, 0, floatCount)
        System.arraycopy(curInts, 0, oldInts, 0, intCount)
        System.arraycopy(curLongs, 0, oldLongs, 0, longCount)
        for (k in 0 until objectCount) oldObjects[k] = curObjects[k]
        oldFloatCount = floatCount
        oldIntCount = intCount
        oldLongCount = longCount
        oldObjectCount = objectCount
        return same
    }

    /** 这一帧的内容是否和 [other] 记下的内容一模一样（不改变任何一边） */
    fun sameAs(other: FrameKey): Boolean {
        if (!other.ready) return false
        if (floatCount != other.floatCount || intCount != other.intCount ||
            longCount != other.longCount || objectCount != other.objectCount
        ) {
            return false
        }
        for (k in 0 until floatCount) {
            if (curFloats[k].toRawBits() != other.curFloats[k].toRawBits()) return false
        }
        for (k in 0 until intCount) {
            if (curInts[k] != other.curInts[k]) return false
        }
        for (k in 0 until longCount) {
            if (curLongs[k] != other.curLongs[k]) return false
        }
        for (k in 0 until objectCount) {
            if (curObjects[k] != other.curObjects[k]) return false
        }
        return true
    }

    /** 把 [other] 这一帧的内容记进自己（用作"上次拍快照时的 key"） */
    fun copyFrom(other: FrameKey) {
        System.arraycopy(other.curFloats, 0, curFloats, 0, other.floatCount)
        System.arraycopy(other.curInts, 0, curInts, 0, other.intCount)
        System.arraycopy(other.curLongs, 0, curLongs, 0, other.longCount)
        for (k in 0 until other.objectCount) curObjects[k] = other.curObjects[k]
        floatCount = other.floatCount
        intCount = other.intCount
        longCount = other.longCount
        objectCount = other.objectCount
        ready = true
    }

    fun reset() {
        ready = false
        oldFloatCount = -1
        oldIntCount = -1
        oldLongCount = -1
        oldObjectCount = -1
    }
}

/** 两段着色器共用的 uniform：形状、金字塔布局、clear 的取样夹紧 */
private class CommonUniforms(
    val shapes: List<LiquidShape>,
    val lane0X: Float,
    val bw: Int,
    val bh: Int,
    val originX: Float,
    val originY: Float,
    val bs: Float,
    val maxLod: Int,
    val clear: Boolean,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
) {
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun apply(sh: RuntimeShader) {
        val el = FloatArray(LiquidMaxElements * 4)
        val er = FloatArray(LiquidMaxElements * 4)
        shapes.forEachIndexed { i, s ->
            el[i * 4] = s.cx
            el[i * 4 + 1] = s.cy
            el[i * 4 + 2] = s.hw
            el[i * 4 + 3] = s.hh
            val k = cornerK(s.hw, s.hh, min(s.r, min(s.hw, s.hh)))
            er[i * 4] = k[0]
            er[i * 4 + 1] = k[1]
            er[i * 4 + 2] = k[2]
            er[i * 4 + 3] = s.k
        }
        sh.setFloatUniform("uCount", shapes.size.toFloat())
        sh.setFloatUniform("uEl", el)
        sh.setFloatUniform("uElR", er)
        sh.setFloatUniform("uLane0X", lane0X)
        sh.setFloatUniform("uBackSize", bw.toFloat(), bh.toFloat())
        sh.setFloatUniform("uBackOrigin", originX, originY)
        sh.setFloatUniform("uBackScale", bs)
        sh.setFloatUniform("uMaxLod", maxLod.toFloat())
        sh.setFloatUniform("uCap", (x0 - originX) * bs, (y0 - originY) * bs, (x1 - originX) * bs, (y1 - originY) * bs)
        sh.setFloatUniform("uCapOn", if (clear) 1f else 0f)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.matrix(prefix: String, m: Matrix34) {
    for (i in 0..2) setFloatUniform("$prefix$i", m[i * 4], m[i * 4 + 1], m[i * 4 + 2], m[i * 4 + 3])
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.faceUniforms(r: LiquidRecipe, bs: Float, res: Float, ox: Float, oy: Float, faceW: Float) {
    setFloatUniform("uFaceRes", res)
    setFloatUniform("uFaceOrigin", ox, oy)
    setFloatUniform("uFaceW", faceW)
    setFloatUniform("uInnerAmt", r.innerAmt)
    setFloatUniform("uInnerInvH", r.innerInvH)
    setFloatUniform("uOuterAmt", r.outerAmt)
    setFloatUniform("uOuterInvH", r.outerInvH)
    setFloatUniform("uRefrOpacity", r.refrOpacity)
    setFloatUniform("uBlurRadius", r.blurPt * bs)
    setFloatUniform("uBlurAlpha", r.blurAlpha)
    setFloatUniform("uBlurDist", r.blurDist)
    setFloatUniform("uBleedAmt", r.bleedAmt)
    setFloatUniform("uBleedInvH", r.bleedInvH)
    setFloatUniform("uBleedBlur", r.bleedBlurPt * bs)
    setFloatUniform("uBleedOpacity", r.bleedOpacity)
    setFloatUniform("uBleedDarken", r.bleedDarken)
    matrix("uBleed", r.bleed)
    setFloatUniform("uBF", r.bfRadiusPt * bs, r.bfDarken, r.bfLighten, r.bfNormal)
    setFloatUniform("uBFEnabled", r.bfEnabled)
    matrix("uFace", r.face)
    setFloatUniform("uLumaComp", r.lumaComp)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.finishUniforms(
    r: LiquidRecipe,
    look: LiquidLook,
    dens: Float,
    finishPixelScale: Float,
    fx0: Float,
    fy0: Float,
    finW: Float,
    faceX: Float,
    faceOx: Float,
    faceOy: Float,
    shapes: List<LiquidShape>,
    press: LiquidPressFrame?,
    f: LiquidFrame,
    faceRes: Float,
) {
    setFloatUniform("uDensity", dens * finishPixelScale)
    setFloatUniform("uFinishOrigin", fx0, fy0)
    setFloatUniform("uFinishW", finW)
    setFloatUniform("uFaceX", faceX)
    setFloatUniform("uFaceRes", faceRes)
    setFloatUniform("uFaceOrigin", faceOx, faceOy)
    setFloatUniform("uFaceOn", 1f)
    setFloatUniform("uShInvR", 1f / r.shadowRadius)
    setFloatUniform("uShOpacity", r.shadowOpacity * f.shadow.coerceIn(0f, 1f))
    setFloatUniform("uRingOpacity", r.ringOpacity * f.shadow.coerceIn(0f, 1f))
    setFloatUniform("uKFSpread", r.kfSpread)
    setFloatUniform("uKFAmount", r.kfAmount)
    setFloatUniform("uKFBias", r.kfBias)
    matrix("uFace", r.face)
    setFloatUniform("uFaceMatOn", 1f)
    setFloatUniform("uLumaComp", r.lumaComp)
    setFloatUniform("uClampLimit", r.clampLimit)
    setFloatUniform("uHL", r.highlight)
    matrix("uHLM", r.highlightMatrix)
    setFloatUniform("uHLOval", r.highlightOval)
    val tint = look.tint
    if (tint != null && tint.alpha > 0f) {
        setFloatUniform("uTintA", tint.alpha)
        matrix("uTM", liquidTintMatrix(tint.red, tint.green, tint.blue, !r.clear && r.dark))
    } else {
        setFloatUniform("uTintA", 0f)
        matrix("uTM", FloatArray(12))
    }
    setFloatUniform("uTintGrow", r.tintGrow)
    setFloatUniform("uTintOn", FloatArray(LiquidMaxElements) { if (it < shapes.size) 1f else 0f })
    val pr = FloatArray(LiquidMaxElements * 4)
    val ps = FloatArray(LiquidMaxElements) { 1f }
    if (press != null && press.b + press.g > 1e-4f) {
        // 光晕落在手指所在的那一块（离中心最近的）
        val i =
            shapes.indices.minByOrNull {
                val s = shapes[it]
                (s.cx - press.x) * (s.cx - press.x) + (s.cy - press.y) * (s.cy - press.y)
            }
                ?: 0
        pr[i * 4] = press.b
        pr[i * 4 + 1] = press.g
        pr[i * 4 + 2] = press.x
        pr[i * 4 + 3] = press.y
        ps[i] = press.sigma.coerceAtLeast(0.01f)
        setFloatUniform("uPrOn", 1f)
    } else {
        setFloatUniform("uPrOn", 0f)
    }
    setFloatUniform("uPr", pr)
    setFloatUniform("uPrS", ps)
    setFloatUniform("uFade", f.alpha.coerceIn(0f, 1f))
    setFloatUniform("uSolidOn", 0f)
    setFloatUniform("uSolid", 0f, 0f, 0f, 0f)
}
