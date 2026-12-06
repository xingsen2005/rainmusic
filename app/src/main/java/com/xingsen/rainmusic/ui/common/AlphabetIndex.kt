package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingsen.rainmusic.data.SortKeyUtil
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Radius
import kotlin.math.roundToInt

/**
 * 右侧 A-Z 字母索引条（原型：# 置顶 + A-Z）。
 *
 * 支持点击与拖动；拖动时在字母条**左侧**弹出一个当前字母气泡。
 *
 * 为什么必须有这个气泡：字母条本身只有 11sp，手指盖上去之后那个字母就看不见了，
 * 用户拖动过程中完全不知道自己在哪一格——只能松手看列表跳到哪儿，跳错了再重来。
 * 气泡是这类控件的标配，不是装饰。
 *
 * 位置约定（2026-12-05 按用户反馈调整）：整条由贴死右边缘改为**左移一档**，
 * 同时歌曲行让出的右侧空间从 40dp 收到 24dp——原来两者之间空了 56dp，
 * 三点按钮孤零零飘在中间偏左，看着像漏排了一列。
 */
@Composable
fun AlphabetIndex(
    onLetterSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    activeLetter: String? = null,
    /** 列表降序时字母条也翻成 Z-A（`#` 仍在末尾）：两处反着看会让人点错方向 */
    descending: Boolean = false
) {
    val letters = SortKeyUtil.orderedInitials(descending)
    var localActive by remember { mutableStateOf<String?>(null) }
    // 只有手指按在上面时才显示气泡；离开后气泡消失，但高亮保留（表示"上次跳到的位置"）
    var touching by remember { mutableStateOf(false) }

    fun select(y: Float, height: Int) {
        updateActive(y, height, letters) {
            localActive = it
            onLetterSelected(it)
        }
    }

    var boxHeight by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val bottomInset = LocalBottomInset.current

    Box(modifier = modifier.onSizeChanged { boxHeight = it.height }) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                // 底部让开浮动导航胶囊：否则最后几个字母会钻到胶囊下面
                .padding(top = 6.dp, bottom = LocalBottomInset.current)
                // 点击直接跳到该字母（仅拖动不足以覆盖点按场景）
                .pointerInput(letters) {
                    detectTapGestures { offset ->
                        select(offset.y, size.height)
                    }
                }
                .pointerInput(letters) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            touching = true
                            select(offset.y, size.height)
                        },
                        onDrag = { change, _ ->
                            select(change.position.y, size.height)
                        },
                        // 手势被父级抢走（比如列表开始滚动）时也要收掉气泡
                        onDragCancel = { touching = false },
                        onDragEnd = { touching = false }
                    )
                },
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            letters.forEach { letter ->
                val isActive = (activeLetter ?: localActive) == letter
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = letter,
                        fontSize = 11.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        // 原来是 38% 黑（对浅底仅 2.64:1），在 560dpi 上几乎看不见；改到 60%
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        val shown = localActive
        // 气泡纵向对齐当前字母所在的那一格：固定摆正中间的话，手指按在最上面一格（#）时
        // 气泡却飘在屏幕中央，眼睛还得来回找——这个控件本来就是为了"不用找"。
        val dyPx = if (boxHeight > 0 && shown != null) {
            val topPad = 6.dp
            val usable = with(density) { (boxHeight - (topPad + bottomInset).toPx()) }
                .coerceAtLeast(1f)
            val itemHeight = usable / letters.size
            val index = letters.indexOf(shown).coerceAtLeast(0)
            with(density) { topPad.toPx() } + (index + 0.5f) * itemHeight - boxHeight / 2f
        } else {
            0f
        }

        AnimatedVisibility(
            visible = touching && shown != null,
            enter = fadeIn(animationSpec = Motion.standard()) +
                scaleIn(animationSpec = Motion.standard(), initialScale = 0.82f),
            exit = fadeOut(animationSpec = Motion.exit()) +
                scaleOut(animationSpec = Motion.exit(), targetScale = 0.82f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                // 用 offset 而不是 padding 往左让：外层 Box 只有 28dp 宽，
                // 任何形式的水平内边距都会把气泡压成 0 宽（实测气泡完全不可见）。
                // offset 不参与测量，气泡可以正常溢出到列表上方。
                .offset(x = (-38).dp, y = with(density) { dyPx.toDp() })
        ) {
            LetterBubble(text = shown.orEmpty())
        }
    }
}

/**
 * 当前字母气泡。
 *
 * 用玻璃面而不是实心主色：主色块在深色主题下太扎眼，且会和"正在播放"的主色高亮抢注意力；
 * 玻璃面 + 主色字既有足够的读数对比，又不会在列表上开一个洞。
 */
@Composable
private fun LetterBubble(text: String) {
    GlassSurface(
        shape = RoundedCornerShape(Radius.card),
        shadow = com.xingsen.rainmusic.ui.theme.Elevation.floating
    ) {
        Box(
            modifier = Modifier.size(52.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun updateActive(y: Float, height: Int, letters: List<String>, onUpdate: (String) -> Unit) {
    if (height <= 0) return
    val index = ((y / height) * letters.size).roundToInt().coerceIn(0, letters.lastIndex)
    onUpdate(letters[index])
}
