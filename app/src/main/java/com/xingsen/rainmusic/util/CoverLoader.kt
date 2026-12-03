package com.xingsen.rainmusic.util

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import com.xingsen.rainmusic.R

/** 封面类型：决定加载失败时使用哪张占位图（用户确认三类分别兜底） */
enum class CoverKind {
    SONG, ALBUM, ARTIST
}

@DrawableRes
fun placeholderFor(kind: CoverKind): Int = when (kind) {
    CoverKind.SONG -> R.drawable.placeholder_song
    CoverKind.ALBUM -> R.drawable.placeholder_album
    CoverKind.ARTIST -> R.drawable.placeholder_artist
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
