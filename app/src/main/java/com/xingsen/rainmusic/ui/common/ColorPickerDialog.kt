package com.xingsen.rainmusic.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Space

/**
 * 颜色选取器：HSV 面板 + 色相条 + 十六进制输入。
 *
 * 不用系统取色器（Android 没有公共 API），也不引入第三方库——一个方形 HSV 面板
 * 加一条色相条足够覆盖"选个颜色"的需求，代码量比维护一个依赖更小。
 *
 * 十六进制输入是双向的：拖面板会刷新输入框；输入合法值会同步面板。
 * 输入非法时只标红、不覆盖面板状态，用户继续改不会把已选颜色弄丢。
 */
@Composable
fun ColorPickerDialog(
    title: String,
    initial: Color,
    onConfirm: (Color) -> Unit,
    onDismiss: () -> Unit
) {
    val startHsv = remember(initial) { initial.toHsvArray() }
    var hue by remember { mutableFloatStateOf(startHsv[0]) }
    var saturation by remember { mutableFloatStateOf(startHsv[1]) }
    var value by remember { mutableFloatStateOf(startHsv[2]) }
    var hexInput by remember { mutableStateOf(initial.toHexRgb()) }
    var hexInvalid by remember { mutableStateOf(false) }

    val current = Color.hsv(hue, saturation, value)

    fun syncHex(color: Color) {
        hexInput = color.toHexRgb()
        hexInvalid = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(horizontal = Space.gutter),
            shape = RoundedCornerShape(Radius.sheet),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // 预览：色块 + 当前十六进制值
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(current)
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            )
                    )
                    Text(
                        text = current.toHexRgb(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }

                // 饱和度（横）× 明度（纵）面板
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.7f)
                        .padding(top = 14.dp)
                        .clip(RoundedCornerShape(Radius.card))
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                fun apply(p: Offset) {
                                    saturation = (p.x / size.width).coerceIn(0f, 1f)
                                    value = (1f - p.y / size.height).coerceIn(0f, 1f)
                                    syncHex(Color.hsv(hue, saturation, value))
                                }
                                apply(down.position)
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: break
                                    if (!change.pressed) break
                                    apply(change.position)
                                    change.consume()
                                }
                            }
                        }
                ) {
                    // 底色 = 当前色相的纯色，再叠白色（左→右）与黑色（上→下）
                    drawRect(Color.hsv(hue, 1f, 1f))
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.White, Color.White.copy(alpha = 0f))
                        )
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black)
                        )
                    )
                }

                // 色相条
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(Radius.cover))
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                fun apply(p: Offset) {
                                    hue = (p.x / size.width).coerceIn(0f, 1f) * 360f
                                    syncHex(Color.hsv(hue, saturation, value))
                                }
                                apply(down.position)
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: break
                                    if (!change.pressed) break
                                    apply(change.position)
                                    change.consume()
                                }
                            }
                        }
                ) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Red, Color.Yellow, Color.Green,
                                Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                            )
                        )
                    )
                }

                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { text ->
                        hexInput = text
                        val parsed = parseHexRgb(text)
                        hexInvalid = parsed == null
                        if (parsed != null) {
                            val hsv = parsed.toHsvArray()
                            hue = hsv[0]
                            saturation = hsv[1]
                            value = hsv[2]
                        }
                    },
                    label = { Text(stringResource(R.string.color_picker_hex)) },
                    singleLine = true,
                    isError = hexInvalid,
                    supportingText = if (hexInvalid) {
                        { Text(stringResource(R.string.color_picker_hex_error)) }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    TextButton(
                        onClick = { onConfirm(Color.hsv(hue, saturation, value)) },
                        enabled = !hexInvalid
                    ) {
                        Text(stringResource(R.string.action_confirm))
                    }
                }
            }
        }
    }
}

/** 输出 `#RRGGBB`（不带 alpha：本取色器只选 RGB，透明度由独立滑块控制） */
internal fun Color.toHexRgb(): String =
    String.format(java.util.Locale.US, "#%06X", toArgb() and 0xFFFFFF)

/** 解析 `#RRGGBB` / `RRGGBB`，非法返回 null */
internal fun parseHexRgb(text: String): Color? {
    val cleaned = text.trim().removePrefix("#")
    if (cleaned.length != 6) return null
    if (!cleaned.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return Color(0xFF000000L or cleaned.toLong(16))
}

private fun Color.toHsvArray(): FloatArray {
    val out = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), out)
    return out
}
