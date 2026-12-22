package com.xingsen.rainmusic.ui.glass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.xingsen.rainmusic.ui.glass.engine.GlassBody
import com.xingsen.rainmusic.ui.glass.engine.GlassGlowState
import com.xingsen.rainmusic.ui.glass.engine.rememberGlassGlow
import com.xingsen.rainmusic.ui.glass.engine.rememberGlassGlowState

/**
 * 按压叠加层（矩阵层 + 手指处的高斯光晕）的句柄。
 *
 * 引擎内部用的是 `GlassGlowState`（包内可见），这里包一层是为了**不把引擎类型暴露到公开 API**：
 * 调用方只拿到这个壳，按下/拖动/松手三件事照旧。
 */
@Stable
class GlassPressState internal constructor(internal val glow: GlassGlowState) {
    /** 按下：矩阵层与光晕淡入，光晕中心落在 [at] */
    fun press(at: Offset) = glow.press(at)

    /** 拖动：光晕中心跟手 */
    fun drag(at: Offset) = glow.drag(at)

    /** 松手：淡出，光晕放大到 4 倍散开 */
    fun release() = glow.release()
}

/** 造一个按压叠加层；自己驱动（手势在别处、或多个玻璃件共用一个触点）时用它 */
@Composable
fun rememberGlassPressState(): GlassPressState {
    val glow = rememberGlassGlowState()
    return remember(glow) { GlassPressState(glow) }
}

/** 跟着 [interactionSource] 的按下 / 松手点亮叠加层；按下位置取 `PressInteraction.Press.pressPosition` */
@Composable
fun rememberGlassPressState(interactionSource: InteractionSource?): GlassPressState? {
    val glow = rememberGlassGlow(interactionSource)
    return remember(glow) { glow?.let { GlassPressState(it) } }
}

/**
 * 不拦手势地看着这块区域里的手指，点亮 [state]：按下处淡入，挪出触摸阈值后跟手并放大，
 * 抬起或被滚动接管时散开。
 *
 * 用在按钮组这种由子项各自处理点击的容器上（底栏：按任意位置都该点亮玻璃）。
 *
 * [positionOffset] 用来把触点换算到**玻璃节点自己的坐标系**：容器上的指针输入拿到的
 * 坐标是容器的，玻璃往往在容器里偏了一截（底栏在容器底部，上面还留着透镜露头的高度），
 * 不换算的话光晕会偏出去。
 */
fun Modifier.glassPressInput(
    state: GlassPressState?,
    positionOffset: (Offset) -> Offset = { it }
): Modifier = if (state == null) {
    this
} else {
    pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            state.press(positionOffset(down.position))
            val slop = viewConfiguration.touchSlop
            var moved = false
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    if (!moved && (c.position - down.position).getDistance() > slop) moved = true
                    if (moved) state.drag(positionOffset(c.position))
                }
            } finally {
                state.release()
            }
        }
    }
}

/**
 * 一块液态玻璃。
 *
 * 引擎移植自「动效与界面标准」mochi-compose 0.3.0 的 `GlassBody`
 * （`ui/feice/mochi/effect/glass/engine/GlassBody.kt`）：
 * Android 13+ 走 AGSL 管线（超圆距离场、内外折射、13 点下采样模糊金字塔、面色矩阵、
 * 边缘渗色、环形阴影、描边与漫反射高光、染色、按压光晕）；Android 12 只有系统模糊加面色矩阵；
 * 更低（或没有背景来源）画纯色。
 *
 * @param material 材质：标准 / 厚实、染色、自适应明暗
 * @param backdrop 背景来源（背后要取样的内容）。null 时画纯色
 * @param cornerRadius 圆角；null 是胶囊
 * @param press 按压叠加层（矩阵层 + 手指处光晕）
 * @param dark 强制明暗（每帧读）。null 跟主题；给值就是"这块玻璃是另一种明暗"
 * @param alpha 整体透明度（每帧读）。**不要**把透明度挂在 modifier 上：投影画在玻璃外，
 *   按玻璃矩形开的离屏会把它切成直角
 * @param recipeSide 选配方的短边（dp）。默认按玻璃自身短边：底栏 60dp / 迷你条 62dp 会落进
 *   mochi 配方的 `h <= 64` 弱分支（无渗色、无投影、无环形阴影，模糊也几乎为零）。
 *   给一个更大的值即可让这些短边玻璃也走完整配方，观感与 mochi 的 64dp 底栏一致。
 */
@Composable
fun LiquidGlass(
    modifier: Modifier = Modifier,
    material: GlassMaterial = LocalGlassMaterial.current,
    backdrop: Backdrop? = null,
    cornerRadius: Dp? = null,
    press: GlassPressState? = null,
    dark: (() -> Boolean)? = null,
    alpha: () -> Float = { 1f },
    scaleX: () -> Float = { 1f },
    scaleY: () -> Float = { 1f },
    shadowScale: () -> Float = { 1f },
    recipeSide: Dp? = null,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val themeDark = glassThemeDark()
    // 材质档不再降级玻璃：调用方（RainMusicApp）已把 LocalMaterialLevel 固定为 EXTREME，
    // 这里只保留"没有背景来源 / 系统不支持 AGSL"的技术兜底——那是硬件能力，不是观感档位。
    val shape = remember(cornerRadius) { cornerRadius?.let { RoundedCornerShape(it) } ?: Capsule() }
    val density = LocalDensity.current

    if (backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        // 纯色：没有背景来源，或系统没有 AGSL（RuntimeShader，API 33+）
        Box(modifier = modifier) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(material.fallbackColor(dark?.invoke() ?: themeDark), shape)
            )
            content()
        }
        return
    }

    GlassBody(
        backdrop = backdrop,
        glass = material,
        modifier = modifier,
        scaleX = scaleX,
        scaleY = scaleY,
        faceBackdrop = backdrop,
        alpha = alpha,
        cornerRadius = cornerRadius,
        glow = press?.glow,
        dark = dark,
        shadowScale = shadowScale,
        recipeSide = recipeSide?.let { side -> with(density) { side.toPx() } }?.let { px -> { px } },
        content = content
    )
}

/** 同上，并带底端取样窗口（T-RND-01，底栏玻璃专用） */
@Composable
internal fun LiquidGlass(
    band: BackdropBandState,
    modifier: Modifier = Modifier,
    material: GlassMaterial = LocalGlassMaterial.current,
    backdrop: Backdrop? = null,
    cornerRadius: Dp? = null,
    press: GlassPressState? = null,
    dark: (() -> Boolean)? = null,
    alpha: () -> Float = { 1f },
    scaleX: () -> Float = { 1f },
    scaleY: () -> Float = { 1f },
    shadowScale: () -> Float = { 1f },
    recipeSide: Dp? = null,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val themeDark = glassThemeDark()
    val shape = remember(cornerRadius) { cornerRadius?.let { RoundedCornerShape(it) } ?: Capsule() }
    val density = LocalDensity.current

    if (backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Box(modifier = modifier) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(material.fallbackColor(dark?.invoke() ?: themeDark), shape)
            )
            content()
        }
        return
    }

    GlassBody(
        backdrop = backdrop,
        glass = material,
        modifier = modifier,
        scaleX = scaleX,
        scaleY = scaleY,
        faceBackdrop = backdrop,
        alpha = alpha,
        cornerRadius = cornerRadius,
        glow = press?.glow,
        dark = dark,
        shadowScale = shadowScale,
        recipeSide = recipeSide?.let { side -> with(density) { side.toPx() } }?.let { px -> { px } },
        band = band,
        content = content
    )
}
