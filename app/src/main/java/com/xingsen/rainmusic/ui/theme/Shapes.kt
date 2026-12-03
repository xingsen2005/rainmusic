package com.xingsen.rainmusic.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes

/**
 * 形状 token：Material3 的 5 档形状全部指向 [Radius]，避免各处再散落 magic number。
 *
 * 设计稿的圆角偏大（卡片 20dp、按钮 20dp、胶囊 40dp），所以这里整体上移一档：
 * extraSmall → 封面缩略图，small → 列表内元素，medium → 按钮，large → 卡片，extraLarge → 弹层。
 */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(Radius.cover),
    small = RoundedCornerShape(Radius.small),
    medium = RoundedCornerShape(Radius.button),
    large = RoundedCornerShape(Radius.card),
    extraLarge = RoundedCornerShape(Radius.sheet)
)
