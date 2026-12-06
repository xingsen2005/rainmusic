package com.xingsen.rainmusic.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 全项目动效 token：4 条曲线 + 3 档时长 + 1 档错峰。
 *
 * 为什么要做成 token：动效最难的不是"加动画"，而是**同一种动作在全项目里长得一样**。
 * 逐页写 `tween(300)` 的后果是同一次"展开"在列表页 220ms、在设置页 300ms、在弹层 400ms，
 * 用户说不出哪里怪，但手感会散。数值只在这里定义一次。
 *
 * 三条曲线对应三类意图，不要混用：
 * - [Curve.emphasized]：主运动。面板形变、页面切换、展开收起。前段快、后段缓，
 *   收尾处留一点惯性，是 Material "emphasized" 的手感基准。
 * - [Curve.exit]：退出。曲线尾部斜率大，起步就快速离场——退出**永远比进入快**，
 *   否则关掉一个东西要等它慢慢走完，会觉得卡。
 * - [Curve.overshoot]：形变类（宽/高/圆角协同变化时用），带轻微过冲，出自 Lucian #475。
 *   不要给整页位移用，过冲会显得"弹来弹去"。
 *
 * 时长只有三档：500 / 240 / 160。想用 300 或 400 的时候，先问自己属于哪一档——
 * 九成情况下答案是"standard"，剩下的确实是慢动作或微交互。
 */
object Motion {

    object Curve {
        /** `cubic-bezier(.2,.8,.2,1)`：主运动、展开收起 */
        val emphasized: Easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

        /** `cubic-bezier(.4,0,1,1)`：退出，起步即离场 */
        val exit: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

        /** `cubic-bezier(.34,1.3,.5,1)`：宽/高/圆角形变，带轻微过冲（Lucian #475） */
        val overshoot: Easing = CubicBezierEasing(0.34f, 1.3f, 0.5f, 1f)
    }

    object Duration {
        /** 面板形变、页面切换 */
        const val slow = 500
        /** 展开/收起、显隐（绝大多数动效用这一档） */
        const val normal = 240
        /** 微交互、退出 */
        const val fast = 160
    }

    /** 列表批量出现的错峰步长：全部同时动会糊成一片 */
    const val staggerMillis = 20

    // ---------- 现成 spec ----------

    /** 主运动：500ms emphasized。减动效时退化为瞬间完成 */
    @Composable
    fun <T> emphasized(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) {
            snap()
        } else {
            TweenSpec<T>(durationMillis = Duration.slow, delay = delayMillis, easing = Curve.emphasized)
        }

    /**
     * 展开/收起、显隐：240ms emphasized。
     * [delayMillis] 供错峰用（列表批量移动时后几行晚一点起步）；减动效时连延迟一起取消。
     */
    @Composable
    fun <T> standard(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) {
            snap()
        } else {
            TweenSpec<T>(durationMillis = Duration.normal, delay = delayMillis, easing = Curve.emphasized)
        }

    /** 退出：160ms exit */
    @Composable
    fun <T> exit(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) {
            snap()
        } else {
            TweenSpec<T>(durationMillis = Duration.fast, delay = delayMillis, easing = Curve.exit)
        }

    /**
     * 按压反馈、推子、红心：带过冲的弹簧。
     *
     * `dampingRatio = 0.55` 是有意低于 1：位移类动画必须留一点过冲，否则收尾像"卡了一下"。
     * 减动效时不能用 spring（它会一直算到静止阈值），直接 snap。
     */
    @Composable
    fun <T> spring(): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) {
            snap()
        } else {
            SpringSpec<T>(dampingRatio = 0.55f, stiffness = 700f)
        }

    /**
     * 慢速弹簧：推子、气泡这类"跟着手指走"的元素用它。
     * 刚度低一些，收尾更软，不会和手指抢。
     */
    @Composable
    fun <T> softSpring(): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) {
            snap()
        } else {
            SpringSpec<T>(dampingRatio = 0.8f, stiffness = 300f)
        }
}

/**
 * 系统是否要求减弱动效。
 *
 * 来源是「设置 → 无障碍 → 移除动画」与开发者选项里的动画缩放；
 * 两者最终都作用在 `Settings.Global.ANIMATOR_DURATION_SCALE` 上，见 `ReduceMotionState`。
 *
 * 注意：Compose 自己的 `Animatable` / `animate*AsState` 已经会乘这个缩放因子，
 * 所以 tween 类动画在缩放为 0 时**本来就不会**卡中间态。这里多一层是给两类东西用的：
 * 1. 无限循环动画（跳动条、呼吸灯）——缩放为 0 时它们不会结束，会持续占一帧一帧地重绘；
 * 2. 需要"动画结束回调"才推进的逻辑，在 0ms 下时序会变，用这个开关直接走无动画分支更稳。
 */
val LocalReduceMotion = staticCompositionLocalOf { false }
