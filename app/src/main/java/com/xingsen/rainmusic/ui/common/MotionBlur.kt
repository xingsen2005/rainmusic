package com.xingsen.rainmusic.ui.common

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 内容变换用的连续模糊：半径在**绘制期**读，逐帧变化，不用重组。
 *
 * 为什么要自己写而不是直接用 `graphicsLayer(renderEffect = …)`：参数式的 `renderEffect`
 * 在**组合期**求值，半径每帧变就等于每帧重组；块式的 `graphicsLayer { }` 跑在测量期
 * （本项目 `AlphabetIndex.kt` 里记过这个坑），读每帧都在动的状态不可靠。
 * 这里的做法是把内容录进一张离屏图层，半径变了只换那张图上的 `renderEffect`，
 * 每帧重新模糊但**不重组、不重新布局**。
 *
 * - 需要 API 31+（`RenderEffect`）。低版本直接画原内容：没有糊，但"越小越淡"还在。
 * - 半径小于 0.75px 时不建图层（省掉一次离屏），和没加一样。
 * - 模糊的外溢会被图层边界切掉：需要外溢的地方用 [overflow] 留出余量
 *   （图层按「内容 + 上下左右各一圈留白」录，内容画在中间，画回来时再偏移回去）。
 *
 * @param overflow 内容画出自己边界的距离（留白）：模糊的软边要画到内容外面去，
 *   不留白就会在内容边缘被切成直角。玻璃的外阴影那类场景要留，文字那种也可以留
 *   （文字本身是空的，留白只是让软边有地方摊开）。
 * @param stepped 半径是否**分档**（每 1.5 倍一档）。
 *   半径每帧都变 = 每帧对每个模糊图层重做一遍离屏模糊；分档后一档内只录一次，
 *   这一档里的帧只合成那张糊好的图（模糊替换那种连续过渡用这个）。
 *   连续半径（滚轮那种靠速度算糊的）不要分档：一档一档地跳看得出来。
 */
fun Modifier.motionBlur(
    overflow: Dp = 0.dp,
    stepped: Boolean = false,
    radius: () -> Dp
): Modifier =
    this then MotionBlurElement(radius, overflow, stepped)

private class MotionBlurElement(
    val radius: () -> Dp,
    val overflow: Dp,
    val stepped: Boolean
) : ModifierNodeElement<MotionBlurNode>() {
    override fun create(): MotionBlurNode = MotionBlurNode(radius, overflow, stepped)

    override fun update(node: MotionBlurNode) {
        node.radius = radius
        node.overflow = overflow
        node.stepped = stepped
    }

    override fun hashCode(): Int =
        (radius.hashCode() * 31 + overflow.hashCode()) * 31 + stepped.hashCode()

    override fun equals(other: Any?): Boolean =
        other is MotionBlurElement && other.radius === radius &&
            other.overflow == overflow && other.stepped == stepped

    override fun InspectorInfo.inspectableProperties() {
        name = "motionBlur"
        properties["overflow"] = overflow
        properties["stepped"] = stepped
    }
}

private class MotionBlurNode(
    var radius: () -> Dp,
    var overflow: Dp,
    var stepped: Boolean
) : Modifier.Node(), DrawModifierNode {
    private var layer: GraphicsLayer? = null
    private var effect: BlurEffect? = null
    private var effectRadius = -1f

    /** 这一层是按哪一档（以及多大的留白）录的：分档模式下没换档就不重录 */
    private var recordedRadius = -1f
    private var recordedPad = -1
    private var recordedWidth = -1
    private var recordedHeight = -1

    override fun ContentDrawScope.draw() {
        val px = with(requireDensity()) { radius().toPx() }
        // 分档：半径落到 1.5 倍一档上，一档内复用同一张糊好的图
        val r = if (stepped) quantizeBlurRadius(px) else px
        if (!BlurSupported || r < 0.75f || size.width < 1f || size.height < 1f) {
            releaseLayer()
            drawContent()
            return
        }
        val ctx = requireGraphicsContext()
        val l = layer ?: ctx.createGraphicsLayer().also {
            it.compositingStrategy = CompositingStrategy.Offscreen
            layer = it
        }
        if (effectRadius != r) {
            effect = BlurEffect(r, r)
            effectRadius = r
        }
        l.renderEffect = effect
        // 留白：模糊的软边要画到内容外面去，不然会被图层边界切成直角
        val pad = ceil(overflow.toPx()).toInt().coerceAtLeast(0)
        val w = ceil(size.width).toInt()
        val h = ceil(size.height).toInt()
        // 分档模式：只有换档（或留白、尺寸变了）才重录一次，这一档里的帧只合成这张图
        val needRecord = !stepped ||
            recordedRadius != r || recordedPad != pad || recordedWidth != w || recordedHeight != h
        if (needRecord) {
            l.record(IntSize(w + pad * 2, h + pad * 2)) {
                if (pad > 0) {
                    translate(pad.toFloat(), pad.toFloat()) { this@draw.drawContent() }
                } else {
                    this@draw.drawContent()
                }
            }
            recordedRadius = r
            recordedPad = pad
            recordedWidth = w
            recordedHeight = h
        }
        if (pad > 0) {
            translate(-pad.toFloat(), -pad.toFloat()) { drawLayer(l) }
        } else {
            drawLayer(l)
        }
    }

    private fun releaseLayer() {
        val ctx = if (isAttached) requireGraphicsContext() else return
        layer?.let { ctx.releaseGraphicsLayer(it) }
        layer = null
        effect = null
        effectRadius = -1f
        recordedRadius = -1f
        recordedPad = -1
        recordedWidth = -1
        recordedHeight = -1
    }

    override fun onDetach() {
        releaseLayer()
    }
}

/** 半径按「每档 1.5 倍」落到最近的档位上（档内复用同一张糊好的图） */
internal fun quantizeBlurRadius(px: Float): Float {
    if (px < 0.75f) return px
    val level = (ln(px) / LnStep).roundToInt().coerceIn(0, MaxBlurLevel)
    return StepRatio.pow(level)
}

/** 1.5^10 ≈ 57.7px，更大的按它算 */
private const val MaxBlurLevel = 10
private const val StepRatio = 1.5f
private val LnStep = ln(StepRatio)

/** 真模糊需要 `RenderEffect`：Android 12（API 31）起才有 */
private val BlurSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
