package com.xingsen.rainmusic.ui.player

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.common.agsl.AgslPrograms
import com.xingsen.rainmusic.ui.common.agsl.agslPass
import com.xingsen.rainmusic.ui.theme.LocalEffectLevel
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.util.CrossfadeCoverImage
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 迷你播放条 → 主播放页的容器形变（规格稿 §5 / §23.12「固定时长版」）。
 *
 * ## 为什么不是"共享元素"
 *
 * 迷你条挂在**详情页**上（`AppScaffold` 的 `showMiniPlayer` 分支），主播放页是 **Tab**
 * （`NavTab.PLAYING`）——两者互斥，不能同时在场，所以 Compose 的 `SharedTransitionLayout`
 * 那套（1.7.6 也没有）用不上。规格稿给的替代路径是：**封面由同一张图在 overlay 里飞过去**，
 * 页面本体照常切换。
 *
 * ## 单一 progress
 *
 * 整段由**一个** 0→1 的进度驱动（[PlayerMorph.progress]），所有元素（封面、迷你玻璃、
 * 两处文字、进度控制区）都从它派生各自的区间。各元素各跑一条动画正是"封面 0ms 消失
 * vs 标题 400ms 弹簧"那种不协调的来源。
 *
 * ## 提交
 *
 * progress 跑到 1 时**瞬时**撤下 overlay（[finish]），播放页封面在完全相同的位置显形，
 * 不能再有第二段动画——否则会看到"到位后又动一下"。
 */
@Stable
class PlayerMorph {

    /**
     * 迷你封面在 root 坐标系里的矩形，点击那一刻实测。
     *
     * 下面四个字段都只能是 `by mutableStateOf`（Kotlin 不允许委托属性带 `private set`），
     * 写入方约定为：[from] / [coverUri] / [running] 只由 [start] 与 [finish] 写，
     * [to] 只由 [reportTarget] 写。
     */
    var from: Rect by mutableStateOf(Rect.Zero)

    /**
     * 主播放页封面在 root 坐标系里的矩形，由 [PlayerScreen] 实测上报。
     *
     * 不按布局常量硬算：主封面尺寸随屏宽变化，且要跨过 `statusBars` 的 inset，
     * 算出来和量出来之间差一点点，收尾时那一下"跳"就是最刺眼的。
     */
    var to: Rect by mutableStateOf(Rect.Zero)

    /** 飞行中那张封面的图片源，与迷你条里是同一个（同一张图，不交叉淡入） */
    var coverUri: Any? by mutableStateOf(null)

    /** 形变进行中：从点击起，到进度跑满、overlay 撤下为止 */
    var running: Boolean by mutableStateOf(false)

    /** 0 = 迷你窗，1 = 主播放页。由 [PlayerMorphOverlay] 每帧写入 */
    var progress: Float by mutableFloatStateOf(0f)

    fun start(fromRect: Rect, uri: Any?) {
        from = fromRect
        to = Rect.Zero
        coverUri = uri
        // 同步清零：等 LaunchedEffect 起来再清的话，第一帧会按上一轮的 1.0 画一次
        // （表现为"点下去先在正中闪一下大封面"）
        progress = 0f
        running = true
    }

    fun reportTarget(rect: Rect) {
        if (running) to = rect
    }

    fun finish() {
        running = false
    }
}

/** 未提供时给一个空壳：预览 / 单元测试里读到的是"没有形变"，不会崩也不会画东西 */
val LocalPlayerMorph = staticCompositionLocalOf { PlayerMorph() }

/** 整条形变的时长（§23.12 固定时长版：400ms emphasized） */
private const val MorphDurationMs = 400

/** 等目标矩形的上限。等不到就直接收场——绝不能让播放页停在"封面透明"的状态 */
private const val TargetWaitMs = 200L
private const val FrameMs = 16L

/** 主页面文字：淡入 0.25 → 0.60，移动 0.30 → 1.0（§23.12 元素表） */
internal const val MorphTitleFadeStart = 0.25f
internal const val MorphTitleFadeEnd = 0.60f
internal const val MorphTitleMoveStart = 0.30f

/** 进度条 + 控制区：淡入 + 上移 16dp → 0，同区间 0.45 → 0.90 */
internal const val MorphControlsStart = 0.45f
internal const val MorphControlsEnd = 0.90f

/**
 * 封面的投影：**全程不加**。
 *
 * 规格稿的元素表写的是「投影 4dp → 22dp」，照做会在收尾那一刻露馅——主播放页的封面
 * 本身**没有投影**（`PlayerScreen` 里那张图只挂了圆角裁剪），overlay 的图带着 22dp 投影
 * 落地、下一秒换成没有投影的真封面，会看到一圈暗边"啪"地消失。
 * 更糟的是 `graphicsLayer` 的投影按**图层轮廓**绘制，而图层尺寸是终点尺寸、
 * 内容被 scale 缩小，于是飞行途中会出现一个"大一圈的圆角板"跟着走（实测截图里很明显）。
 *
 * 所以：不画投影。迷你条里那张小图本来也没有独立投影（它在玻璃卡片里）。
 */
private val radiusFrom = Radius.cover
private val radiusTo = Radius.card

/**
 * 形变层：画在 `AppScaffold` 的 `overlay` 槽里（与主题圆形扩散同层），
 * 这样才能同时盖住详情页、迷你条和底栏。
 *
 * 只画**一张封面**，其余元素由各自所在的 composable 读 [PlayerMorph.progress] 派生：
 * - 迷你玻璃四层由 `AppScaffold` 底部面板的 `fadeOut` 整体淡出（§23.12 要求四层同步，
 *   逐层设 alpha 会留下亮线鬼影）；
 * - 主页面文字 / 进度控制区在 [PlayerScreen] 里。
 */
@Composable
fun PlayerMorphOverlay(morph: PlayerMorph) {
    if (!morph.running) return

    val spec = Motion.scaled<Float>(MorphDurationMs)
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(Unit) {
        var waited = 0L
        while (morph.to == Rect.Zero && waited < TargetWaitMs) {
            delay(FrameMs)
            waited += FrameMs
        }
        if (morph.to == Rect.Zero || reduceMotion) {
            // 量不到目标 / 减动效：直接到位，不播中间帧
            morph.progress = 1f
        } else {
            animate(0f, 1f, animationSpec = spec) { value, _ -> morph.progress = value }
        }
        morph.finish()
    }

    val end = morph.to
    if (end == Rect.Zero || end.width <= 0f) return
    val endSize = with(LocalDensity.current) { end.width.toDp() }

    // ── 飞行途中的液态拉伸（自图层 RenderEffect，不碰 LayerBackdrop）────────────
    //
    // 运动方向：from → to 的位移归一化。挪不到 1px 就当没有方向——那种情况下 shader 输出
    // 与恒等变换等价，白挂一层离屏不划算。
    val travelX = end.left - morph.from.left
    val travelY = end.top - morph.from.top
    val travel = hypot(travelX, travelY)
    val velX = if (travel > 1f) travelX / travel else 0f
    val velY = if (travel > 1f) travelY / travel else 0f

    // 能不能真挂：API 33+ 且 shader 编译通过（`available`）+ "装饰动效"开着 + 非减动效。
    // 减动效时 progress 本来就直接置 1（见上面的 LaunchedEffect），这里再判一次是为了
    // 动画档降到"较少"时也不挂。
    // pass 复用同一个 shader 与 effect，每帧只改 uniform——每帧 new RuntimeShaderEffect
    // 会让这一层重新录音一次，比省下的那次分配贵得多。
    val pass = remember { agslPass(AgslPrograms.CoverPinch) }
    val shaderPass = if (travel > 1f && pass?.available == true &&
        !reduceMotion && LocalEffectLevel.current.decorative
    ) {
        pass
    } else {
        null
    }

    Box(
        modifier = Modifier
            // 布局按**终点**尺寸摆一次，中间态全部交给 graphicsLayer：
            // 改布局尺寸会每帧重新测量重排，而且会把兄弟节点一起带动
            .offset { IntOffset(end.left.roundToInt(), end.top.roundToInt()) }
            .size(endSize)
            .graphicsLayer {
                val p = morph.progress
                val width = morph.from.width + (end.width - morph.from.width) * p
                val scale = (width / end.width).coerceAtLeast(0.01f)
                scaleX = scale
                scaleY = scale
                // 绕左上角缩放：矩形的左/上边由 translation 精确控制，与缩放解耦
                // （绕中心缩放的话中心点插值和尺寸插值会互相干扰，收尾对不上）
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = (morph.from.left + (end.left - morph.from.left) * p) - end.left
                translationY = (morph.from.top + (end.top - morph.from.top) * p) - end.top
                clip = true
                // 圆角是在**图层空间**里给的，而这一层会被上面的 scale 整体缩小，
                // 所以要反除回来：直接写 8dp 的话，起手那 48dp 的小封面会被缩成
                // 约 1dp 圆角（看起来是个直角方块，与迷你条里的圆角对不上）
                shape = RoundedCornerShape((radiusFrom + (radiusTo - radiusFrom) * p) / scale)

                if (shaderPass != null) {
                    // 0.004 是收尾阈值：最后一帧宁可摘掉 effect，也不让 shader 参与
                    // 落地那一帧的边缘插值——否则和静止封面比会差一点点，"啪"一下。
                    val pinch = (1f - p).coerceIn(0f, 1f)
                    renderEffect = if (pinch < 0.004f) {
                        null
                    } else {
                        shaderPass.bind(size.width, size.height) { shader ->
                            shader.setFloatUniform("uVel", velX, velY)
                            shader.setFloatUniform("uPinch", pinch)
                        }
                    }
                }
            }
    ) {
        CrossfadeCoverImage(
            uri = morph.coverUri,
            kind = CoverKind.SONG,
            contentDescription = null,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * 按进度区间淡入 + 上移的修饰符，形变结束后整条撤掉（恢复成"什么都不做"）。
 *
 * 读 [PlayerMorph.progress] 的位置在 `graphicsLayer` 块里：那是图层阶段，
 * 每帧只让这一层重绘，不触发重组，也不重新布局。
 */
internal fun Modifier.morphReveal(
    morph: PlayerMorph,
    active: Boolean,
    startAt: Float,
    endAt: Float,
    lift: Dp = 0.dp
): Modifier = if (!active) {
    this
} else {
    graphicsLayer {
        val p = ((morph.progress - startAt) / (endAt - startAt)).coerceIn(0f, 1f)
        alpha = p
        translationY = lift.toPx() * (1f - p)
    }
}
