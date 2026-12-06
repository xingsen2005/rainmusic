package com.xingsen.rainmusic.ui.player

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.AppIcons
import com.xingsen.rainmusic.ui.common.FloatingSurface
import com.xingsen.rainmusic.ui.settings.SettingsTopBar
import com.xingsen.rainmusic.ui.theme.Danger
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import java.util.Locale
import com.xingsen.rainmusic.ui.theme.Elevation

/** 10 段均衡器的中心频率（原型标注值，仅作展示） */
private val BANDS = listOf("31.5", "63", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

private const val MAX_GAIN = 12f
private const val MIN_GAIN = -12f

/**
 * 均衡器页（**本轮只做 UI**：滑块可拖、数值会变，但不参与音频处理）。
 *
 * 为什么仍然让滑块真的能动：如果 10 个推子全是死的，这一页就无法被评审——
 * 视觉问题（轨道长度、推子直径、数值跳动、10 段挤在 411dp 里是否过密）
 * 只有动起来才看得出来。音频链路等后续版本接。
 */
@Composable
fun EqualizerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val gains = remember { mutableStateListOf(*Array(BANDS.size) { 0f }) }
    val comingSoon = stringResource(R.string.equalizer_ui_only)

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(title = stringResource(R.string.equalizer_title), onBack = onBack)

        // 预设选择器 + 新建
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Space.gutter, end = Space.gutter, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FloatingSurface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable {
                        Toast.makeText(context, comingSoon, Toast.LENGTH_SHORT).show()
                    },
                shape = RoundedCornerShape(Radius.button),
                shadow = Elevation.card
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.equalizer_preset_default),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = AppIcons.chevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Size.iconSmall)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            FloatingSurface(
                modifier = Modifier
                    .size(48.dp)
                    .clickable {
                        Toast.makeText(context, comingSoon, Toast.LENGTH_SHORT).show()
                    },
                shape = CircleShape,
                shadow = Elevation.card
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.add,
                        contentDescription = stringResource(R.string.equalizer_new_preset),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(Size.iconNormal)
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // 10 段推子
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = Space.gutter),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BANDS.forEachIndexed { index, label ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = formatGain(gains[index]),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    BandSlider(
                        gain = gains[index],
                        onGainChange = { gains[index] = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(bottom = 8.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // 底部操作：与原型一致——主按钮"应用配置"，次级"删除配置"
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Space.gutter, vertical = 12.dp)
        ) {
            PillButton(
                text = stringResource(R.string.equalizer_apply),
                background = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                onClick = { Toast.makeText(context, comingSoon, Toast.LENGTH_SHORT).show() }
            )
            Spacer(Modifier.height(10.dp))
            PillButton(
                text = stringResource(R.string.equalizer_delete),
                // 不能用 surfaceVariant：深色主题里它就等于页面底色，按钮会整个消失。
                // surface（卡片色）在两个主题下都比页面亮一档，才是稳定的"次级按钮"。
                background = MaterialTheme.colorScheme.surface,
                contentColor = Danger,
                onClick = { Toast.makeText(context, comingSoon, Toast.LENGTH_SHORT).show() }
            )
        }
    }
}

@Composable
private fun PillButton(
    text: String,
    background: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(background, RoundedCornerShape(percent = 50))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = contentColor
        )
    }
}

/**
 * 单段竖直推子。
 *
 * 原型是细轨道 + 胶囊形推子（中间一道浅色短横）。没有用 Material Slider 旋转 90°：
 * 旋转能跑，但轨道末端会被裁掉半个圆角，且 10 个推子的触摸区会互相重叠。
 */
@Composable
private fun BandSlider(
    gain: Float,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val thumbColor = MaterialTheme.colorScheme.onSurface
    val dashColor = MaterialTheme.colorScheme.surface
    val thumbWidth = 22.dp
    val thumbHeight = 36.dp

    BoxWithConstraints(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onGainChange(gainFromY(offset.y, size.height.toFloat()))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        onGainChange(gainFromY(offset.y, size.height.toFloat()))
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        onGainChange(gainFromY(change.position.y, size.height.toFloat()))
                    }
                )
            }
    ) {
        val travel = maxHeight - thumbHeight
        val fraction = ((MAX_GAIN - gain) / (MAX_GAIN - MIN_GAIN)).coerceIn(0f, 1f)

        // 轨道：1dp 竖线，通高
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(1.dp)
                .fillMaxHeight()
                .background(trackColor)
        )

        // 推子：胶囊 + 中央短横
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = travel * fraction)
                .size(width = thumbWidth, height = thumbHeight)
                .background(thumbColor, RoundedCornerShape(percent = 50)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 10.dp, height = 2.dp)
                    .background(dashColor, RoundedCornerShape(percent = 50))
            )
        }
    }
}

/** 像素 y → 增益：顶部 +12dB，底部 −12dB */
private fun gainFromY(y: Float, height: Float): Float {
    if (height <= 0f) return 0f
    val fraction = (y / height).coerceIn(0f, 1f)
    return MAX_GAIN - fraction * (MAX_GAIN - MIN_GAIN)
}

/** 显示口径：正数带 + 号、负数为 −，保留一位小数（0 显示为 0.0，避免 +0.0 这种别扭写法） */
private fun formatGain(value: Float): String {
    val rounded = Math.round(value * 10f) / 10f
    return when {
        rounded > 0.05f -> String.format(Locale.US, "+%.1f", rounded)
        rounded < -0.05f -> String.format(Locale.US, "%.1f", rounded)
        else -> "0.0"
    }
}
