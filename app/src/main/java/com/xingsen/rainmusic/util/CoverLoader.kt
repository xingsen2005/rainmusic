package com.xingsen.rainmusic.util

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import com.xingsen.rainmusic.R
import com.xingsen.rainmusic.ui.theme.Motion

/**
 * 封面类型：决定加载失败时使用哪张占位图（用户确认三类分别兜底）。
 *
 * [SONG_PLAYER] 是**播放页专属**的深色版单曲占位图（§23.19 B11）：
 * 播放页的底色是"模糊封面 + 压暗遮罩"，整体是暗的，
 * 浅色占位图（白底音符）贴在上面会挖出一个亮方块，
 * 歌词页那套白色 UI 也会被它顶得突兀。其它页面继续用原来的浅色版。
 */
enum class CoverKind {
    SONG, ALBUM, ARTIST, SONG_PLAYER
}

@DrawableRes
fun placeholderFor(kind: CoverKind): Int = when (kind) {
    CoverKind.SONG -> R.drawable.placeholder_song
    CoverKind.ALBUM -> R.drawable.placeholder_album
    CoverKind.ARTIST -> R.drawable.placeholder_artist
    CoverKind.SONG_PLAYER -> R.drawable.placeholder_song_player
}

/**
 * 统一封面加载入口。
 *
 * 优先级：歌曲内嵌/专辑 artwork content Uri → 对应占位图。
 * 任何页面不得自行写 Image(painterResource(...)) 硬编码占位判断。
 */
@Composable
fun CoverImage(
    uri: Any?,
    kind: CoverKind,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val placeholder = placeholderFor(kind)
    if (uri == null) {
        Image(
            painter = painterResource(placeholder),
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale
        )
        return
    }

    AsyncImage(
        model = uri,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        error = painterResource(placeholder),
        fallback = painterResource(placeholder)
    )
}

/**
 * 切歌用的封面：**新图就绪之后才交换**，交换过程原地淡入淡出（不位移、不缩放）。
 *
 * 为什么不是"给 `AsyncImage` 开 crossfade"：
 * 1. Coil 2.7 的 `AsyncImage` **没有 `crossfade` 参数**（要构造 `ImageRequest` 或配 `ImageLoader`）；
 * 2. 更关键的是 crossfade 只解决"图已在缓存里"的过渡。新图还没解码完时它照样先显示占位图，
 *    用户看到的还是"白一下再变"——也就是这次要修的"切歌闪屏"。
 *
 * 所以：用一个同尺寸、alpha 0 的 `AsyncImage` 先把新图解码进内存缓存，`onSuccess` 之后
 * 才把显示目标切过去，切换本身再走 160ms 淡出 / 240ms 淡入。预载图必须给**真实尺寸**
 * （`fillMaxSize`），给 1dp 会让 Coil 按 1px 解码，缓存里的东西显示时对不上、等于白载。
 */
@Composable
fun CrossfadeCoverImage(
    uri: Any?,
    kind: CoverKind,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    var shown by remember { mutableStateOf(uri) }
    var pending by remember { mutableStateOf<Any?>(null) }

    LaunchedEffect(uri) {
        if (uri != shown) pending = uri
    }

    // 进出场 spec 在组合期算好：transitionSpec 的 lambda 不是 @Composable 上下文
    val enterFade = Motion.scaled<Float>(240)
    val exitFade = Motion.scaled<Float>(160, easing = Motion.Curve.exit)

    Box(modifier = modifier) {
        val target = pending
        if (target != null) {
            // 预载：alpha 0 但参与测量与解码，成功后才真正换显示目标
            AsyncImage(
                model = target,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().alpha(0f),
                contentScale = contentScale,
                onSuccess = {
                    shown = target
                    if (pending == target) pending = null
                },
                // 解码失败也要切：否则会永远停在上一首的封面上
                onError = {
                    shown = target
                    if (pending == target) pending = null
                }
            )
        }
        AnimatedContent(
            targetState = shown,
            transitionSpec = {
                ContentTransform(
                    targetContentEnter = fadeIn(enterFade),
                    initialContentExit = fadeOut(exitFade),
                    sizeTransform = null
                )
            },
            modifier = Modifier.fillMaxSize(),
            label = "coverSwap"
        ) { shownUri ->
            CoverImage(
                uri = shownUri,
                kind = kind,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale
            )
        }
    }
}
