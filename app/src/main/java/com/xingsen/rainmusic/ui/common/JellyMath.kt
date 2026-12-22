package com.xingsen.rainmusic.ui.common

import kotlin.math.PI
import kotlin.math.abs

/**
 * 果冻形变：**纯 Kotlin，零 Compose 依赖**。
 *
 * #### 为什么不能"速度乘一个系数"
 *
 * 上一版就是那么写的：每帧拿拖动速度直接换算成横向 / 纵向缩放。
 * 它的缺陷在**急停**这一刻暴露——手指停住，速度当帧就掉到 0，形变跟着当帧归零，
 * 于是"甩一下再猛停"什么都不会发生。
 *
 * 真实的手感是**弹簧追速度**：速度是输入，形变是一个有质量的物体。
 * 速度骤降时形变不会跟着掉，而是带着惯性冲过头、再被弹簧拉回来，来回抖两下——
 * 这才是"果冻"。所以这里做的是**逐帧积分**：
 *
 * ```
 * a = ω²(drive − stretch) − 2ζω·v
 * v += a·dt
 * stretch += v·dt
 * ```
 *
 * ω / ζ 与「动效与界面标准」mochi-compose 的 `GlassTabState` 一致（0.6s 周期、ζ0.21），
 * 驱动量是**千 dp / 秒**的位置速度。
 *
 * 把这段放进不依赖 Compose 的纯对象里，才能被 JVM 单测直接覆盖——
 * 量纲写错会让果冻"完全不动"，而这类错误肉眼几乎发现不了。
 */
object JellyMath {

    /** 弹簧角频率：周期 0.6s（与 mochi 的 `StretchOmega` 同值） */
    val Omega: Float = 2f * PI.toFloat() / 0.6f

    /** 阻尼比 0.21：明显欠阻尼，急停后会有两三下可见的抖动 */
    const val Damping = 0.21f

    /** 每 1000dp/s 的横向拉长 */
    const val StretchX = 0.128f

    /** 每 1000dp/s 的纵向压扁（比横向更明显：一块玻璃被横向甩，会明显变矮） */
    const val StretchY = 0.194f

    /** 单帧最大步长（秒）：掉帧时不让积分发散 */
    const val MaxStep = 1f / 30f

    /** 静止判据：小于它就直接归零，别让弹簧永远跑下去 */
    private const val Epsilon = 1e-4f
    private const val VelocityEpsilon = 1e-3f

    /** 一段拉伸的瞬时状态：形变量 + 形变速度 */
    data class Stretch(val value: Float = 0f, val velocity: Float = 0f)

    /**
     * 位置速度：**dp / 秒 → 千 dp / 秒**。
     *
     * @param deltaDp 这一帧走了多少 dp（可以是负数，内部取绝对值——玻璃只会被"甩开"，
     *   不会反向收缩：反向收缩读起来像"被吸了一下"，不是玻璃该有的反应）
     * @param dtSec 帧间隔（秒）
     */
    fun velocity(deltaDp: Float, dtSec: Float): Float {
        if (dtSec <= 0f) return 0f
        return abs(deltaDp) / dtSec / 1000f
    }

    /**
     * 一步积分（半隐式欧拉，和 mochi 的逐帧循环同一条式子）。
     *
     * @param current 当前状态
     * @param drive 目标形变量（由速度换算而来）
     * @param dtSec 帧间隔（秒），内部限幅到 [MaxStep]
     */
    fun step(current: Stretch, drive: Float, dtSec: Float): Stretch {
        val dt = dtSec.coerceIn(0f, MaxStep)
        if (dt <= 0f) return current
        val w = Omega
        val accel = w * w * (drive - current.value) - 2f * Damping * w * current.velocity
        val v = current.velocity + accel * dt
        return Stretch(current.value + v * dt, v)
    }

    /** 横向缩放：被甩开时变长 */
    fun scaleX(stretch: Float): Float = 1f + StretchX * stretch

    /** 纵向缩放：横向变长时变矮 */
    fun scaleY(stretch: Float): Float = 1f - StretchY * stretch

    /** 是否已经静下来（形变与形变速度都足够小） */
    fun settled(s: Stretch): Boolean =
        abs(s.value) < Epsilon && abs(s.velocity) < VelocityEpsilon
}
