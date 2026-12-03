package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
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
import kotlin.math.roundToInt

/**
 * 右侧 A-Z 字母索引条（原型：# 置顶 + A-Z）。
 * 支持点击与拖动，选中项主色高亮；onLetterSelected 交给列表页跳转到首个匹配项。
 */
@Composable
fun AlphabetIndex(
    onLetterSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    activeLetter: String? = null
) {
    val letters = SortKeyUtil.orderedInitials()
    var localActive by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxHeight()
            // 底部让开浮动导航胶囊：否则最后几个字母会钻到胶囊下面
            .padding(top = 6.dp, bottom = LocalBottomInset.current)
            // 点击直接跳到该字母（仅拖动不足以覆盖点按场景）
            .pointerInput(letters) {
                detectTapGestures { offset ->
                    updateActive(offset.y, size.height, letters) {
                        localActive = it
                        onLetterSelected(it)
                    }
                }
            }
            .pointerInput(letters) {
                detectDragGestures(
                    onDragStart = { offset -> updateActive(offset.y, size.height, letters) { localActive = it; onLetterSelected(it) } },
                    onDrag = { change, _ -> updateActive(change.position.y, size.height, letters) { localActive = it; onLetterSelected(it) } }
                )
            },
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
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
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun updateActive(y: Float, height: Int, letters: List<String>, onUpdate: (String) -> Unit) {
    if (height <= 0) return
    val index = ((y / height) * letters.size).roundToInt().coerceIn(0, letters.lastIndex)
    onUpdate(letters[index])
}
