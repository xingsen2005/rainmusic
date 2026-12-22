package com.xingsen.rainmusic.ui.common

import android.os.Build
import android.view.RoundedCorner
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Size
import kotlin.math.roundToInt

/**
 * 悬浮底部面板（移植「动效与界面标准」MochiSheet 的半屏形态）的几何常量。
 *
 * 与标准稿的对应关系（`docs/zh_CN/components/sheet.md`）：
 * - 面板悬浮：左右和底部各留 [floatInset]，不贴边；
 * - 顶部圆角 = `min(48dp, max(物理圆角, 32dp) − 悬浮边距)`——和屏幕物理圆角同心，
 *   不是一个拍脑袋的固定值；小圆角机型不额外缩水，读不到物理圆角时退回 32dp；
 * - 顶栏按钮与正文的左右边都按 `面板圆角 − 半个按钮` 内缩（最少 [insetMin]）：
 *   按钮的圆和面板的圆角同心，正文再和按钮外沿对齐；
 * - 把手浮在顶边下方 [grabberTop]，不占排版高度。
 *
 * 刻意**不移植**的部分：上拉全屏档位、左上角关闭 + 右上角确认的双按钮。
 * 本项目只保留一个关闭按钮，放在右上角（见 [AppSheetHeader]）。
 */
object SheetDefaults {
    /** 面板离屏幕左 / 右 / 底边的距离 */
    val floatInset: Dp = 8.dp

    /** 读不到屏幕物理圆角时的回退值（减悬浮边距之前） */
    val cornerFallback: Dp = 32.dp

    /**
     * 面板圆角上限：取自参考真机的 58dp 减 10dp。
     *
     * 它是一个**固定上限**，不能按每台设备的物理圆角再减一次——
     * 否则同一版 UI 在大圆角机器上被削掉两回，面板四角会比屏幕更方。
     */
    val cornerMax: Dp = 48.dp

    /** 顶栏圆形按钮边长（触控区，图标仍只有 20dp） */
    val item: Dp = 44.dp

    /** 顶栏按钮与正文离面板边的最小距离 */
    val insetMin: Dp = 12.dp

    /** 把手尺寸与位置 */
    val grabberWidth: Dp = 36.dp
    val grabberHeight: Dp = 5.dp
    val grabberTop: Dp = 6.dp

    /** 按钮与标题之间至少留这么多，标题不贴按钮 */
    val titleGap: Dp = 8.dp
}

/**
 * 悬浮面板的几何（像素）：[cornerPx] 是此刻的面板圆角，[insetPx] 是顶栏按钮与正文的同心内缩。
 *
 * 由 [AppSheet] 在面板内部提供，[AppSheetHeader] 和正文各自读，
 * 圆角变化时两者一起变——不会出现"按钮贴着圆角、正文却退回 16dp 栅格"的错位。
 */
@Immutable
internal data class SheetMetrics(val cornerPx: Float, val insetPx: Float)

internal val LocalSheetMetrics = staticCompositionLocalOf { SheetMetrics(0f, 0f) }

/**
 * 顶栏按钮 / 正文的同心内缩：`max(面板圆角 − 半个按钮, 12dp)`（px）。
 */
internal fun sheetInsetPx(cornerPx: Float, density: Density): Float {
    val halfItem = with(density) { (SheetDefaults.item / 2).toPx() }
    val min = with(density) { SheetDefaults.insetMin.toPx() }
    return (cornerPx - halfItem).coerceAtLeast(min)
}

/**
 * 屏幕物理圆角（px）。API 31 以下或读取失败时退回 [SheetDefaults.cornerFallback]。
 *
 * 读它只是为了"悬浮面板的圆角和屏幕的圆角同心"——这是标准稿里半屏面板最容易被忽略、
 * 又最容易被一眼看穿的一处：差 8dp 就像两块圆角各画各的。
 */
@Composable
internal fun rememberSheetScreenCornerPx(): Float {
    val view = LocalView.current
    val density = LocalDensity.current
    return remember(view, density) {
        var px = 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            px = runCatching {
                view.display?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
            }.getOrDefault(0f)
        }
        if (px > 0f) px else with(density) { SheetDefaults.cornerFallback.toPx() }
    }
}

/**
 * 面板正文的左右（和底部）内边距：与顶栏按钮的外沿对齐。
 *
 * 用它替掉 `Space.gutter`：悬浮面板的边不是屏幕边，16dp 栅格在这里会让正文比按钮缩进得更多，
 * 视觉上正文像被"挤"了一下。非悬浮面板读到 0 时退回 12dp。
 */
@Composable
fun sheetContentInset(): Dp {
    val metrics = LocalSheetMetrics.current
    val density = LocalDensity.current
    return if (metrics.insetPx > 0f) with(density) { metrics.insetPx.toDp() } else SheetDefaults.insetMin
}

/**
 * 面板顶栏：标题居中，**只在右上角**有一个圆形关闭按钮。
 *
 * 与标准稿的差异（按需求裁剪）：标准稿是「左上关闭 + 右上确认」的双按钮，
 * 本项目这些面板没有"确认"这个动作——选完即生效，多一个按钮只会让人以为要先点它才算数。
 * 位置照标准稿保持"按钮与面板圆角同心"，所以整排按钮会随圆角一起往里收。
 *
 * [title] 变化时只做交叉淡入，不做横移：弹层内部的页面切换由内容自己承担方向感，
 * 标题再跟着动，就分不清"是内容在换"还是"整页在换"。
 */
@Composable
fun AppSheetHeader(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val metrics = LocalSheetMetrics.current
    val insetPx = remember(metrics, density) {
        if (metrics.insetPx > 0f) metrics.insetPx else with(density) { SheetDefaults.insetMin.toPx() }
    }
    val titleFade = Motion.scaled<Float>(Motion.Duration.fast)

    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Box(
                modifier = Modifier
                    .size(SheetDefaults.item)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Size.iconSmall)
                )
            }
            Crossfade(targetState = title, animationSpec = titleFade, label = "sheetTitle") { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    ) { measurables, constraints ->
        val inset = insetPx.roundToInt()
        val item = SheetDefaults.item.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val close = measurables[0].measure(loose)
        // 标题按整块面板居中：右侧有按钮，左侧没有，但居中基准仍是面板中线（和标准稿一致）
        val side = maxOf(item, close.width)
        val titleMax = (constraints.maxWidth - 2 * (inset + side + SheetDefaults.titleGap.roundToPx()))
            .coerceAtLeast(0)
        val label = measurables[1].measure(loose.copy(maxWidth = titleMax))
        val rowH = maxOf(item, close.height, label.height)
        layout(constraints.maxWidth, inset + rowH) {
            close.place(
                x = constraints.maxWidth - inset - close.width,
                y = inset + (rowH - close.height) / 2
            )
            label.place(
                x = (constraints.maxWidth - label.width) / 2,
                y = inset + (rowH - label.height) / 2
            )
        }
    }
}
