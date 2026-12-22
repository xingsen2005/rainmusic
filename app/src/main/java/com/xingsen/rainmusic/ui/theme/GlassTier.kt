package com.xingsen.rainmusic.ui.theme

/**
 * 材质档 → 玻璃渲染参数的**纯映射**。
 *
 * #### 为什么单独抽一个纯函数
 *
 * 上一版把"哪些档走真折射"写成散落在三个文件里的字面量比较
 * （`GlassSurface` 的 `RefractionMinTier = 3`、`GlassLens` 的 `LensMinTier = 3`），
 * 结果中间档落进语义空洞：**档 2 有面、有亮线、有投影，却被门槛挡在真折射之外**——
 * 既不是纯色板，也不是玻璃。现在这张表是唯一的真相来源：
 * 档位语义、折射强度、模糊强度、面透明度全部由它给出，
 * 渲染层只负责"按表施工"，单测也只需要测这一个函数。
 *
 * #### 五档的连续性
 *
 * | 档 | 模糊 | 折射 | 色散 | 折射量系数 | 折射带系数 | 模糊系数 | 面折算 |
 * |---|---|---|---|---|---|---|---|
 * | 0 关闭 | 否 | 否 | 否 | 0 | 0 | 0 | 1.00（纯色板） |
 * | 1 轻微 | 是 | 否 | 否 | 0 | 0 | 0.45 | 0.68（静态磨砂） |
 * | 2 均衡 | 是 | 是 | 否 | 0.45 | 0.70 | 0.72 | 0.52 |
 * | 3 较多 | 是 | 是 | 是 | 0.72 | 0.85 | 0.88 | 0.42 |
 * | 4 极致 | 是 | 是 | 是 | 1.00 | 1.00 | 1.00 | 0.34 |
 *
 * - **模糊从档 1 就开**：静态磨砂也是玻璃的一种，"有没有模糊"不该和"有没有折射"绑在一起。
 * - **折射从档 2 才开**：折射要 AGSL（API 33+），是这套材质里最贵的一环；
 *   档 2 给它 45% 的强度，作为"从磨砂跨进液态"的门槛价。
 * - **色散从档 3 才开**：色散是纯装饰（RGB 三通道分开偏移），低档位看不清却实打实多花三份采样。
 * - **面折算随档递减**：背后越"真"（模糊 + 折射），面就越要透；
 *   面压太满就什么都看不见了（这是"液态玻璃做出来却像白卡片"的头号原因）。
 */
data class GlassTierSpec(
    /** 材质强度 0..4 */
    val tier: Int,
    /** 要不要真模糊（需要 RenderEffect，API 31+） */
    val blurEnabled: Boolean,
    /** 要不要真折射（需要 AGSL，API 33+） */
    val refractionEnabled: Boolean,
    /** 要不要色散（三通道分开偏移） */
    val chromaticAberration: Boolean,
    /** 折射量系数：乘在调用方给的折射量（像素）上 */
    val refractionAmountFactor: Float,
    /** 折射带宽度系数：乘在调用方给的折射高度上 */
    val refractionHeightFactor: Float,
    /** 模糊半径系数：乘在调用方给的模糊半径上 */
    val blurRadiusFactor: Float,
    /** 有真模糊/折射时，面 alpha 相对主题 token 的折算 */
    val faceScale: Float,
    /**
     * 没有真模糊时（API 24–30 或无采样源），面 alpha 相对主题 token 的折算。
     *
     * **必须接近 1**：没有真模糊兜底时，背后是**清晰**的内容，
     * 面一旦透到 0.9 以下，后面的歌名 / 标题就会以可读的浓度透上来——不是"玻璃"，是"重影"。
     * 这一档的"层次"不靠透，而靠斜射高光 + 颗粒 + 边缘光学件（见 `GlassSurface` 的降级分支）。
     */
    val fallbackFaceScale: Float,
    /** 按下焦散强度系数：乘在主题 token 的 causticAlpha 上 */
    val causticFactor: Float
) {
    companion object {
        /**
         * 档位表。**按档插值到这里必须是连续的**——
         * 用户拖滑块时看到的是"玻璃逐渐变淡"，不是"玻璃突然没了"。
         */
        private val Table: List<GlassTierSpec> = listOf(
            // 档 0：纯色板。什么光学件都不做，三件都要真的"什么都不画"，
            // 否则档 0 与档 1 看不出区别，用户会以为开关坏了。
            GlassTierSpec(
                tier = 0,
                blurEnabled = false,
                refractionEnabled = false,
                chromaticAberration = false,
                refractionAmountFactor = 0f,
                refractionHeightFactor = 0f,
                blurRadiusFactor = 0f,
                faceScale = 1f,
                fallbackFaceScale = 1f,
                causticFactor = 0f
            ),
            // 档 1：静态磨砂。真模糊 + 饱和度提升，但没有折射。
            GlassTierSpec(
                tier = 1,
                blurEnabled = true,
                refractionEnabled = false,
                chromaticAberration = false,
                refractionAmountFactor = 0f,
                refractionHeightFactor = 0f,
                blurRadiusFactor = 0.45f,
                faceScale = 0.68f,
                fallbackFaceScale = 0.97f,
                causticFactor = 0f
            ),
            // 档 2：跨进液态玻璃的门槛价。弱折射、无色散。
            GlassTierSpec(
                tier = 2,
                blurEnabled = true,
                refractionEnabled = true,
                chromaticAberration = false,
                refractionAmountFactor = 0.45f,
                refractionHeightFactor = 0.70f,
                blurRadiusFactor = 0.72f,
                faceScale = 0.52f,
                fallbackFaceScale = 0.965f,
                causticFactor = 0.35f
            ),
            // 档 3：中强度液态玻璃，带色散。
            GlassTierSpec(
                tier = 3,
                blurEnabled = true,
                refractionEnabled = true,
                chromaticAberration = true,
                refractionAmountFactor = 0.72f,
                refractionHeightFactor = 0.85f,
                blurRadiusFactor = 0.88f,
                faceScale = 0.42f,
                fallbackFaceScale = 0.96f,
                causticFactor = 0.70f
            ),
            // 档 4：满配。
            GlassTierSpec(
                tier = 4,
                blurEnabled = true,
                refractionEnabled = true,
                chromaticAberration = true,
                refractionAmountFactor = 1f,
                refractionHeightFactor = 1f,
                blurRadiusFactor = 1f,
                faceScale = 0.34f,
                fallbackFaceScale = 0.955f,
                causticFactor = 1f
            )
        )

        /** 取某一档的规格；越界一律夹到 [0, 4] */
        fun of(tier: Int): GlassTierSpec = Table[tier.coerceIn(0, Table.lastIndex)]
    }
}
