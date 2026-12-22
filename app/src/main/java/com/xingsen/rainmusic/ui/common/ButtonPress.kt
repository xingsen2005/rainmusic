package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 按钮「按住 + 滑动」的按压反馈：**抄自「动效与界面标准」mochi-compose 的 `MochiButton`**。
 *
 * 原来的 [pressScale] 只有一个"整体缩到 0.96"，按下去像被压扁；
 * mochi 的按钮按下去是**活的**，四件事同时发生：
 *
 * 1. **放大**：1.00 → 1.08（`pressScale`），每边最多长出 6dp（`maxGrow`）——
 *    宽按钮按比例放大绝对值太大，会把卡片撑开，所以要封顶。
 * 2. **跟手**：手指在按钮里往哪边挪，按钮朝那边偏最多 4dp（`follow`），
 *    偏移量走 `tanh`：指心附近几乎不动，越靠边越明显，但永远拉不出去。
 * 3. **朝运动方向略微拉长**：横向偏移的 60% 变成同方向的横向放大（[ButtonPressMath]）。
 *    没有这一条，位移读起来是"整块滑走"；有了它才是"被手指拽了一下"。
 * 4. **从手指处亮起高光**：不是贴边描一圈亮边，而是一片以手指为中心、
 *    中心几乎一样亮、到半径附近才暗下去的光（mochi 的 `0.85·exp(−r³·1.6)` 曲线），
 *    叠加方式是相加（[BlendMode.Plus]）而不是盖一层白：浅色按钮上直接盖白会把字冲糊。
 *
 * 位移/放大/高光全部走同一套"每帧积分弹簧"，不是 `animateFloatAsState` 重启动画——
 * 手指在按着的时候目标每帧都在变，重启式动画会一顿一顿地追，读起来是卡。
 *
 * ## 与 mochi 的两处刻意不同
 *
 * - **手势不抢**：mochi 把按下、移动、抬手全消费在自己手里（"从按钮上起手划不动外层列表"）。
 *   本项目 32 处 `AppButton` 大多在可滚的弹层/长页里，抢走滚动是**退步**。
 *   所以这里只"旁听"触点（`requireUnconsumed = false`，不消费任何事件），
 *   按下与否仍由 `clickable` 的 [androidx.compose.foundation.interaction.PressInteraction] 决定：
 *   父级滚动接手 → `clickable` 取消按压 → 形变自己收回，两者天然同步。
 * - **取消阈值交给 `clickable`**：mochi 是"拖出 48dp 外松手不算点击"，Compose 的是
 *   "抬手落在元素外不算点击"。后者更严一点，但不需要我们再实现一套点击判定，
 *   也就不会出现"按钮和 clickable 各算一次点击"的经典 bug。
 *
 * 减动效（[com.xingsen.rainmusic.ui.theme.LocalReduceMotion]）时整套关掉，
 * 退回原来"按下叠 8% 压层"的静态反馈——它不需要动画也不会晕。
 */
object ButtonPressSpec {

    /** 按下放大到多少（mochi 的 `pressScale` 默认值） */
    const val PressScale = 1.08f

    /** 跟手偏移上限：4dp 已经够读出"被拽了一下"，再大就像按钮脱手了 */
    val Follow: Dp = 4.dp

    /** 按下时每边最多长出多少，宽按钮不会放大得撑出卡片 */
    val MaxGrow: Dp = 6.dp

    /** 放大弹簧：按住时 response 0.26s、ζ0.6（收得稳），松手同一根弹簧带回弹 */
    const val ScaleResponse = 0.26f
    const val ScaleDamping = 0.6f

    /** 跟手弹簧：比放大软一点（0.3s / ζ0.7），手指快划时位移有滞后，才像"被带着走" */
    const val FollowResponse = 0.3f
    const val FollowDamping = 0.7f

    /** 高光光心追手指的弹簧：0.32s / ζ0.78，拖得快时光心会拖尾一下 */
    const val GlowFollowResponse = 0.32f
    const val GlowFollowDamping = 0.78f

    /** 高光亮度：进 0.2s、出 0.5s（出比进慢，松手后是"余晖"而不是"关灯"） */
    const val GlowInResponse = 0.2f
    const val GlowOutResponse = 0.5f

    /** 高光半径长大：0.6s 从 0 铺开 */
    const val GlowRadiusResponse = 0.6f

    /** 光半径 = 短边 × 1.2 + 长边 × 0.15（主要看短边：又宽又矮的按钮不会整片发白） */
    val GlowMinRadius: Dp = 40.dp
    val GlowMaxRadius: Dp = 160.dp

    /** 白光的 alpha：深色主题收着（0.2），浅色主题亮一些（0.3） */
    fun glowColor(dark: Boolean): Color = Color.White.copy(alpha = if (dark) 0.20f else 0.30f)
}

/**
 * 这套形变里**能用纯函数算的部分**，抽出来是为了 JVM 单测能直接覆盖——
 * 量纲写错（dp 当 px、半径当直径）的后果是"按下去完全没反应"，
 * 而这类错误在模拟器上肉眼几乎发现不了。见 `ButtonPressMathTest`。
 */
object ButtonPressMath {

    /** 偏移量换算成同方向放大时的系数：偏移 1px 拉长 0.6 / 本身尺寸 */
    const val StretchPerShift = 0.6f

    /**
     * 按下时放大到多少：宽按钮按"每边最多长 [maxGrowPx]"封顶。
     *
     * 60dp 的胶囊按 1.08 放大只多 4.8dp，看不出撑开；360dp 的整行按钮会多 28.8dp，
     * 直接把卡片边缘顶出去。所以封顶按宽度算：`1 + 2·maxGrow / 宽`。
     */
    fun targetScale(pressScale: Float, maxGrowPx: Float, widthPx: Float): Float {
        if (widthPx <= 0f || !maxGrowPx.isFinite()) return pressScale
        return min(pressScale, 1f + 2f * maxGrowPx / widthPx)
    }

    /**
     * 跟手偏移：`follow · tanh((手指 − 中心) / 半宽)`。
     *
     * 为什么是 tanh 不是线性截断：线性到边界会突然"撞墙"停住；tanh 在中心附近近似线性、
     * 越靠边越压平，手指在按钮边缘时偏移已经接近上限但还差一点，永远拉不出去。
     */
    fun followTarget(followPx: Float, fingerPx: Float, centerPx: Float, halfPx: Float): Float {
        if (halfPx <= 0f) return 0f
        return followPx * tanh((fingerPx - centerPx) / halfPx)
    }

    /** 高光半径：短边 × 1.2 + 长边 × 0.15，夹在 [minPx]..[maxPx] */
    fun glowRadius(shortPx: Float, longPx: Float, minPx: Float, maxPx: Float): Float =
        (shortPx * 1.2f + longPx * 0.15f).coerceIn(minPx, maxPx)

    /** 0..1：放大到了多少，用来驱动"按下压层"的浓度 */
    fun pressAmount(scale: Float, targetScale: Float): Float {
        val span = targetScale - 1f
        if (abs(span) < 1e-3f) return if (scale > 1f) 1f else 0f
        return ((scale - 1f) / span).coerceIn(0f, 1f)
    }
}

/**
 * 一维跟手弹簧（mochi `MochiFollowSpring` 的标量版，二维就开两个）。
 *
 * 关键在 [step] 是**带速度状态的积分**而不是"每帧重新定额":
 * 目标每帧都在变（手指在动），重启式动画会把速度清零，表现为一顿一顿。
 * 240Hz 子步长保证掉帧时不发散。
 */
internal class FollowSpring(
    var response: Float,
    var dampingRatio: Float,
    initial: Float = 0f
) {
    var value: Float = initial
        private set
    var velocity: Float = 0f
        private set
    private var lastNanos = 0L

    /** 直接跳到 [v]，速度清零（下一帧重新计时：隔了很久再开始跟时用） */
    fun snapTo(v: Float) {
        value = v
        velocity = 0f
        lastNanos = 0L
    }

    /** 往 [target] 积分 [dt] 秒 */
    fun step(target: Float, dt: Float): Float {
        val omega = (2f * PI.toFloat()) / response.coerceAtLeast(1e-3f)
        val zeta = dampingRatio
        var x = value
        var v = velocity
        val steps = (dt / (1f / 240f)).toInt().coerceAtLeast(1)
        val h = dt / steps
        repeat(steps) {
            val a = (target - x) * (omega * omega) - v * (2f * zeta * omega)
            v += a * h
            x += v * h
        }
        value = x
        velocity = v
        return x
    }

    /** 等下一帧，返回距上一帧的秒数（第一帧按 120Hz 算，最长按 20Hz 截断） */
    suspend fun awaitFrameDelta(): Float = withFrameNanos { now ->
        val dt = if (lastNanos == 0L) 1f / 120f else ((now - lastNanos) / 1e9f).coerceIn(0f, 1f / 20f)
        lastNanos = now
        dt
    }
}

/**
 * 一个按钮此刻的按压样子：放大、跟手偏移、高光。由 [rememberButtonPress] 创建。
 *
 * 所有输出值都是 `mutableStateOf` / `mutableFloatStateOf`，但**只在 `graphicsLayer` 和
 * `drawBehind` 里读**——读在绘制阶段，每帧变化只让这一层失效，不触发重组。
 * 一个按钮拖手指 60 帧，重组次数是 0。
 */
@Stable
class ButtonPressState internal constructor(private val scope: CoroutineScope) {

    /** 按下放大到多少（可被调用方覆盖） */
    var pressScale = ButtonPressSpec.PressScale

    /** 跟手偏移上限（px） */
    var followPx = 0f

    /** 按下时每边最多长多少（px）；[Float.POSITIVE_INFINITY] = 不限 */
    var maxGrowPx = Float.POSITIVE_INFINITY

    var glowMinPx = 0f
    var glowMaxPx = 0f

    /** 是否还按着。由调用方从 `PressInteraction` 灌进来（见 [rememberButtonPress]） */
    var held = false

    /** 这一下按在哪 / 手指现在在哪（按钮局部坐标，px） */
    var down = Offset.Zero
    var finger = Offset.Zero

    /** 按钮没被形变时的尺寸（px） */
    var size = Size.Zero

    /** 当前放大倍数 */
    var scale by mutableFloatStateOf(1f)
        private set

    /** 当前跟手偏移（px） */
    var shift by mutableStateOf(Offset.Zero)
        private set

    /** 高光亮度 0..1 */
    var glow by mutableFloatStateOf(0f)
        private set

    /** 高光半径（px） */
    var glowRadius by mutableFloatStateOf(0f)
        private set

    /** 高光光心（按钮局部坐标，px） */
    var glowCenter by mutableStateOf(Offset.Zero)
        private set

    private var loop: Job? = null

    /** 0..1，放大到了多少：驱动按下压层 */
    val pressAmount: Float
        get() = ButtonPressMath.pressAmount(scale, targetScale())

    fun targetScale(): Float =
        ButtonPressMath.targetScale(pressScale, maxGrowPx, size.width)

    /** 按下：记下按点，高光从按点亮起（只有原本没亮时才把光心直接放过去，避免拖动中跳一下） */
    fun pressAt(at: Offset) {
        down = at
        finger = at
        if (glow <= 0.01f) glowCenter = at
    }

    fun moveTo(at: Offset) {
        finger = at
    }

    fun release() {
        held = false
    }

    /** 开始弹（重复调用无副作用）；松手后循环自己跑到静止再退出 */
    fun start() {
        if (loop?.isActive == true) return
        loop = scope.launch { run() }
    }

    private suspend fun run() {
        val sc = FollowSpring(ButtonPressSpec.ScaleResponse, ButtonPressSpec.ScaleDamping, scale)
        val fx = FollowSpring(ButtonPressSpec.FollowResponse, ButtonPressSpec.FollowDamping, shift.x)
        val fy = FollowSpring(ButtonPressSpec.FollowResponse, ButtonPressSpec.FollowDamping, shift.y)
        val gi = FollowSpring(ButtonPressSpec.GlowInResponse, 1f, glow)
        val gr = FollowSpring(ButtonPressSpec.GlowRadiusResponse, 1f, glowRadius)
        val cx = FollowSpring(ButtonPressSpec.GlowFollowResponse, ButtonPressSpec.GlowFollowDamping, glowCenter.x)
        val cy = FollowSpring(ButtonPressSpec.GlowFollowResponse, ButtonPressSpec.GlowFollowDamping, glowCenter.y)

        while (true) {
            val dt = sc.awaitFrameDelta()
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)

            // 1. 放大：按着追 targetScale，松手回 1（同一根弹簧，回弹就是这么来的）
            scale = sc.step(if (held) targetScale() else 1f, dt)

            // 2. 跟手：朝手指方向偏一点，两轴各一根弹簧
            val tx = if (held) ButtonPressMath.followTarget(followPx, finger.x, w / 2f, w / 2f) else 0f
            val ty = if (held) ButtonPressMath.followTarget(followPx, finger.y, h / 2f, h / 2f) else 0f
            shift = Offset(fx.step(tx, dt), fy.step(ty, dt))

            // 3. 高光：亮度进出用不同 response；半径只在按着时长大，松手后只淡出（不变小）
            gi.response = if (held) ButtonPressSpec.GlowInResponse else ButtonPressSpec.GlowOutResponse
            glow = gi.step(if (held) 1f else 0f, dt)
            if (held) {
                glowRadius = gr.step(
                    ButtonPressMath.glowRadius(min(w, h), max(w, h), glowMinPx, glowMaxPx),
                    dt
                )
                glowCenter = Offset(cx.step(finger.x, dt), cy.step(finger.y, dt))
            }

            // 4. 静止判据：没按着、放大回到 1、偏移归零、高光灭了，才退出循环
            if (!held &&
                abs(scale - 1f) < 5e-4f && abs(sc.velocity) < 0.01f &&
                shift.getDistance() < 0.05f && abs(fx.velocity) + abs(fy.velocity) < 1f &&
                glow < 2e-3f && abs(gi.velocity) < 0.02f
            ) {
                scale = 1f
                shift = Offset.Zero
                glow = 0f
                break
            }
        }
    }
}

/**
 * 记住一个按钮的按压状态，并跟着 [pressed]（来自 `clickable` 的 [androidx.compose.foundation.interaction.PressInteraction]）开合。
 *
 * [enabled] 传 false（禁用、或减动效）时整套不启动：形变恒为 1、高光恒为 0。
 *
 * [maxGrow] 是"每边最多长出多少"：整行按钮用默认 6dp 也不会撑开卡片，
 * 但**半宽并排**的按钮（对话框两个胶囊）要收到 3dp——6dp 会把 8dp 的间距啃掉一半。
 */
@Composable
fun rememberButtonPress(
    pressed: Boolean,
    enabled: Boolean = true,
    maxGrow: Dp = ButtonPressSpec.MaxGrow,
): ButtonPressState {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val state = remember(scope) { ButtonPressState(scope) }

    state.followPx = with(density) { ButtonPressSpec.Follow.toPx() }
    state.maxGrowPx = with(density) { maxGrow.toPx() }
    state.glowMinPx = with(density) { ButtonPressSpec.GlowMinRadius.toPx() }
    state.glowMaxPx = with(density) { ButtonPressSpec.GlowMaxRadius.toPx() }

    LaunchedEffect(state, pressed, enabled) {
        if (pressed && enabled) {
            state.held = true
            state.start()
        } else {
            state.release()
        }
    }
    return state
}

/**
 * 按压形变 + 触点旁听，挂在按钮的 `graphicsLayer` 位置（裁剪之前）。
 *
 * 手势**不消费**任何事件：按下归 `clickable`，滚动归父级，这里只把手指位置喂给 [state]。
 * 父级滚动接手时 `clickable` 会取消按压缩放，形变跟着收回，不需要额外的"取消"分支。
 */
fun Modifier.buttonPress(state: ButtonPressState, enabled: Boolean = true): Modifier = this
    .onSizeChanged { state.size = Size(it.width.toFloat(), it.height.toFloat()) }
    .pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            // requireUnconsumed = false：clickable 已经消费了 down，这里只是旁听
            val down = awaitFirstDown(requireUnconsumed = false)
            state.pressAt(down.position)
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Main)
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                state.moveTo(c.position)
                if (!c.pressed) break
            }
        }
    }
    .graphicsLayer { buttonPressTransform(state) }

/**
 * 放大 + 跟手偏移 + 朝移动方向略微拉长。
 *
 * 拉长（`1 + |偏移| / 尺寸 × 0.6`）是这手感的一半：只有位移的话读作"整块滑走"，
 * 加上同方向拉长才是"被手指拽了一下"。两轴独立算：斜着拽就斜着拉长。
 */
fun GraphicsLayerScope.buttonPressTransform(state: ButtonPressState) {
    val s = state.scale
    val sh = state.shift
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    scaleX = s * (1f + abs(sh.x) / w * ButtonPressMath.StretchPerShift)
    scaleY = s * (1f + abs(sh.y) / h * ButtonPressMath.StretchPerShift)
    translationX = sh.x
    translationY = sh.y
}

/** 渐变铺到光半径的多少倍（1.76 处亮度只剩万分之二，再往外画是浪费） */
private const val GlowExtent = 1.76f

/** 柔光的曲线取点：0.85·exp(−r³·1.6)，r 以光半径为单位（和 mochi 同一套色标） */
private val GlowStops: Array<Pair<Float, Float>> = Array(16) { i ->
    val p = i / 15f
    val r = p * GlowExtent
    p to (0.85f * exp(-r * r * r * 1.6f))
}

/** 相加的权重：白光的 alpha 再乘它。直接盖白会把浅色按钮上的字冲糊，相加只提亮不盖色 */
private const val GlowPlusWeight = 0.28f

/**
 * 从手指处亮起的高光：一片以 [ButtonPressState.glowCenter] 为中心的柔光，
 * 中间几乎一样亮、到半径附近才暗下去，用**相加**叠在按钮底色上。
 *
 * 调用点要在按钮的 `clip(shape)` 之后画，这样光才被圆角裁住（不画到按钮外面）。
 */
fun DrawScope.drawButtonPressGlow(state: ButtonPressState, color: Color) {
    val a = state.glow
    if (a <= 0.01f) return
    val radius = state.glowRadius
    if (radius <= 1f) return
    val stops = Array(GlowStops.size) { i ->
        val (p, v) = GlowStops[i]
        p to color.copy(alpha = (color.alpha * a * v * GlowPlusWeight).coerceIn(0f, 1f))
    }
    drawRect(
        brush = Brush.radialGradient(
            *stops,
            center = state.glowCenter,
            radius = radius * GlowExtent
        ),
        blendMode = BlendMode.Plus
    )
}
