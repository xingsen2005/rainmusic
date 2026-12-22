package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.Animatable
import com.xingsen.rainmusic.ui.glass.GlassMotionWhile
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.xingsen.rainmusic.ui.theme.Elevation
import com.xingsen.rainmusic.ui.theme.LocalAppliedDark
import com.xingsen.rainmusic.ui.theme.LocalGlass
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import kotlin.math.PI

/**
 * 对话框按钮的角色：决定配色，也决定排在哪个位置。
 *
 * 与标准稿一一对应：`Primary` 主色实心、`Default` / `Cancel` 灰色、`Destructive` 灰色 + 红字。
 */
enum class AppDialogRole {
    /** 普通：灰色胶囊 */
    Default,

    /** 首选：主色实心胶囊（iOS 26 的蓝色按钮） */
    Primary,

    /** 取消：灰色胶囊；两个按钮时固定在左边、竖排时固定在最后 */
    Cancel,

    /** 危险动作：灰色胶囊 + 红字（**不是**实心红） */
    Destructive,
}

/**
 * 对话框的一个按钮。点了先执行 [onClick]，再关闭对话框（调 `onDismissRequest`）。
 *
 * @param enabled 禁用时压到 45% 不透明度且不响应点按（"确定"要等输入合法时用它）
 */
@Immutable
class AppDialogAction(
    val label: String,
    val role: AppDialogRole = AppDialogRole.Default,
    val enabled: Boolean = true,
    val onClick: () -> Unit = {},
)

/** 对话框配色 */
@Immutable
data class AppDialogColors(
    val container: Color,
    val title: Color,
    val message: Color,
    val button: Color,
    val buttonContent: Color,
    val primary: Color,
    val onPrimary: Color,
    val destructive: Color,
)

/**
 * 对话框的几何与配色（来源：「动效与界面标准」`MochiDialog`，即 iOS 26 的警告框）。
 *
 * 几何只有一条规则：**按钮与卡片同心**。按钮离卡片边 [ButtonInset]、半高 24dp，
 * 所以卡片圆角 = 24 + 14 = [Corner]，按钮的胶囊圆角正好从卡片圆角里"长出来"。
 * 改按钮高度或内缩时圆角跟着变，不要单独写死一个 38dp。
 *
 * 配色不新造 token，全部落在现有色板：
 * - 卡片 = `surface`（浅色白 / 深色 #1B1E22），压在遮罩上刚好浮起来；
 * - 按钮 = `secondaryContainer`（浅色 #E6E8E9 / 深色 #272B30）——这正是全项目"次要按钮"的灰，
 *   对话框按钮不该引入第三档灰；
 * - 危险 = `error`（浅色 #C23538 / 深色 #FF8A80）。
 */
object AppDialogDefaults {
    /** 卡片最大宽度。比屏幕窄一截，警告框才读作"一张卡片"而不是"一层面板" */
    val MaxWidth: Dp = 320.dp

    /** 卡片离屏幕左右的距离：窄屏上也不会顶到边 */
    val ScreenInset: Dp = 36.dp

    /** 按钮离卡片边的距离 */
    val ButtonInset: Dp = 14.dp

    /** 按钮高度 */
    val ButtonHeight: Dp = 48.dp

    /** 按钮间距 */
    val ButtonGap: Dp = 8.dp

    /** 标题 / 正文的左右内边距 */
    val ContentPadding: Dp = 24.dp

    /** 标题、正文、自定义内容之间的行距 */
    val ContentGap: Dp = 8.dp

    /** 正文与按钮之间的空隙 */
    val ActionsTop: Dp = 20.dp

    /** 卡片圆角 = 按钮半高 + 按钮离边（同心，见上） */
    val Corner: Dp = ButtonHeight / 2 + ButtonInset

    /** 对话框按钮按下时每边最多长出多少：警告框按钮又宽又挨着，放大要收着 */
    val ButtonMaxGrow: Dp = 3.dp

    @Composable
    fun colors(
        container: Color = MaterialTheme.colorScheme.surface,
        title: Color = MaterialTheme.colorScheme.onSurface,
        message: Color = MaterialTheme.colorScheme.onSurfaceVariant,
        button: Color = MaterialTheme.colorScheme.secondaryContainer,
        buttonContent: Color = MaterialTheme.colorScheme.onSurface,
        primary: Color = MaterialTheme.colorScheme.primary,
        onPrimary: Color = MaterialTheme.colorScheme.onPrimary,
        destructive: Color = MaterialTheme.colorScheme.error,
    ): AppDialogColors = remember(
        container, title, message, button, buttonContent, primary, onPrimary, destructive
    ) {
        AppDialogColors(
            container = container,
            title = title,
            message = message,
            button = button,
            buttonContent = buttonContent,
            primary = primary,
            onPrimary = onPrimary,
            destructive = destructive,
        )
    }
}

/**
 * 统一的确认对话框。**移植「动效与界面标准」的 `MochiDialog`（iOS 26 警告框）**，
 * 替换掉原先"玻璃卡片 + 底部右对齐 AppButton"的那一版。
 *
 * ## 样子（标准稿 §对话框）
 *
 * - 圆角卡片，标题加粗、说明靠左；最大宽 320dp，离屏幕边 36dp；
 * - 标题 17sp Semibold、正文 15sp / 行高 20sp、按钮 17sp Semibold——按 iOS 警告框的字号，
 *   不是本项目页面的 titleLarge(20sp)：警告框卡片只有 320dp 宽，20sp 标题两行就顶满；
 * - 按钮是**胶囊**：两个时并排、其余竖排；离卡片边 14dp，卡片圆角 = 按钮半高 + 14dp，
 *   两者同心；间距 8dp；
 * - 配色按角色：`Primary` 主色实心、`Default` / `Cancel` 灰底黑字、`Destructive` 灰底红字；
 * - **刻意不做玻璃**：标准稿这一版是 iOS 26 的 alert，压在最上面的模态，文字优先级最高。
 *   背后的页面已经被遮罩压暗，卡片再半透只会让"要按哪个键"变慢。
 *
 * ## 弹出 / 关闭
 *
 * - 出现：1.12 → 1.0，`Pop` 弹簧（response 0.36s、ζ 0.78）；透明度只走前 35% 的进度，
 *   所以"看清了还在落位"，不是整块淡入；
 * - 消失：1.0 → 0.94，`Settle` 弹簧（response 0.28s、临界阻尼）；透明度在前段就退掉
 *   （`smoothstep(0.3, 1, p)`），最后那点收缩是看不见的——**退场绝不拖**；
 * - 遮罩跟着进度走（`LocalGlass.scrim`，浅色 18% / 深色 32%），与弹层同一档；
 *   系统 dim 用 `setDimAmount(0f)` 关掉，否则会叠一层瞬时全黑。
 *
 * 三条曲线来自标准稿的编排档位：位置/尺寸用弹簧、透明度用独立短时长，两者不同步——
 * 同步的话，那个"一边淡一边缩"的中间态会被看得一清二楚，像两段动画。
 *
 * ## 用法约束
 *
 * [visible] 是这套动画的前提：调用方必须**一直组合**这个对话框（不要再用 `if (showX)` 包住），
 * 只翻 [visible]。否则关闭瞬间整个 composable 被移除，退场动画没机会跑。
 * 关闭动画跑完（约 0.28s）才真正撤掉 `Dialog`，这期间内容照常渲染——
 * 正文里如果读了"要关掉的那个状态"，得自己留一份（见 `removingTarget` 那处注释）。
 *
 * @param actions 按钮，**至少一个**。顺序不用管：两个时 `Cancel` 会被排到左边，
 *   竖排时排到最后（iOS 警告框的规矩）
 * @param content 自定义内容（输入框、色盘）。放在说明下方、按钮上方
 * @param dismissOnOutsideTap 点卡片外面是否关闭。默认 `false`（iOS 的警告框也是点了没反应）；
 *   取色器这类"选完才算数"的弹窗传 `true`
 */
@Composable
fun AppDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    actions: List<AppDialogAction>,
    modifier: Modifier = Modifier,
    message: String? = null,
    dismissOnOutsideTap: Boolean = false,
    colors: AppDialogColors = AppDialogDefaults.colors(),
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val dismiss = rememberUpdatedState(onDismissRequest)
    DialogShell(
        visible = visible,
        onDismissRequest = onDismissRequest,
        colors = colors,
        dismissOnOutsideTap = dismissOnOutsideTap,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = AppDialogDefaults.ContentPadding,
                    end = AppDialogDefaults.ContentPadding,
                    top = AppDialogDefaults.ContentPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(AppDialogDefaults.ContentGap),
        ) {
            if (title.isNotEmpty()) {
                Text(
                    text = title,
                    // 17sp Semibold：iOS 警告框的标题档，见文件头
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = colors.title,
                )
            }
            if (message != null) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                    ),
                    color = colors.message,
                )
            }
            content?.invoke(this)
        }
        DialogActions(actions = actions, colors = colors) { action ->
            // 标准稿的关闭契约：先执行按钮自己的动作，再关闭对话框——
            // 反过来（先关再执行）会让调用点读不到"要处理的那个对象"
            action.onClick()
            dismiss.value()
        }
    }
}

/**
 * 底部按钮区。两个按钮并排（各占一半），其余竖排。
 *
 * 排序照 iOS：并排时「取消」在左，竖排时「取消」在最下——不管调用方按什么顺序传进来。
 */
@Composable
private fun DialogActions(
    actions: List<AppDialogAction>,
    colors: AppDialogColors,
    onAction: (AppDialogAction) -> Unit,
) {
    val row = actions.size == 2
    val ordered = if (row) {
        actions.sortedBy { if (it.role == AppDialogRole.Cancel) 0 else 1 }
    } else {
        actions.sortedBy { if (it.role == AppDialogRole.Cancel) 1 else 0 }
    }
    val pad = Modifier.padding(
        start = AppDialogDefaults.ButtonInset,
        end = AppDialogDefaults.ButtonInset,
        top = AppDialogDefaults.ActionsTop,
        bottom = AppDialogDefaults.ButtonInset,
    )
    if (row) {
        Row(
            modifier = pad.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppDialogDefaults.ButtonGap),
        ) {
            ordered.forEach { action ->
                AppDialogButton(
                    action = action,
                    colors = colors,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction(action) },
                )
            }
        }
    } else {
        Column(
            modifier = pad.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppDialogDefaults.ButtonGap),
        ) {
            ordered.forEach { action ->
                AppDialogButton(
                    action = action,
                    colors = colors,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onAction(action) },
                )
            }
        }
    }
}

/**
 * 对话框按钮：胶囊、48dp 高、17sp Semibold。
 *
 * **不复用 [AppButton]**：AppButton 是 44dp + 20dp 圆角 + 五套配色，警告框要的是
 * "48dp 胶囊 + 灰底 / 主色实心 / 红字"这三档——硬套要么给它加一堆参数，
 * 要么把它改成既能当页面按钮又能当胶囊的东西，那个组件就不再有规格了。
 * 但**按压手感沿用同一套**（[rememberButtonPress]）：放大、跟手、指尖高光一致，
 * 只是每边最多长 3dp（按钮又宽又挨着，6dp 会啃掉间距）。
 */
@Composable
private fun AppDialogButton(
    action: AppDialogAction,
    colors: AppDialogColors,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val primary = action.role == AppDialogRole.Primary
    val container = if (primary) colors.primary else colors.button
    val content = when (action.role) {
        AppDialogRole.Primary -> colors.onPrimary
        AppDialogRole.Destructive -> colors.destructive
        else -> colors.buttonContent
    }

    val reduceMotion = LocalReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 减动效时整套形变关掉，只留静态的按下压层（和 AppButton 同一处置）
    val press = rememberButtonPress(
        pressed = pressed && action.enabled,
        enabled = action.enabled && !reduceMotion,
        maxGrow = AppDialogDefaults.ButtonMaxGrow,
    )
    val glowColor = ButtonPressSpec.glowColor(LocalAppliedDark.current)

    Box(
        modifier = modifier
            .height(AppDialogDefaults.ButtonHeight)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = action.enabled,
                onClick = onClick,
            )
            // 形变排在 clip 之前：按下放大要能画到按钮原尺寸之外
            .buttonPress(press, enabled = action.enabled && !reduceMotion)
            .clip(CircleShape)
            .background(container)
            // 高光 + 压层画在底色之上、文字之下；两个浓度在绘制期读，拖手指时不重组
            .drawBehind {
                val k = if (reduceMotion) {
                    if (pressed && action.enabled) 1f else 0f
                } else {
                    press.pressAmount
                }
                if (k > 0.01f) drawRect(content.copy(alpha = 0.08f * k))
                drawButtonPressGlow(press, glowColor)
            }
            .alpha(if (action.enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = action.label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 遮罩 + 卡片外壳。
 *
 * 一个 `presence` 进度（0..1）同时驱动遮罩浓度与卡片缩放，**不是两条独立动画**：
 * 分成两条就会出现"卡片已经到位、遮罩还在淡"的错位。
 */
@Composable
private fun DialogShell(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    colors: AppDialogColors,
    dismissOnOutsideTap: Boolean,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)
    val currentVisible by rememberUpdatedState(visible)
    val reduce = LocalReduceMotion.current

    var mounted by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val presence = remember { Animatable(0f) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(visible) {
        if (visible) {
            // 页面上原来聚焦的输入框先放掉：不然对话框关掉后焦点回到它身上、键盘又弹出来
            focus.clearFocus(force = true)
            val fresh = !mounted || presence.value <= 0.001f
            mounted = true
            closing = false
            if (reduce) {
                presence.snapTo(1f)
                return@LaunchedEffect
            }
            if (fresh) {
                presence.snapTo(0f)
                // 新建的 Dialog 窗口第一帧常被窗口挂载吞掉：先让一帧过去再起动画，
                // 否则 1.12 的起始尺寸永远看不见，读起来是"啪一下出现"
                withFrameNanos { }
            }
            presence.animateTo(1f, popSpec())
        } else if (mounted) {
            // 对话框里有输入框时，关掉的同时收起键盘（iOS 的做法）
            keyboard?.hide()
            closing = true
            if (reduce) presence.snapTo(0f) else presence.animateTo(0f, settleSpec())
            // 动画跑完才撤窗口：提前置 false 会把正在淡出的卡片一起抽走
            mounted = false
        }
    }

    // 进出场期间玻璃走运动档（见 GlassMotion）：只在动画起止时翻转，不会每帧重组
    GlassMotionWhile(mounted && presence.isRunning)

    if (!mounted) return

    Dialog(
        onDismissRequest = currentOnDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // 两处系统默认都要关掉，否则会把我们自己的进出场盖掉：
        // 1. 系统 dim 是瞬时的——留着它等于遮罩"啪"一下全黑；
        // 2. 对话框主题自带一个窗口级的淡入（`Animation.DeviceDefault.Dialog`）——
        //    留着它，卡片会"原尺寸半透明地淡进来"，我们 1.12 → 1 的弹出被这层淡入吃掉。
        val view = LocalView.current
        LaunchedEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.apply {
                setDimAmount(0f)
                setWindowAnimations(0)
            }
        }

        // 卡片的窗口坐标：只有"点在卡片外面"才算点外面（遮罩这层盖满全屏，自己判不了）
        val card = remember { floatArrayOf(0f, 0f, 0f, 0f) }
        val scrimColor = LocalGlass.current.scrim

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val a = AppDialogMotion.scrim(presence.value)
                    if (a > 0f) drawRect(scrimColor, alpha = a)
                }
                // 点外面关闭：只在开启时挂手势，且**不消费**任何事件（按钮、滚动照常工作）
                .then(
                    if (dismissOnOutsideTap) {
                        Modifier.pointerInput(currentVisible) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val p = down.position
                                val outside = p.x < card[0] || p.y < card[1] ||
                                    p.x > card[2] || p.y > card[3]
                                val up = waitForUpOrCancellation()
                                if (up != null && outside && currentVisible) currentOnDismiss()
                            }
                        }
                    } else {
                        Modifier
                    }
                )
                // 让出状态栏 / 导航栏，并在键盘弹出时把卡片顶到键盘上方居中
                .systemBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            val shape = remember { RoundedCornerShape(AppDialogDefaults.Corner) }
            Column(
                modifier = modifier
                    .padding(horizontal = AppDialogDefaults.ScreenInset)
                    .widthIn(max = AppDialogDefaults.MaxWidth)
                    .fillMaxWidth()
                    .onGloballyPositioned {
                        val b = it.boundsInRoot()
                        card[0] = b.left
                        card[1] = b.top
                        card[2] = b.right
                        card[3] = b.bottom
                    }
                    .graphicsLayer {
                        val p = presence.value
                        val s = AppDialogMotion.scale(closing, p)
                        scaleX = s
                        scaleY = s
                        alpha = AppDialogMotion.alpha(closing, p)
                        transformOrigin = TransformOrigin.Center
                    }
                    // 卡片不裁切：按钮按下放大时可以探出卡片一点（和别处的按钮一样）
                    .shadow(elevation = Elevation.card, shape = shape, clip = false)
                    .background(colors.container, shape),
            ) {
                content()
            }
        }
    }
}

/**
 * 对话框进出场的纯函数部分（缩放 / 透明度 / 遮罩），抽出来给 JVM 单测覆盖。
 *
 * 三条都取自标准稿的 `MochiDialog`：
 * - 出现 1.12 → 1、消失 1 → 0.94（**放大着来、缩着走**，正好相反）；
 * - 透明度不跟弹簧走，只取进度的一段：进场 0~35%、退场 30%~100%。
 *   所以进场"看得见它在落位"，退场"前段就退干净"。
 *
 * 量纲/方向写错的后果和按钮按压一样：不报错、不崩溃，只是"没有弹出感"。
 */
internal object AppDialogMotion {
    /** 出现时的起始缩放 */
    const val EnterScale = 1.12f

    /** 消失时的终点缩放 */
    const val ExitScale = 0.94f

    /** 卡片缩放：进场从 [EnterScale]、退场从 1 收到 [ExitScale] */
    fun scale(closing: Boolean, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        val from = if (closing) ExitScale else EnterScale
        return from + (1f - from) * p
    }

    /** 卡片透明度：进场只走前 35%，退场前段就退掉 */
    fun alpha(closing: Boolean, progress: Float): Float =
        if (closing) ramp(0.3f, 1f, progress) else ramp(0f, 0.35f, progress)

    /**
     * smoothstep（两端平滑的 0..1 映射）。
     *
     * 不用同包 `CounterText.kt` 里那个同名工具：那个文件带着 Compose 的静态初始化，
     * 纯 JVM 单测碰到它会 `NoClassDefFoundError`。这几行是纯算术，就地写一份更独立。
     */
    private fun ramp(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** 遮罩浓度 0..1：整段跟着进度，进场时就压暗 */
    fun scrim(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** 标准稿的 `token(response, damping)`：`stiffness = (2π / response)²` */
    fun stiffnessFor(responseSeconds: Float): Float {
        val omega = 2f * PI.toFloat() / responseSeconds
        return omega * omega
    }
}

/** 小浮层弹出：response 0.36s、阻尼比 0.78（约 1% 过冲） */
private fun popSpec(): SpringSpec<Float> =
    SpringSpec(dampingRatio = 0.78f, stiffness = AppDialogMotion.stiffnessFor(0.36f), visibilityThreshold = 5e-4f)

/** 收起与落定：response 0.28s、临界阻尼（不过冲，退场不晃） */
private fun settleSpec(): SpringSpec<Float> =
    SpringSpec(dampingRatio = 1f, stiffness = AppDialogMotion.stiffnessFor(0.28f), visibilityThreshold = 5e-4f)
