package com.xingsen.rainmusic.ui.common

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.Motion
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Space
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** 一条提示：[id] 用来让内层 `AnimatedContent` 把"换了一条"当成一次新的进入 */
private data class SnackbarItem(val id: Long, val text: String)

/** 停留时长（规格稿 §23.8） */
private const val SnackbarDurationMs = 2400L

/**
 * 全局提示通道：替代系统 Toast。
 *
 * 为什么不用 `SnackbarHostState`：`SnackbarHostState` 必须从根一路往下传，
 * 而这些提示有一半是从 ViewModel / 仓库回调里发出的（弹层已关、当前页面都换了），
 * 传不下去。做成全局事件流 + 唯一一个宿主，调用方只要 `AppSnackbar.show(...)`，
 * 不用知道自己在哪一层。
 *
 * 为什么 Toast 不行：Toast 画在**别的窗口**里，样式跟应用无关（深色圆角矩形），
 * 还会盖住底栏胶囊，位置与本应用的玻璃体系完全对不上。
 */
object AppSnackbar {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** 只有宿主读它，调用方一律走 [show] */
    internal val events: SharedFlow<String> = _events.asSharedFlow()

    private var nextId = 0L

    internal fun nextId(): Long = ++nextId

    /** 文本已经算好的场合 */
    fun show(text: String) {
        _events.tryEmit(text)
    }

    /** 调用点只有 resId 的场合（保持与 `Toast.makeText(context, resId, …)` 一致的形状） */
    fun show(context: Context, message: String) {
        show(message)
    }

    fun show(context: Context, @StringRes resId: Int, vararg formatArgs: Any) {
        show(
            if (formatArgs.isEmpty()) context.getString(resId)
            else context.getString(resId, *formatArgs)
        )
    }
}

/**
 * 玻璃 Snackbar 宿主：底栏胶囊上方 12dp，L1 玻璃，宽度贴合文字、居中，
 * 上限为屏宽 − 2 × [Space.gutter]（文字过长时两行省略，不会顶到屏幕边）。
 *
 * 动画分两层，各管一件事（规格稿 §23.8）：
 * - 外层 `AnimatedVisibility` 管**出现 / 消失**：上滑 24dp + 淡入 240ms（延后 120ms 等弹层让位），
 *   下滑 12dp + 淡出 160ms exit；
 * - 内层 `AnimatedContent` 管**换一条**：新条从下方 16dp 顶上来，旧条原地 160ms exit。
 *
 * 消失时必须保留上一条的内容：宿主在 `visible = false` 之后仍然持有 [shown]，
 * 否则退场动画期间内容已经变成空了，等于没有退场。
 */
@Composable
fun GlassSnackbarHost(
    bottomInset: Dp,
    modifier: Modifier = Modifier
) {
    var shown by remember { mutableStateOf<SnackbarItem?>(null) }
    var visible by remember { mutableStateOf(false) }

    val enterSlide = Motion.scaled<IntOffset>(Motion.Duration.normal, delayMillis = 120)
    val enterFade = Motion.scaled<Float>(Motion.Duration.normal, delayMillis = 120)
    val exitSlide = Motion.exit<IntOffset>()
    val exitFade = Motion.exit<Float>()
    val replaceSlide = Motion.standard<IntOffset>()
    val replaceFade = Motion.standard<Float>()
    val replaceExit = Motion.exit<Float>()
    val density = LocalDensity.current
    val enterPx = with(density) { 24.dp.roundToPx() }
    val exitPx = with(density) { 12.dp.roundToPx() }
    val replacePx = with(density) { 16.dp.roundToPx() }

    LaunchedEffect(Unit) {
        var hideJob: Job? = null
        AppSnackbar.events.collect { text ->
            shown = SnackbarItem(AppSnackbar.nextId(), text)
            visible = true
            // 新条顶掉旧条：旧条本来排着的自动消失要作废，重新按新条计时
            hideJob?.cancel()
            hideJob = launch {
                delay(SnackbarDurationMs)
                visible = false
            }
        }
    }

    AnimatedVisibility(
        visible = visible && shown != null,
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = bottomInset + 12.dp),
        enter = slideInVertically(enterSlide) { enterPx } + fadeIn(enterFade),
        exit = slideOutVertically(exitSlide) { exitPx } + fadeOut(exitFade)
    ) {
        // 用实际可用宽度算上限（而非屏幕标称宽度），横竖屏 / 分屏都贴得住边。
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter
        ) {
            val maxSnackbarWidth = maxWidth - Space.gutter * 2
            AnimatedContent(
                targetState = shown,
                contentAlignment = Alignment.BottomCenter,
                transitionSpec = {
                    ContentTransform(
                        targetContentEnter = slideInVertically(replaceSlide) { replacePx } +
                            fadeIn(replaceFade),
                        initialContentExit = fadeOut(replaceExit),
                        sizeTransform = null
                    )
                },
                label = "snackbarText"
            ) { item ->
                if (item != null) {
                    // 宽度由文字撑开，上限 = 屏宽 − 2 × gutter；不再 fillMaxWidth。
                    FloatingSurface(
                        modifier = Modifier.widthIn(max = maxSnackbarWidth),
                        shape = RoundedCornerShape(Radius.card),
                        shadow = Elevation.panel
                    ) {
                        Text(
                            text = item.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
}
