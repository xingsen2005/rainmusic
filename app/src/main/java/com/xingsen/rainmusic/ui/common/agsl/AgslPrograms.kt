package com.xingsen.rainmusic.ui.common.agsl

/**
 * 每个新增 AGSL program 在这里登记一条。
 *
 * 登记进来的东西有两个消费者：绘制期（`AGSL_*` 常量被各自的组件引用）和启动期自检
 * （[agslSelfCheck] 按 [uniforms] 把每个 uniform 都设一遍）。**新增 program 必须同时
 * 补 [uniforms]**——自检的价值全在这张表上：uniform 名拼错、类型/个数不对、
 * 被 AGSL 编译器优化掉，都只有设一次才会暴露。
 *
 * @param uniforms 自检要设的 uniform（名字 + 值）。`content` 由框架绑定，不要写进来；
 *   `uSize` 由 [AgslPass.bind] 统一设，也不要写进来。
 */
internal class AgslProgramSpec(
    val key: String,
    val source: String,
    val uniforms: List<Pair<String, FloatArray>>
)

/**
 * 新增的 AGSL program 清单。
 *
 * 自研玻璃引擎那 4 个 program（`ui/glass/engine/LiquidShaders.kt`）不在这里：
 * 它们由 `LiquidNode` 自己持有实例，且已经有真机在跑；本期新增的才需要在这里登记。
 */
internal object AgslPrograms {

    /** 播放页封面飞入：沿运动方向的轻微拉伸 + 边缘内收（`ui/player/PlayerMorph.kt`） */
    const val CoverPinchKey = "cover-pinch"

    val CoverPinch = AgslProgramSpec(
        key = CoverPinchKey,
        source = COVER_PINCH_AGSL,
        uniforms = listOf(
            "uVel" to floatArrayOf(0.6f, -0.8f),
            "uPinch" to floatArrayOf(0.5f)
        )
    )

    /** 滑块已填充段：纵向受光，让 8dp 轨道看起来有厚度（`ui/common/RnSlider.kt`、`StepSlider.kt`） */
    const val SliderFillKey = "slider-fill"

    val SliderFill = AgslProgramSpec(
        key = SliderFillKey,
        source = SLIDER_FILL_AGSL,
        uniforms = listOf(
            "uColor" to floatArrayOf(0.2f, 0.5f, 0.9f, 1f),
            "uSheen" to floatArrayOf(0.8f)
        )
    )

    /** 播放页背景：把均匀压暗 + 上下渐变 + 抖动合成一个遮罩（`ui/common/CoverBackdrop.kt`） */
    const val BackdropScrimKey = "backdrop-scrim"

    val BackdropScrim = AgslProgramSpec(
        key = BackdropScrimKey,
        source = BACKDROP_SCRIM_AGSL,
        uniforms = listOf(
            "uScrim" to floatArrayOf(0.62f),
            "uGrad" to floatArrayOf(0.55f, 0.50f, 0.16f, 0.76f),
            // 与 CoverBackdrop.DitherAmplitude 同值：自检只验证"这个 uniform 收得下"，
            // 具体数值由绘制期覆盖
            "uDither" to floatArrayOf(3f),            "uSeed" to floatArrayOf(20261210f)
        )
    )

    /** 自检遍历顺序即此顺序 */
    val all: List<AgslProgramSpec> = listOf(CoverPinch, SliderFill, BackdropScrim)
}

/**
 * 封面飞入的液态拉伸。
 *
 * - `uVel`：`from → to` 的位移归一化后的方向；挪得比 1px 还少时调用方传 `(0, 0)`。
 * - `uPinch`：形变强度 `1 - progress`，落到 0.004 以下时调用方**摘掉 effect**，
 *   保证落地那一帧逐像素等于静止封面。
 *
 * 位移量按 `r²` 加权：中心不动、越靠边缘越明显，读起来是"被速度拉了一下"而不是整张图平移。
 * 采样坐标必须 `clamp` 在图层内——越界会把图层外的透明黑吃进边缘，出现黑边。
 */
internal const val COVER_PINCH_AGSL = """
uniform shader content;
uniform float2 uSize;
uniform float2 uVel;
uniform float uPinch;

half4 main(float2 c) {
    float2 n = c / max(uSize, float2(1.0)) * 2.0 - 1.0;
    float r2 = dot(n, n);
    float2 q = c - uVel * uPinch * uSize.x * 0.03 * r2;
    return content.eval(clamp(q, float2(0.5), uSize - 0.5));
}
"""

/**
 * 滑块已填充段：一个"圆柱受光"的填充色，替代原来的纯色 `drawRoundRect(color = active)`。
 *
 * - `uColor`：主色（sRGB 直传，与 Compose 的 `drawRect(color=)` 同一条路径）。
 * - `uSheen`：纵向明暗强度 0..1。轨道只有 8dp 高，靠它给出"玻璃棒"的厚度感：
 *   上三分之一提亮、下缘压暗，静止时也成立。
 *
 * **刻意不做"前沿弯月高光"**：推子的圆心正好落在填充前沿，`Size.seekThumb / 2 = 7dp`
 * 的推子会把前沿 7dp 内的一切盖住——画在那里等于白画。要发光只能放在推子**左侧**，
 * 那就成了一块会随拖动跑的亮斑，反而比现在的推子更抢戏。
 *
 * 坐标：调用方必须用 `translate { }` 把矩形挪到原点再画（见 [AgslBrushPass]），
 * 所以这里 `c` 就是矩形局部坐标，`uSize` 就是矩形尺寸。
 */
internal const val SLIDER_FILL_AGSL = """
uniform float2 uSize;
uniform float4 uColor;
uniform float uSheen;

half4 main(float2 c) {
    float h = max(uSize.y, 1.0);
    float v = c.y / h;                       // 0 = 上缘，1 = 下缘
    // 上三分之一提亮（+0.10）、下缘压暗（-0.12）：正负都有，均值接近 0，
    // 整条不会比原来的纯色更亮或更暗。smoothstep 的两个边界必须从小写到大——
    // 反过来写（edge0 > edge1）在 GLSL（以及 SkSL）里是未定义行为，编译器不给提示。
    float lift = 0.10 * (1.0 - smoothstep(0.0, 0.55, v))
               - 0.12 * smoothstep(0.45, 1.0, v);
    float3 rgb = clamp(uColor.rgb * (1.0 + lift * uSheen), 0.0, 1.0);
    // main 的返回值按**预乘 alpha** 解释：颜色分量要自己乘上 alpha
    return half4(half3(rgb * uColor.a), uColor.a);
}
"""

/**
 * 播放页背景的压暗层：把原来**两层全屏 Box**（均匀黑 + 上下渐变）合成一个矩形。
 *
 * 它不需要 `content`：纯按坐标算颜色，所以用画刷（[AgslBrushPass]）画在模糊封面之上，
 * 而不是 `RuntimeShaderEffect`。这样少一层离屏——背景本来就有一层 `Modifier.blur` 的
 * 离屏录入了，再挂 effect 就是第三层。
 *
 * - `uScrim`：均匀压暗 0..0.85（对应原 `Box(color = Black.copy(alpha = scrim))`）。
 * - `uGrad`：顶部浓度 / 底部浓度 / 顶部收尾比例 / 底部起始比例。
 * - `uDither`：有序抖动的振幅（1/255）。8 位色在大片渐变上会出带状条纹，抖动打散它。
 * - `uSeed`：噪声种子，**固定值**（逐帧变就成了雪花屏）。
 *
 * 输出是**要盖上去的黑色 + 它的 alpha**（`premultiplied` 无所谓：黑的三分量是 0），
 * 交给正常的 `SrcOver` 混合，和原来两层黑色 Box 的合成结果一致。
 */
internal const val BACKDROP_SCRIM_AGSL = """
uniform float2 uSize;
uniform float uScrim;
uniform float uDither;
uniform float uSeed;
uniform float4 uGrad;

// 逐像素哈希：抖动要的是"每个像素一个稳定的偏移"，逐像素随机就是最直接的做法
// （原来那层 64×64 噪声贴图也是逐像素随机，只是被平铺、能看出重复）
float hash(float2 p) {
    p = fract(p * float2(443.897, 441.423) + uSeed);
    p += dot(p, p.yx + 19.19);
    return fract((p.x + p.y) * p.x);
}

half4 main(float2 c) {
    float t = c.y / max(uSize.y, 1.0);
    // 两段**线性**斜坡，和原来 Brush.verticalGradient 的四段停靠点一一对应：
    // 顶部 t=0 时 uGrad.x，到 uGrad.z 处收到 0；底部从 uGrad.w 起升到 uGrad.y。
    // 这里故意不用 smoothstep——换了曲线就跟改动前的截图对不上了。
    float g = uGrad.x * clamp(1.0 - t / max(uGrad.z, 0.001), 0.0, 1.0)
            + uGrad.y * clamp((t - uGrad.w) / max(1.0 - uGrad.w, 0.001), 0.0, 1.0);
    // 原来是一层均匀黑 + 一层渐变**先后两次** SrcOver，等效于单层 alpha =
    // 1-(1-a)(1-b)。直接相加会压过头（0.62 与 0.55 相加就顶满，暗成纯黑）。
    float a = 1.0 - (1.0 - uScrim) * (1.0 - g);
    // 抖动只动 alpha：黑色（预乘后仍是 0）的颜色分量无处可抖
    float n = (hash(c) - 0.5) * uDither * (1.0 / 255.0);
    return half4(half3(0.0), clamp(a + n, 0.0, 1.0));
}
"""
