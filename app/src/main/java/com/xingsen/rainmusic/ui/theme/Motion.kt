package com.xingsen.rainmusic.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.xingsen.rainmusic.data.EffectLevel
import com.xingsen.rainmusic.data.MaterialLevel
import kotlin.math.roundToInt

/**
 * 全项目动效 token：3 条曲线 + 3 档时长 + 1 档错峰。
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

    /**
     * 当前档位下的实际时长系数。
     *
     * 为什么缩放放在这一层而不是去改 Compose 的全局 `MotionDurationScale`：
     * 本项目用的 Compose **1.7.6** 里它**只是协程上下文的一个元素**（`CoroutineContext.Element`），
     * 没有对应的 CompositionLocal，应用层拿不到、也换不掉。
     * 所以"整个软件都受这一档控制"只能靠**所有 spec 都从这里出**——
     * 这也是本项目一直以来"动效 token 集中定义"的兑现方式。
     *
     * 规矩：新写动画时**不要再手写 `tween(...)`**，一律走 [scaled] / [standard] / [emphasized]，
     * 否则那一处就会脱离「高级视觉动效」的档位控制（参数校验见文档 §10.35）。
     */
    @Composable
    fun scaleFactor(): Float = LocalEffectLevel.current.durationScale

    /**
     * 任意时长的 tween，自动乘档位系数。
     *
     * - 「关闭」档：[LocalReduceMotion] 已为 true，直接 [snap]；
     * - 其余档位：`durationMillis × 系数`（较少 0.55 / 均衡 0.82 / 较多 0.93 / 极致 1）。
     *
     * 取整用 `roundToInt` 且下限 1ms：缩放后为 0 的时长在 Compose 里等价于"这一帧就完成"，
     * 会让"较快"档比"关闭"档更生硬，反而不像同一套体系。
     */
    @Composable
    fun <T> scaled(
        durationMillis: Int,
        easing: Easing = Curve.emphasized,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> {
        if (LocalReduceMotion.current) return snap()
        return tweenAt(scaleFactor(), durationMillis, easing, delayMillis)
    }

    /**
     * [scaled] 的纯函数版本：**不读** CompositionLocal，系数由调用方给。
     *
     * 给两类调用方用：
     * 1. `remember { … }` 块里——那里不是 @Composable 上下文，`scaled` 调不了；
     * 2. `transitionSpec` / 普通函数——本次编译就踩过这个坑（`AnimatedContent` 的 spec lambda）。
     *
     * 系数一定要从 `scaleFactor()` 取，别自己写 1f，否则那一处又脱档了。
     */
    fun <T> tweenAt(
        factor: Float,
        durationMillis: Int,
        easing: Easing = Curve.emphasized,
        delayMillis: Int = 0
    ): TweenSpec<T> = TweenSpec(
        durationMillis = (durationMillis * factor).roundToInt().coerceAtLeast(1),
        delay = (delayMillis * factor).roundToInt(),
        easing = easing
    )

    /** 主运动：500ms emphasized（乘档位系数）。减动效时退化为瞬间完成 */
    @Composable
    fun <T> emphasized(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        scaled(durationMillis = Duration.slow, easing = Curve.emphasized, delayMillis = delayMillis)

    /**
     * 展开/收起、显隐：240ms emphasized。
     * [delayMillis] 供错峰用（列表批量移动时后几行晚一点起步）；减动效时连延迟一起取消。
     */
    @Composable
    fun <T> standard(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        scaled(durationMillis = Duration.normal, easing = Curve.emphasized, delayMillis = delayMillis)

    /** 退出：160ms exit（乘档位系数）。退出永远比进入快，缩放后仍然成立 */
    @Composable
    fun <T> exit(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        scaled(durationMillis = Duration.fast, easing = Curve.exit, delayMillis = delayMillis)

    /**
     * 把一处**手写的 spring** 收进"关闭档就静止"的体系。
     *
     * 弹簧没有"时长"可缩（Compose 按物理步进算到静止），所以档位对它的影响只有两档：
     * 要么不动（关闭），要么原样。质量差异由 tween 那批承担，弹簧保持调好的手感不被摊薄。
     */
    @Composable
    fun <T> springOrSnap(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) snap() else spec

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

    /**
     * 液态玻璃的按下弹簧：刚度 **256**、阻尼比 **0.60**（规格稿 §23.14 / §18.5）。
     *
     * 为什么不能复用 [spring]（700 / 0.55）：玻璃是**大块面**，刚度 700 在 60dp 的胶囊上
     * 收得太急，读作"抖一下"而不是"被按软了"。256 让形变有约 60ms 的"跟手"过渡，
     * 松手后带一点过冲回到 1.00——这是液态材质该有的手感，与按钮（700）刻意区分。
     *
     * 三处玻璃（底栏 Tab / 迷你播放条 / 返回键）**统一用它**，缩放值统一 0.94。
     */
    @Composable
    fun <T> liquidSpring(): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) {
            snap()
        } else {
            SpringSpec<T>(dampingRatio = 0.60f, stiffness = 256f)
        }

    /**
     * 液态玻璃的"跟手"弹簧：**临界阻尼（ζ=1）· 刚度 1000**。
     *
     * 与 [liquidSpring] 的分工：后者是"被按软了"的**过冲**手感（ζ=0.60），用于大面积形变；
     * 这一条是**不过冲**的紧跟手，用于透镜的按下 / 松手回弹 / 归位——
     * 透镜是跟着手指走的东西，一旦过冲就会"飘"一下，手感立刻变假。
     *
     * 取值与上游 `LiquidBottomTabs` 的 `pressProgress` 弹簧一致（ζ=1, k=1000）。
     */
    @Composable
    fun <T> liquidGlassSpring(): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) {
            snap()
        } else {
            SpringSpec<T>(dampingRatio = 1f, stiffness = 1000f)
        }

    /**
     * 液态玻璃的"归位"弹簧：**ζ=1 · 刚度 300**。
     *
     * 用于底栏随拖动产生的横向位移回零：比 [liquidGlassSpring] 软一档，
     * 位移本身只是"晃一下"，收得慢一点才读得出弹性。
     */
    @Composable
    fun <T> liquidGlassSettle(): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) {
            snap()
        } else {
            SpringSpec<T>(dampingRatio = 1f, stiffness = 300f)
        }

    /**
     * 液态玻璃的"速度衰减"弹簧：**ζ=0.5 · 刚度 300**。
     *
     * 专供果冻形变：急停之后形变量要**慢慢**退回 0，
     * 退得越快越像"弹了一下"，退得慢才像"液体晃回去"。
     */
    @Composable
    fun <T> liquidGlassVelocity(): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) {
            snap()
        } else {
            SpringSpec<T>(dampingRatio = 0.5f, stiffness = 300f)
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
 *
 * 本值在 `RainMusicApp` 里会再与「高级视觉动效 → 动画效果 = 关闭」取或，
 * 也就是说应用内的下游读取者拿到的都是**合并后**的结论；`MainActivity` 提供的原始值只用来兜底。
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

/**
 * 应用内当前生效的动画档位（已合并系统的"移除动画"：系统要求移除时这里就是 [EffectLevel.OFF]）。
 *
 * 读它有两个用途：
 * - [EffectLevel.decorative]：低档位不要装饰性动效；
 * - "这一档应该有多少动效"的判断。
 *
 * 不直接读 `SettingsRepository` 的原始值：那样每个页面都要自己处理"系统要求移除动画"的合并，
 * 迟早漏一处。
 */
val LocalEffectLevel = staticCompositionLocalOf { EffectLevel.EXTREME }

/**
 * 材质效果档位。液态玻璃的折射 / 模糊强度、面透明度、折射环 / 内阴影 / 焦散按它分强度
 * （0 = 纯色板，4 = 满配液态玻璃）。
 *
 * **它与 [LocalEffectLevel] 是两件独立的事**：动画档管"动多久"，材质档管"玻璃多真"。
 * 上一版用同一个枚举的 `ordinal` 兼任两者，于是中间档成了语义空洞。
 *
 * **现在它已经驱动全 UI**：`RainMusicTheme` 按档位缩放 `LocalGlass`，底栏、迷你播放条、
 * 返回键、弹层与所有 `FloatingSurface` 一起变——不只是「高级视觉动效」页里的演示卡片。
 * 所以调档时要注意 `LocalGlass` 是 `staticCompositionLocalOf`，40 个玻璃面会跟着重组
 * （已在 `Theme.kt` 里改成瞬时生效，不再逐帧补间）。
 */
val LocalMaterialLevel = staticCompositionLocalOf { MaterialLevel.EXTREME }
