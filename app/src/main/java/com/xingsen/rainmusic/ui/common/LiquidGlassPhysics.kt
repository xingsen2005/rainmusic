package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.xingsen.rainmusic.ui.glass.GlassMotion
import kotlin.math.PI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 底栏液态玻璃的物理层：位置、按压、鼓泡、整条底栏的形变、拖动平移与果冻拉伸。
 *
 * #### 这是**照抄**「动效与界面标准」mochi-compose 的 `GlassTabState`
 *
 * 上一版自己发明了一套（`press` / `dragBy` / `jellyX`），四个症状全出在这里：
 *
 * | 症状 | 上一版的写法 | mochi 的做法 |
 * |---|---|---|
 * | 按住不变大 | 只把形状放大 6%（scale） | **四边各外扩 8dp** 的独立弹簧 `grow`，尺寸进布局 |
 * | 没有果冻 | 速度直接乘系数，急停当帧归零 | 弹簧追速度，急停后过冲再回弹 |
 * | 透镜不动 | 只在"按到透镜上"才接管手势 | **按底栏任意位置**都鼓起、并滑到手指下那一项 |
 * | 底栏不跟着动 | 自己算位移比例 | `bar` / `pan` 两组弹簧（放大 3.55%、平移 1.17%） |
 *
 * 弹簧参数逐条对应 iOS 26.5 标签栏的逐帧拟合值（response 秒 / dampingRatio）：
 * - 按压进度 p：按下、松手都 0.25 / 1
 * - 鼓泡四边外扩：按下 0.6 / 0.85，松手 0.25 / 1
 * - 位置：按下时去手指下那项 0.4 / 0.85；跟手 0.2 / 0.85；松手回最近一项 0.4 / 0.85
 * - 整条底栏：放大按下 0.33 / 0.62、松手 0.44 / 0.63；拖动平移 0.3 / 0.85
 * - 拉伸：由位置速度驱动的弹簧 0.6 / 0.21（见 [JellyMath]）
 *
 * 所有对外读数都是**绘制期**读的（`graphicsLayer` / `layout` / `layerBlock` 的 lambda），
 * 不在组合期读——一帧重组 5~9 个 Tab 的代价承受不起。
 */
@Stable
class LiquidGlassPhysics internal constructor(
    private val scope: CoroutineScope,
    /** Tab 数量：位置的取值范围是 `0f..(tabCount-1)f` */
    val tabCount: Int
) {
    private val position = Animatable(0f, 0.0005f)
    private val press = Animatable(0f, 0.0005f)
    private val grow = Animatable(0f, 0.0005f)
    private val bar = Animatable(0f, 0.0005f)
    private val pan = Animatable(0f, 0.05f)

    private var stretchState by mutableStateOf(JellyMath.Stretch())
    private var stretchJob: Job? = null

    /** 手指是否还按着（果冻的静止判据要用） */
    var held by mutableStateOf(false)
        private set

    /** 一个槽位多少 dp：把位置变化换算成 dp/s，再喂给果冻弹簧 */
    var unitDp: Float = 1f

    /** 透镜的浮点位置：`0f` = 第一项，`tabCount-1f` = 最后一项 */
    val value: Float get() = position.value

    /** 透镜正在去的位置（松手判定用它取整） */
    val target: Float get() = position.targetValue

    /** 按压程度 0..1：驱动折射、高光、阴影、内阴影 */
    val pressProgress: Float get() = press.value

    /** 鼓泡程度 0..1：驱动四边外扩 */
    val growProgress: Float get() = grow.value

    /** 整条底栏的按压程度 0..1：驱动 1.0355 倍放大 */
    val barProgress: Float get() = bar.value

    /** 拖动平移（px）：驱动底栏微移与自身拉伸 */
    val panValue: Float get() = pan.value

    /** 果冻形变量（可正可负：急停后过冲） */
    val stretch: Float get() = stretchState.value

    /** 最大下标 */
    val maxIndex: Float get() = (tabCount - 1).coerceAtLeast(0).toFloat()

    /**
     * 按下：整条底栏放大、选中块鼓成玻璃泡，并滑到 [index] 那一项。
     *
     * @param index 手指落点对应的浮点项（可以是小数）
     */
    fun press(index: Float) {
        held = true
        holdPress()
        launchSpring { press.animateTo(1f, iosSpring(0.25f, 1f)) }
        launchSpring { grow.animateTo(1f, iosSpring(0.6f, 0.85f)) }
        launchSpring { bar.animateTo(1f, iosSpring(0.33f, 0.62f)) }
        go(index, iosSpring(0.4f, 0.85f))
    }

    /**
     * 拖动：玻璃泡跟手。
     *
     * @param index 手指当前落点对应的浮点项
     * @param dx 从按下点算起的横向位移（px），驱动整条底栏的平移与自身拉伸
     */
    fun drag(index: Float, dx: Float) {
        holdPress()
        go(index, iosSpring(0.2f, 0.85f), stretch = false)
        launchSpring { pan.animateTo(dx, iosSpring(0.3f, 0.85f)) }
    }

    /** 松手：缩回、落位到 [index]（整条底栏同时收回） */
    fun release(index: Float) {
        held = false
        holdPress()
        launchSpring { press.animateTo(0f, iosSpring(0.25f, 1f)) }
        launchSpring { grow.animateTo(0f, iosSpring(0.25f, 1f)) }
        launchSpring { bar.animateTo(0f, iosSpring(0.44f, 0.63f)) }
        launchSpring { pan.animateTo(0f, iosSpring(0.44f, 0.63f)) }
        go(index, iosSpring(0.4f, 0.85f))
    }

    /** 外部换了选中项（滑页、程序切换）：滑过去，不鼓起 */
    fun slideTo(index: Float) = go(index, iosSpring(0.4f, 0.85f))

    private var pressCount = 0

    /** 直接落位（首次组合 / 切 Tab 数量重建） */
    fun snapTo(index: Float) {
        scope.launch { position.snapTo(index.coerceIn(0f, maxIndex)) }
    }

    private fun go(index: Float, spec: AnimationSpec<Float>, stretch: Boolean = true) {
        val job = scope.launch {
            position.animateTo(index.coerceIn(0f, maxIndex), spec, position.velocity)
        }
        if (stretch) runStretch()
        job.invokeOnCompletion { if (!held) dropPressIfSettled() }
    }

    /** 按压相关的弹簧全部停稳后通知一次（见 GlassMotion.beginPress/endPress） */
    private fun holdPress() {
        if (pressCount++ == 0) GlassMotion.beginPress()
    }

    private fun dropPressIfSettled() {
        if (!press.isRunning && !grow.isRunning && !bar.isRunning && !pan.isRunning && !held && !position.isRunning) {
            if (pressCount > 0) {
                pressCount = 0
                GlassMotion.endPress()
            }
        }
    }

    /**
     * 果冻：逐帧把**位置速度**喂给弹簧（见 [JellyMath]）。
     *
     * 循环自己数「静止了几帧」而不是无限跑：形变与速度都足够小、且手指已经抬起时，
     * 连续 3 帧就退出，然后把状态清零。
     */
    private fun runStretch() {
        if (stretchJob?.isActive == true) return
        stretchJob = scope.launch {
            var prevTime = withFrameNanos { it }
            var prevX = position.value
            var quiet = 0
            while (quiet < 3) {
                val time = withFrameNanos { it }
                val dt = ((time - prevTime) / 1e9f).coerceIn(1e-4f, 0.05f)
                val v = JellyMath.velocity((position.value - prevX) * unitDp, dt)
                prevTime = time
                prevX = position.value
                stretchState = JellyMath.step(stretchState, v, dt)
                val calm = !held && v < 1e-3f && JellyMath.settled(stretchState)
                quiet = if (calm) quiet + 1 else 0
            }
            stretchState = JellyMath.Stretch()
            dropPressIfSettled()
        }
    }

    private fun launchSpring(block: suspend () -> Unit) {
        val job = scope.launch { block() }
        job.invokeOnCompletion { if (!held) dropPressIfSettled() }
    }
}

/** iOS 的弹簧写法（response 秒、dampingRatio）换成 Compose 的 spring（质量 1） */
private fun iosSpring(response: Float, dampingRatio: Float): AnimationSpec<Float> {
    val w = 2f * PI.toFloat() / response
    return spring(
        dampingRatio = dampingRatio,
        stiffness = w * w,
        visibilityThreshold = 0.0005f
    )
}
