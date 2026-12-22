package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.animateColorAsState
import com.xingsen.rainmusic.ui.glass.GlassMotionWhile
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.LocalAppliedDark
import com.xingsen.rainmusic.ui.theme.LocalGlass
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Motion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI

/**
 * 下拉 / 菜单浮层的样式与开合动效，照「动效与界面标准」的 `MochiDropdown`（iOS 26 菜单）。
 *
 * 标准稿的几何：面板圆角 **20dp**、内边距 **8dp**、行高 **52dp**、行左右 **16dp**、
 * 默认宽 **232dp**、离屏幕边 **12dp**；选中项是一块铺满行的圆角块（圆角 = 20 − 8 = **12dp**，
 * 与面板同心），不是"只把文字染成主色"。
 *
 * 动效取标准稿的默认菜单弹簧（`MochiMotions.Ios26`）：
 * - 展开：response **0.40s** / ζ **0.80**（位置与尺寸共用这一组，收尾有一点过冲）
 * - 收起：response **0.30s** / ζ **1.00**（临界阻尼，不回弹）
 * - 内容显影：面板形变走过 **15%** 才起，response 0.26s / ζ 1.00；收起时 0.12s 先退
 *
 * **没有移植的**：标准稿的融球颈（按钮与面板的 SDF 光滑并集、AGSL 融色）、按住滑选、
 * 橡皮筋拖拽、逐项错开。前两项依赖自定义 shader 渲染管线，本项目没有这条管线；
 * 这里用"面板从锚点一侧缩放长出 + 内容延迟显影 + 遮罩同步淡入"来近似同一观感。
 */
object AppMenuDefaults {

    // 几何都先落成 dp 数值再转 Dp：单测跑在纯 JVM 上，classpath 里没有 Compose
    // （`androidx.compose.ui.unit.Dp` 会在测试里 ClassNotFound），所以可测的常量必须是 Float。

    /** 面板圆角：20dp（标准稿 PanelCornerRadius，也正好是项目的 Radius.card） */
    internal const val CornerDp = 20f
    val Corner: Dp = CornerDp.dp

    /** 面板内边距：8dp（标准稿 PanelPadding） */
    internal const val PaddingDp = 8f
    val Padding: Dp = PaddingDp.dp

    /** 行高：52dp（标准稿 ItemHeight） */
    internal const val ItemHeightDp = 52f
    val ItemHeight: Dp = ItemHeightDp.dp

    /** 选中块圆角：面板圆角 − 内边距 = 12dp，两块同心（标准稿 innerRadius） */
    internal const val ItemCornerDp = CornerDp - PaddingDp
    val ItemCorner: Dp = ItemCornerDp.dp

    /** 行左右内边距：16dp（标准稿 Material 布局） */
    internal const val ItemHorizontalDp = 16f
    val ItemHorizontal: Dp = ItemHorizontalDp.dp

    /** 默认面板宽：232dp（标准稿 MenuWidth；跟随锚点的下拉由调用方自己给宽度） */
    internal const val WidthDp = 232f
    val Width: Dp = WidthDp.dp

    /** 卡片离屏幕边缘的最小距离：12dp（标准稿 ScreenMargin） */
    internal const val ScreenMarginDp = 12f
    val ScreenMargin: Dp = ScreenMarginDp.dp

    /** 图标框：22dp（标准稿 Material 布局） */
    internal const val IconSizeDp = 22f
    val IconSize: Dp = IconSizeDp.dp

    /** 选中块起点：跟锚点方向缩到 92% */
    internal const val OpenScale = 0.92f

    /** 收起终点：缩到 94%，比进场浅一档，收得更快也更"退后" */
    internal const val CloseScale = 0.94f

    /** 打开时面板朝锚点方向多站的 6dp：落位时才收到最终位置 */
    internal val Lift = 6.dp

    /** 面板形变走到多少时内容开始显影（标准稿 contentAt） */
    internal const val ContentAt = 0.15f

    /**
     * 选中块底色：主色压一层很淡的 tint。
     *
     * 不直接用 `tertiaryContainer`：本项目色板没定义 tertiary 一族，用的是 M3 默认值（紫），
     * 在自定义主题色下会和面板撞色。压主色透明度既能跟随"全局主题色"，深浅两档也各有合适的量。
     */
    @Composable
    fun containerColor(): Color = MaterialTheme.colorScheme.primary.copy(
        alpha = if (LocalAppliedDark.current) 0.18f else 0.10f
    )

    /** 行文字色：选中用主色，其余正文色 */
    @Composable
    fun contentColor(selected: Boolean): Color =
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
}

/** 面板从锚点哪一侧长出来：决定缩放原点，以及打开时朝哪边多站一点 */
enum class AppMenuGrow(val originX: Float, val originY: Float, val awayFromAnchor: Float) {
    TopStart(0f, 0f, -1f),
    TopCenter(0.5f, 0f, -1f),
    TopEnd(1f, 0f, -1f),
    Center(0.5f, 0.5f, 0f),
}

/** 枚举存数值、这里才构造 Compose 类型：单测加载枚举时不需要 Compose 类 */
internal fun AppMenuGrow.transformOrigin(): TransformOrigin = TransformOrigin(originX, originY)

/**
 * 页内下拉 / 菜单浮层：遮罩 + 面板 + 开合动效。
 *
 * 为什么不是 `Popup` / `DropdownMenu`：项目里的浮层都画成同窗口的兄弟节点（真模糊拿不到跨窗口背景），
 * 坐标也统一按容器算。这里沿用同一套：调用方给容器内偏移，组件自己管遮罩与退场。
 *
 * 生命周期按"一直组合、只翻 visible"处理：关掉时面板不会立刻消失，退场动画跑完才从组合里移除
 * （[present]）。因此遮罩也由本组件画——否则面板还在淡出、遮罩先没了会闪一下。
 *
 * @param visible 是否展开
 * @param onDismissRequest 点遮罩 / 请求关闭
 * @param panelOffset 面板左上角在容器坐标系里的位置（[centered] 时忽略）
 * @param width 面板宽度
 * @param growFrom 从锚点哪个方向长出来
 * @param maxHeight 面板最大高度，超出时内部滚动
 * @param centered 居中显示（批量选择这类没有锚点的浮层）
 */
@Composable
fun AppMenuOverlay(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    panelOffset: IntOffset,
    width: Dp,
    growFrom: AppMenuGrow = AppMenuGrow.TopStart,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 420.dp,
    centered: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 组合保留到退场结束；visible 只表达"该开还是该关"
    var present by remember { mutableStateOf(visible) }
    val open = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val reduce = LocalReduceMotion.current
    val factor = Motion.scaleFactor()

    LaunchedEffect(visible, reduce, factor) {
        if (visible) {
            present = true
            if (reduce) {
                open.snapTo(1f)
                reveal.snapTo(1f)
            } else {
                launch {
                    // 形状先长，走过 15% 内容才显影（标准稿 contentAt，跟着进度而不是另起计时器）
                    snapshotFlow { open.value }.first { it >= AppMenuDefaults.ContentAt }
                    reveal.animateTo(1f, menuSpring(response = 0.26f, damping = 1f, factor = factor))
                }
                open.animateTo(1f, menuSpring(response = 0.38f, damping = 0.80f, factor = factor))
            }
        } else if (present) {
            if (reduce) {
                open.snapTo(0f)
                reveal.snapTo(0f)
            } else {
                launch { reveal.animateTo(0f, menuSpring(response = 0.12f, damping = 1f, factor = factor)) }
                open.animateTo(0f, menuSpring(response = 0.28f, damping = 1f, factor = factor))
            }
            present = false
        }
    }

    // 展开 / 收起期间玻璃走运动档（见 GlassMotion）；只在开合开始 / 结束时翻转，不会每帧重组
    GlassMotionWhile(present && (open.isRunning || reveal.isRunning))

    if (!present) return

    val scrim = LocalGlass.current.scrim

    Box(modifier.fillMaxSize()) {
        // 遮罩跟着展开进度走：退场时和面板一起淡出，不会"面板还在、背景突然亮了"
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = smoothstep(0f, 0.5f, open.value) }
                .background(scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest,
                )
        )

        val panel = Modifier
            .width(width)
            .heightIn(max = maxHeight)
            .graphicsLayer {
                val p = open.value.coerceIn(0f, 1f)
                val from = if (visible) AppMenuDefaults.OpenScale else AppMenuDefaults.CloseScale
                val scale = from + (1f - from) * p
                transformOrigin = growFrom.transformOrigin()
                scaleX = scale
                scaleY = scale
                // 起手朝锚点方向多站 6dp，落位时收回；缩放与位移同一条弹簧
                translationY = AppMenuDefaults.Lift.toPx() * growFrom.awayFromAnchor * (1f - p)
                alpha = smoothstep(0f, 0.35f, p)
            }

        GlassSurface(
            modifier = if (centered) panel.align(Alignment.Center) else panel.offset { panelOffset },
            shape = RoundedCornerShape(AppMenuDefaults.Corner),
            shadow = Elevation.floating,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = reveal.value }
                    .padding(
                        horizontal = AppMenuDefaults.Padding,
                        vertical = AppMenuDefaults.Padding
                    )
                    .trackVerticalScroll()
            ) {
                content()
            }
        }
    }
}

/**
 * 菜单里的一行：52dp 高、12dp 圆角、选中时铺一块主色 tint 的块。
 *
 * 按压不用 ripple：面板是磨砂玻璃，涟漪是实心色块，两种材质语言打架（项目里玻璃面统一用
 * "光学件变亮"或淡色块表达按压）。这里按下时铺一层 6% 的 `onSurface`，松手即退。
 */
@Composable
fun AppMenuRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = AppMenuDefaults.ItemHorizontal),
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val target = when {
        selected -> AppMenuDefaults.containerColor()
        pressed -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
        else -> Color.Transparent
    }
    val container by animateColorAsState(
        targetValue = target,
        animationSpec = Motion.scaled(durationMillis = 160),
        label = "AppMenuRowContainer",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = AppMenuDefaults.ItemHeight)
            .clip(RoundedCornerShape(AppMenuDefaults.ItemCorner))
            .background(container)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * SwiftUI 的 response（一个周期多少秒）换算成刚度：k = (2π / response)²。
 *
 * [factor] 是项目的动效档位系数（0.55~1）：时长与 1/√k 成正比，
 * 所以按档位缩放刚度就能让这条弹簧跟着「较少 / 均衡 / 较多 / 极致」一起快慢，而不是被排除在档位之外。
 */
internal fun menuStiffness(response: Float, factor: Float): Float {
    val base = (2f * PI.toFloat() / response).let { it * it }
    return base / (factor * factor).coerceAtLeast(0.01f)
}

private fun menuSpring(response: Float, damping: Float, factor: Float): SpringSpec<Float> =
    SpringSpec(
        dampingRatio = damping,
        stiffness = menuStiffness(response, factor),
        visibilityThreshold = 0.001f,
    )
