package com.xingsen.rainmusic.ui.common

import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import com.xingsen.rainmusic.ui.theme.LocalReduceMotion
import com.xingsen.rainmusic.ui.theme.Motion

/**
 * 列表项动效的统一入口：出现淡入、位移平滑、消失淡出。
 *
 * 注意 receiver 是 [LazyItemScope]：`animateItem` 是这一作用域的成员，
 * 换句话说这类动画**只可能在 Lazy 列表里成立**，写成普通 `Modifier` 扩展编译不过。
 *
 * 为什么不直接在页面里写 `animateItem()`：
 * 1. 要错峰——整表重排时所有行同时起步会糊成一片，看不出"谁移动了"；
 * 2. 要跟 token 走——默认值是 `spring(StiffnessMediumLow)`，收尾比强调曲线黏，长列表上明显；
 * 3. 要兜底减动效——`animateItem` 的淡入淡出不受 [Motion] 的开关控制。
 *
 * [index] 只用来算错峰延迟，封顶 8 行（160ms）。631 首的列表若按 index * 20ms 累加，
 * 末尾的行要等 12 秒才动，那不是动效是故障。
 */
@Composable
fun LazyItemScope.animateListItem(index: Int, animated: Boolean = true): Modifier {
    // animated = false：三个 spec 全关，等于"这一帧不算动画"。
    // 用在"刚从别的 Tab 切回来"的第一帧——Tab 切换会重建组合，列表项算"首次出现"，
    // 于是 animateItem 的淡入会把当屏所有行重播一次（用户看到的就是"切回来列表闪了一下"）。
    // 注意不能传 snap()：snap 仍然是一次动画，`null` 才是"不参与动画"。
    if (!animated) return Modifier.animateItem(null, null, null)
    val stagger = index.coerceAtMost(8) * Motion.staggerMillis
    return Modifier.animateItem(
        fadeInSpec = Motion.standard<Float>(stagger),
        placementSpec = Motion.standard<IntOffset>(stagger),
        // 消失不给错峰：已经离开的那一项要先腾出位置，其余行的移动才有意义
        fadeOutSpec = Motion.exit<Float>()
    )
}

/** 不需要错峰的场景（网格、短列表） */
@Composable
fun LazyItemScope.animateListItem(): Modifier = Modifier.animateItem(
    fadeInSpec = Motion.standard<Float>(),
    placementSpec = Motion.standard<IntOffset>(),
    fadeOutSpec = Motion.exit<Float>()
)

/**
 * 拖拽重排时"其它行让位"的位移规格：固定 180ms，且**不带错峰**。
 *
 * 不复用 [animateListItem] 有两个原因：
 * 1. 让位必须是 180ms（需求指定）。`Motion.standard` 是 240ms，长按拖拽时每一格都比手指慢半拍；
 * 2. 错峰在这里有害——手指往下推，下面的行应该**立刻**一起让开，
 *    逐行延迟会让人误以为列表卡了。
 *
 * 淡入淡出也不给：重排只是位置变化，行本身没进出。
 */
@Composable
fun LazyItemScope.animateReorderItem(): Modifier =
    Modifier.animateItem(
        fadeInSpec = null,
        placementSpec = Motion.scaled(180, easing = Motion.Curve.emphasized),
        fadeOutSpec = null
    )
