package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingsen.rainmusic.ui.theme.Motion
import kotlin.math.floor
import kotlin.math.sin

/** 标签左右内边距：调用方用它把第一个标签的文字与页面 gutter 对齐 */
val TabHorizontalPadding: Dp = 6.dp

/**
 * 可横向滚动的标签条 + 跟随滑动的下划线指示器。
 *
 * 形态取自 Lucian UX/UI #048「Swipe-linked underline tabs」：
 * 指示器随内容滑动实时移动并**在页与页之间被拉伸**，选中的标签会滚到中间，
 * 两端渐变遮罩提示"两侧还有内容"。数值按原样搬过来（标签高 46、指示器 3dp 圆角、
 * 拉伸幅度 20dp、两端渐变 36dp）。
 *
 * 左右内边距与字号比原版收紧（10dp/15sp → [TabHorizontalPadding]/14sp）：
 * 统计页五个中文标签按原版排下来会超出一屏，"最爱流派"被切在屏幕外，
 * 看着像少了一项。收紧后 411dp 宽可一屏放下，流派页的长标签照样能横向滚动。
 *
 * 为什么不用 M3 的 `TabRow`：它的指示器只在"选中变化"时做一次位移动画，
 * 手指左右拖内容时下划线是**躺着不动**的——用户会觉得指示器和内容脱节。
 * 这里的 [fraction] 由外部把 Pager 的连续位置喂进来（`page + offsetFraction`），
 * 所以指示器天然跟着手指走。
 *
 * @param titles 标签文案
 * @param selectedIndex 当前页（用于文字配色与无障碍选中态）
 * @param fraction 连续位置：`当前页 + 页内偏移(-1..1)`；会 clamp 到合法区间
 * @param onSelect 点标签
 */
@Composable
fun UnderlineTabs(
    titles: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fraction: Float = selectedIndex.toFloat()
) {
    if (titles.isEmpty()) return

    val scrollState = rememberScrollState()
    // 每个标签实测宽度：Row 是顺序布局，前缀和就是各自的左边界
    val widths = remember(titles.size) { mutableStateMapOf<Int, Int>() }
    var viewportWidth by remember { mutableStateOf(0) }
    val density = LocalDensity.current

    val hPad = TabHorizontalPadding
    val lift = 6.dp          // 指示器随换页轻微位移，视觉上"甩"过去
    val stretch = 20.dp      // 跨页途中额外拉伸

    fun leftOf(index: Int): Int {
        var sum = 0
        for (i in 0 until index) sum += widths[i] ?: 0
        return sum
    }

    // 选中变化时把标签滚到中间（#048 的行为）：看不见的选中项等于没选中
    LaunchedEffect(selectedIndex, viewportWidth, widths.size) {
        val w = widths[selectedIndex] ?: return@LaunchedEffect
        if (viewportWidth <= 0) return@LaunchedEffect
        val target = leftOf(selectedIndex) - (viewportWidth - w) / 2
        scrollState.animateScrollTo(target.coerceIn(0, scrollState.maxValue))
    }

    val clamped = fraction.coerceIn(0f, (titles.size - 1).toFloat())
    val lower = floor(clamped).toInt().coerceIn(0, titles.lastIndex)
    val upper = (lower + 1).coerceAtMost(titles.lastIndex)
    val t = (clamped - lower).coerceIn(0f, 1f)

    val wLower = widths[lower] ?: 0
    val wUpper = widths[upper] ?: 0
    // 指示器宽度随页间距离拉伸：sin 曲线保证两端细、中间粗（"被手指拽出去"的手感）
    val lineWidthPx = with(density) {
        val base = wLower + (wUpper - wLower) * t - hPad.toPx() * 2
        (base + sin(t * Math.PI).toFloat() * stretch.toPx()).coerceAtLeast(8.dp.toPx())
    }
    val lineLeftPx = with(density) {
        (leftOf(lower) + (leftOf(upper) - leftOf(lower)) * t + hPad.toPx())
            .toFloat() - sin(t * Math.PI).toFloat() * lift.toPx()
    }

    val surface = MaterialTheme.colorScheme.surface
    val primary = MaterialTheme.colorScheme.primary
    // 两端渐隐的透明度：滚到头就收掉，否则会盖住第一个/最后一个标签
    val fadeStartA by animateFloatAsState(
        targetValue = if (scrollState.value > 4) 1f else 0f,
        animationSpec = Motion.standard(),
        label = "tabsFadeStart"
    )
    val fadeEndA by animateFloatAsState(
        targetValue = if (scrollState.value < scrollState.maxValue - 4) 1f else 0f,
        animationSpec = Motion.standard(),
        label = "tabsFadeEnd"
    )

    Box(modifier = modifier.onSizeChanged { viewportWidth = it.width }) {
        Row(
            modifier = Modifier
                .horizontalScroll(scrollState)
                .height(46.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            titles.forEachIndexed { index, title ->
                val selected = index == selectedIndex
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .onSizeChanged { widths[index] = it.width }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(index) }
                        .semantics {
                            role = Role.Tab
                            this.selected = selected
                        }
                        .padding(horizontal = hPad, vertical = 12.dp)
                )
            }
        }

        // 分隔线先画、下划线后画：否则 1dp 灰线会盖掉指示器最下面一两个像素，
        // 看上去像被削平了一截
        HorizontalDivider(
            modifier = Modifier.align(Alignment.BottomStart),
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )

        // 下划线压在标签条底边上
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = with(density) { lineLeftPx.toDp() })
                .width(with(density) { lineWidthPx.toDp() })
                .height(3.dp)
                .background(
                    Brush.horizontalGradient(listOf(primary, primary.copy(alpha = 0.55f))),
                    RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
                )
        )
        if (fadeStartA > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(36.dp)
                    .height(46.dp)
                    .alpha(fadeStartA)
                    .background(Brush.horizontalGradient(listOf(surface, Color.Transparent)))
            )
        }
        if (fadeEndA > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(36.dp)
                    .height(46.dp)
                    .alpha(fadeEndA)
                    .background(
                        Brush.horizontalGradient(listOf(Color.Transparent, surface))
                    )
            )
        }
    }
}

/** 空标签集合时的占位高度，避免标题下方直接跳内容 */
@Composable
fun TabRowPlaceholder() {
    Box(modifier = Modifier.height(46.dp))
}
