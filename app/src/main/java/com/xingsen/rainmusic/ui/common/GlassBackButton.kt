package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Size

/**
 * 玻璃圆形返回键 —— 全项目**唯一**的返回键实现（设置页 15 处 + 资料库 4 页）。
 *
 * 为什么必须抽成一个组件：这 5 处此前是各写一遍的，结果设置页有完整的按压反馈，
 * 资料库 4 页（专辑 / 艺人 / 风格 / 搜索详情）只有裸 `clickable`——**同一个按钮在同一个应用里
 * 有两种手感**，而且资料库那 4 个还留着 M3 的系统涟漪（实心色块压在磨砂玻璃上会显脏）。
 * 规格一致不能靠"记得照抄"，只能靠"只有一份实现"。
 *
 * 参数来源：规格稿 §23.10（按压光学反馈）+ §23.14（液态材质）。两处对缩放值有冲突
 * （§23.10 写 0.92、§18 写 0.94），按 §18.5 的裁定**统一取 0.94**。
 *
 * 三层结构，缺一层都会"不像玻璃"：
 * 1. 外层 48dp 触控区（`size(48.dp)`）——视觉 40dp 的圆钮必须满足 48dp 触控下限；
 * 2. 中层 `FloatingSurface` 画玻璃（面 / 折射环 / 内阴影 / 亮线 / 顶高光 / 投影）；
 * 3. 内层箭头做方向微动（左移 1dp + 放大 1.08），让"按下"有指向。
 *
 * #### 为什么视觉被搬到了内容采集节点之外
 *
 * 返回键要接真折射，就必须采样"它背后的页面内容"。
 * 但它天生在内容**内部**（列表第一个 item / 顶栏第一格），而内容 Box 正是
 * `layerBackdrop` 的采集节点——采样自己所在的子树会构成渲染树环引用，
 * hwui `prepareTree` 无限递归直接 native crash（真机已复现 `libhwui` SIGSEGV）。
 *
 * 所以这里在有 [TopGlassHost] 时只放一个**占位盒**（48dp，尺寸与原来完全一致），
 * 由宿主在内容之外画出真正的玻璃按钮——占位盒把自己的位置报给宿主，
 * 16 个调用点一行都不用改。见 [TopGlassHost]。
 *
 * @param anchor 是否挂转场锚点（进入时 0.80 → 1.00 + 淡入）。详情页要、设置页要——
 *   目前 5 处全要，留这个开关是为了将来放进"非页面顶部"的容器时不重复缩放。
 */
@Composable
fun GlassBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = stringResource(R.string.action_back),
    anchor: Boolean = true
) {
    val host = LocalTopGlassHost.current
    if (host != null) {
        HostedGlassBackButton(
            host = host,
            onClick = onClick,
            modifier = modifier,
            contentDescription = contentDescription,
            anchor = anchor
        )
    } else {
        // 没有宿主（AppScaffold 之外的页面，例如首次启动的权限声明页）：就地画
        Box(
            modifier = modifier
                .size(48.dp)
                .then(if (anchor) Modifier.backButtonAnchor() else Modifier),
            contentAlignment = Alignment.Center
        ) {
            GlassBackButtonVisual(onClick = onClick, contentDescription = contentDescription)
        }
    }
}

/**
 * 宿主托管版：页面里只留占位盒，真正的视觉由 [TopGlassHost] 画在内容之外。
 */
@Composable
private fun HostedGlassBackButton(
    host: TopGlassHost,
    onClick: () -> Unit,
    modifier: Modifier,
    contentDescription: String?,
    anchor: Boolean
) {
    val id = remember(host) { host.newId() }
    val slot = remember(id) { TopGlassSlot() }
    // 锚点进度在**页面内**算（LocalPageSettled 只在 AnimatedContent 内部可见），
    // 再报给宿主：宿主不在那个作用域里，自己读不到。
    val anchorProgress = if (anchor) rememberPageAnchorProgress() else 1f

    DisposableEffect(host, id) {
        host.attach(id, slot)
        onDispose { host.detach(id) }
    }
    SideEffect {
        slot.onClick = onClick
        slot.contentDescription = contentDescription
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .onGloballyPositioned { coords ->
                // 报的是**根坐标**：宿主可能在别处（比如内容 Box 外面还有一层状态栏内边距），
                // 宿主自己会减去自己的原点。
                val p = coords.positionInRoot()
                slot.x = p.x.toInt()
                slot.y = p.y.toInt()
                slot.scale = 0.8f + 0.2f * anchorProgress
                slot.alpha = anchorProgress
            }
    )
}

/**
 * 返回键的**视觉**（圆钮 + 箭头）。托管版与就地版共用这一份实现。
 *
 * @param backdrop 真折射背景源；托管版由宿主层提供（内容采集节点之外，采样安全），
 *   就地版拿不到（内容里采样自己 → 渲染树成环 → native crash），只能是 null。
 */
@Composable
fun GlassBackButtonVisual(
    onClick: () -> Unit,
    contentDescription: String?,
    backdrop: LayerBackdrop? = LocalLayerBackdrop.current,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 液态弹簧：刚度 256 / ζ0.60。大块面用 700 会"抖一下"，读不出"被按软了"
    val press by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = Motion.liquidSpring(),
        label = "backPress"
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                // 0.94：三处玻璃统一值（底栏 Tab / 迷你条 / 返回键）
                val s = 1f - 0.06f * press
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interaction,
                // 去涟漪：涟漪是实心色块，与半透明光学件是两种材质语言
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        FloatingSurface(
            // §18.10：悬浮玻璃件要显式声明——FloatingSurface 默认已改为实心面
            variant = GlassVariant.Glass,
            modifier = Modifier.size(Size.backButton),
            // 小圆钮的折射环比底栏窄一档（§23.14：1.5dp / 内阴影 2dp）
            shape = RoundedCornerShape(percent = 50),
            shadow = Elevation.card,
            glow = press,
            // 按下进度走函数形式：绘制期才求值，玻璃面本身不因按下而重组
            press = { press },
            // 真折射背景源：宿主层在内容采集节点之外，采样安全；
            // 就地版传 null（采样自己所在的子树会 native crash）。
            backdrop = backdrop,
            rimWidth = 1.5.dp,
            innerShadeWidth = 2.dp
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AppIcons.back,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .size(Size.iconSmall)
                        // 箭头向左 1dp + 放大 1.08：给出"被按下去"的方向感
                        .graphicsLayer {
                            translationX = -1.dp.toPx() * press
                            val s = 1f + 0.08f * press
                            scaleX = s
                            scaleY = s
                        }
                )
            }
        }
    }
}
