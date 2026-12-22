package com.xingsen.rainmusic.data

import androidx.annotation.StringRes
import com.xingsen.rainmusic.R

/**
 * 「高级视觉动效」里的**动画**档位。**只有 5 档，不允许无级调节**——
 * 动画是全局手感，连续可调只会让人反复试"再往右一点会不会更好"，
 * 而且每一档背后挂的是一整套参数（时长、装饰），中间值没有定义。
 *
 * **动画档与材质档是两个独立的枚举**（见 [MaterialLevel]）：动画档说的是"动多久、要不要装饰动效"，
 * 材质档说的是"玻璃有多真"。曾经两者共用一个枚举、用 `ordinal` 兼任"材质强度"，
 * 结果中间档（`ordinal = 2`）落进一个语义空洞——有面、有亮线、有投影，却没有折射，
 * 看上去像"玻璃突然没了"。档位必须各自连续。
 *
 * | 档位 | 时长系数 | 装饰性动效 | 说明 |
 * |---|---|---|---|
 * | 关闭 | 0 | 无 | 等价于系统的"移除动画" |
 * | 较少 | 0.55 | 无 | 只留必要的过渡，快 |
 * | 均衡 | 0.82 | 有 | 第一档"完整"的观感 |
 * | 较多 | 0.93 | 有 | 接近极致，节奏略紧 |
 * | 极致 | 1.00 | 有 | 今天的全量效果 |
 *
 * 装饰性动效 = 收藏红心撒出的 8 个点、主题切换的圆形扩散、均衡器跳动条（无限动画）、
 * 列表批量出现的错峰。这些不做也不影响"看懂发生了什么"，所以在低档位关掉。
 */
enum class EffectLevel(
    @param:StringRes val labelRes: Int,
    /**
     * 动画时长系数。直接乘进 Compose 的 `MotionDurationScale`，
     * 于是 `tween` / `spring` / `animate*AsState` / `AnimatedContent` 全都会跟着变——
     * 这也是唯一能让"整个软件"都受控的办法（逐处改 duration 必然漏）。
     */
    val durationScale: Float,
    /** 是否启用装饰性动效（见类注释） */
    val decorative: Boolean
) {
    OFF(R.string.visual_level_off, 0f, false),
    LESS(R.string.visual_level_less, 0.55f, false),
    BALANCED(R.string.visual_level_balanced, 0.82f, true),
    MORE(R.string.visual_level_more, 0.93f, true),
    EXTREME(R.string.visual_level_extreme, 1f, true);

    companion object {
        /** 空值/脏值一律回落到 [EXTREME]：先有存档、后加档位时不该出现"设了变没设" */
        fun fromName(raw: String?): EffectLevel =
            raw?.let { name -> entries.firstOrNull { it.name == name } } ?: EXTREME
    }
}

/**
 * 材质档（设置 → 高级视觉动效 → 材质效果，5 档）。
 *
 * #### 为什么必须与 [EffectLevel] 分开
 *
 * 两者回答的是两个不同的问题：
 * - 动画档：这一档"动多久、要不要装饰动效"；
 * - 材质档：这一档"玻璃有多真"（有没有真模糊、有没有真折射、有没有色散）。
 *
 * 共用一个枚举时，材质强度只能取 `ordinal`，于是**档位 2 变成语义空洞**：
 * 它有 0.99 的面 alpha、0.5dp 亮线、0.55 投影、0.6 的折射环系数，
 * 却被"折射门槛 = 3"挡在真折射之外——看上去既不是纯色板，也不是玻璃。
 * 用户拖滑块时看到的是"玻璃突然没了"，而不是"玻璃逐渐变淡"。
 *
 * #### 五档的语义（连续，无空洞）
 *
 * | 档 | 材质强度 | 实际长相 |
 * |---|---|---|
 * | 关闭 | 0 | 纯色板：没有亮线 / 高光 / 投影 / 折射 |
 * | 轻微 | 1 | 静态磨砂：真模糊 + 饱和度提升，**没有折射** |
 * | 均衡 | 2 | 低强度液态玻璃：折射量 45%、折射带 70%，**无色散** |
 * | 较多 | 3 | 中强度液态玻璃：折射量 72%，带色散 |
 * | 极致 | 4 | 满配液态玻璃：折射量 100%、带色散、面最透 |
 *
 * 从"静态磨砂"到"液态玻璃"只在**档 1 → 档 2** 这一步发生，是有意的：
 * 那是材质语言的切换点（从"磨砂片"变成"会掰弯背景的玻璃"），
 * 再往后三档都是同一套光学件的强弱连续变化。
 *
 * **默认「极致」**：用户指定过极致就是今天这套观感，往下每一档都是它的子集。
 */
enum class MaterialLevel(
    @param:StringRes val labelRes: Int,
    /** 材质强度 0..4：0 = 纯色板，4 = 满配液态玻璃 */
    val tier: Int
) {
    OFF(R.string.visual_level_off, 0),
    SOFT(R.string.visual_level_less, 1),
    BALANCED(R.string.visual_level_balanced, 2),
    RICH(R.string.visual_level_more, 3),
    EXTREME(R.string.visual_level_extreme, 4);

    companion object {
        /**
         * 读存档。**必须兼容旧值**：上一版材质档存的是 [EffectLevel] 的名字
         * （`OFF` / `LESS` / `BALANCED` / `MORE` / `EXTREME`），
         * 旧存档里可能还有 `LESS` / `MORE` 这两个新枚举里没有的名字。
         * 直接按新名字查表会把老用户 silently 弹回极致，所以这里显式映射。
         */
        fun fromName(raw: String?): MaterialLevel = when (raw) {
            "OFF" -> OFF
            "LESS", "SOFT" -> SOFT
            "BALANCED" -> BALANCED
            "MORE", "RICH" -> RICH
            // 旧存档的 `EXTREME`、以及一切认不出来的值 → 极致（默认档）
            else -> EXTREME
        }
    }
}

/**
 * 两项档位的组合。合成一个 data class 而不是两个独立字段：
 * 设置页要一次读全，分两次订阅会让两个滑块的重组时机不同步。
 */
data class VisualEffectConfig(
    val animation: EffectLevel = EffectLevel.EXTREME,
    val material: MaterialLevel = MaterialLevel.EXTREME
) {
    companion object {
        val Default = VisualEffectConfig()
    }
}
