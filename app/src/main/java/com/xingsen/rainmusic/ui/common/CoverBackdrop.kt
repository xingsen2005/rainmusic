package com.xingsen.rainmusic.ui.common

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ExperimentalGraphicsApi
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.xingsen.rainmusic.ui.common.agsl.AgslPrograms
import com.xingsen.rainmusic.ui.common.agsl.agslBrushPass
import com.xingsen.rainmusic.ui.theme.LocalEffectLevel
import com.xingsen.rainmusic.util.CoverKind
import com.xingsen.rainmusic.util.placeholderFor
import kotlin.random.Random

/**
 * 封面模糊背景（规格稿 §23.19 B11）。
 *
 * ## 三层，从下往上
 *
 * 1. **模糊封面**：解码一张 160px 的小图，整屏放大后自然糊；
 *    API 31+ 再叠一层 GPU 模糊（`Modifier.blur`）把双线性插值的台阶抹平。
 * 2. **压暗 + 渐变**：均匀压暗（浓度由封面自身亮度算出，见
 *    [com.xingsen.rainmusic.util.PlayerPalette]）+ 上下两段渐变换色。
 *    API 33+ 且装饰动效开着时这两层合成**一个** shader 画刷，抖点也一起做掉。
 * 3. **颗粒**：64×64 随机噪声贴图平铺——只在降级路上还需要（那是低版本压带状条纹的
 *    唯一手段），shader 那条路自带抖动。
 *
 * ## 为什么压暗用的是画刷、不是 `RuntimeShaderEffect`
 *
 * 这一层不需要读图层内容：压暗量只跟坐标和封面亮度有关（亮度是 `PlayerPalette` 在
 * Kotlin 里算好的标量）。用 `RuntimeShaderEffect` 就得给整页再录一层离屏，而背景
 * 已经有一层 `Modifier.blur` 的离屏了；用画刷只是在模糊图之上多一次 `drawRect`，
 * 混合结果与原来的两层黑 Box 完全一致。
 *
 * 真折射仍然走既有的 `backdrop`（`GlassSurface`）：自写折射会构成渲染树自引用，
 * 那条路踩过 hwui 递归崩溃，不要再走。
 *
 * ## 解码开销
 *
 * 小图请求让 Coil 只解 160×160，而不是整张专辑原图；放大靠 GPU。
 * 整块背景是静态的，图层纹理会被缓存，切换 Tab 时不会逐帧重算。
 */
@OptIn(ExperimentalGraphicsApi::class)
@Composable
fun CoverBackdrop(
    uri: Any?,
    kind: CoverKind,
    modifier: Modifier = Modifier,
    /** 模糊图之下的底色：封面还没解出来时露出来的颜色 */
    baseColor: Color = Color(0xFF0E1013),
    /** 压暗遮罩浓度（0..1） */
    scrim: Float = 0.62f,
    contentDescription: String? = null
) {
    val context = LocalContext.current
    val placeholder = placeholderFor(kind)

    Box(modifier = modifier.background(baseColor)) {
        // ── ① 模糊封面 ────────────────────────────────────────────────
        // F-06a：优先用 IO 线程预模糊好的 320px 位图（静态内容只糊一次）。
        // 预模糊失败时退回原来的 AsyncImage + Modifier.blur，保证封面/背景不会变空。
        val density = LocalDensity.current
        val configuration = LocalConfiguration.current
        val screenMaxPx = with(density) {
            maxOf(configuration.screenWidthDp, configuration.screenHeightDp).dp.toPx()
        }.coerceAtLeast(1f)
        val blurPx = with(density) { BackdropBlurRadius.toPx() }
        // 先缩放后模糊 ↔ 先模糊后缩放（高斯可交换）：把整屏半径换算回 320px 源图坐标
        val sigmaSrc = (blurPx * BackdropPreBlur.SIDE / screenMaxPx).coerceAtLeast(0.5f)
        val data: Any = uri ?: placeholder
        val cacheKey = "$data|${screenMaxPx.toInt()}|${blurPx.toInt()}"
        var preBlurred by remember(data, cacheKey) {
            mutableStateOf(BackdropPreBlur.cached(cacheKey))
        }
        var preBlurFailed by remember(data, cacheKey) { mutableStateOf(false) }
        LaunchedEffect(data, cacheKey) {
            if (preBlurred != null) return@LaunchedEffect
            val loaded = BackdropPreBlur.load(context, data, cacheKey, sigmaSrc)
            if (loaded != null) preBlurred = loaded else preBlurFailed = true
        }
        val bitmap = preBlurred
        if (bitmap != null) {
            // 居中裁切：方图裁成竖屏比例，放大倍率横竖一致（都是 7.5 倍上下），
            // 糊起来不会有"一边糊一边不糊"的差别
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier.fillMaxSize()
            )
        } else if (preBlurFailed) {
            val request = remember(data) {
                ImageRequest.Builder(context)
                    .data(data)
                    .size(BackdropDecodeSide, BackdropDecodeSide)
                    .scale(Scale.FILL)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (GpuBlurSupported) {
                            // Unbounded：模糊要能采到自身边界之外，
                            // 否则整屏图的四个角会被裁掉一圈、露出底色
                            Modifier.blur(BackdropBlurRadius, BlurredEdgeTreatment.Unbounded)
                        } else {
                            Modifier
                        }
                    )
            )
        }

        // ── ② 压暗 + ③ 上下渐变 ────────────────────────────────────────
        // 这两层原来是分两次全屏 alpha 混合：一层均匀黑（浓度按封面亮度算）、一层四段
        // 纵向渐变。API 33+ 且装饰动效开着时合成**一个** shader 画刷：同一次绘制、
        // 同一个 alpha 混合，顺带把抖动（dither）做进去，8 位色阶在深色渐变上的带状条纹
        // 就压住了——原来那层 64×64 噪声贴图是拿来干这个的，平铺时有可见的重复颗粒。
        //
        // 注意它**不是** `RuntimeShaderEffect`：不需要读图层内容，纯按坐标算黑色 + alpha，
        // 所以挂在模糊封面之上当一次 drawRect 就够，不额外占一层离屏。
        val scrimPass = remember { agslBrushPass(AgslPrograms.BackdropScrim) }
        val decorative = LocalEffectLevel.current.decorative
        val scrimOn = scrimPass != null && scrimPass.available && decorative
        if (scrimOn) {
            Box(
                Modifier.fillMaxSize().drawBehind {
                    // 这层铺满画布，矩形尺寸就是画布尺寸——在绘制 lambda 里取，组合期拿不到
                    val mask = scrimPass.brush(size.width, size.height) { shader ->
                        shader.setFloatUniform("uScrim", scrim)
                        shader.setFloatUniform("uGrad", GradTop, GradBottom, GradTopEnd, GradBottomStart)
                        shader.setFloatUniform("uDither", DitherAmplitude)
                        shader.setFloatUniform("uSeed", NoiseSeed)
                    }
                    if (mask != null) drawRect(brush = mask)
                }
            )
        } else {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim)))
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = GradTop),
                        GradTopEnd to Color.Transparent,
                        GradBottomStart to Color.Transparent,
                        1f to Color.Black.copy(alpha = GradBottom)
                    )
                )
            )
        }

        // ── ④ 颗粒 ────────────────────────────────────────────────────
        // shader 那条路自己带抖动，这层贴图只在降级路（含 API 31–32）上还需要：
        // 那是它压住带状条纹的唯一手段。
        if (!scrimOn) {
            val grain = remember { grainBrush() }
            Box(Modifier.fillMaxSize().drawBehind { drawRect(brush = grain) })
        }
    }
}

/** 顶部渐变浓度：与状态栏那条（同一个底色）接上，看不出接缝 */
private const val GradTop = 0.55f

/** 底部渐变浓度：给底栏胶囊让位，胶囊底下的背景不该比图标还亮 */
private const val GradBottom = 0.50f

/** 顶部渐变收尾位置（占比） */
private const val GradTopEnd = 0.16f

/** 底部渐变起始位置（占比） */
private const val GradBottomStart = 0.76f

/**
 * 抖动振幅（1/255）。8 位色阶的台阶就是 1/255，峰值 ±1.5/255 刚好把台阶揉开；
 * 再往上就开始看得见颗粒（原来那层噪声贴图的 alpha 到了 6/255，观感更脏）。
 */
private const val DitherAmplitude = 3.0f

/** 噪声种子固定：逐帧变就成了雪花屏 */
private const val NoiseSeed = 20261210f

/**
 * 小图解码边长：160px。
 *
 * 越小放大倍数越大、糊得越彻底（160px 铺到 1080 宽是 6.75 倍，
 * 铺到 2400 高是 15 倍），糊得彻底有两条好处：
 * 一是观感上就是"封面被虚化"而不是"封面被拉伸"，二是**背景的局部最亮处会降下来**，
 * 白字压得住（遮罩浓度不用一味加厚，封面颜色也还看得见）。
 */
private const val BackdropDecodeSide = 160

/** GPU 模糊半径：把放大后的插值台阶抹平 */
private val BackdropBlurRadius = 24.dp

/** GPU 模糊要 API 31+（RenderEffect）；低版本只靠"小图放大"那一层 */
private val GpuBlurSupported = Build.VERSION.SDK_INT >= 31

/**
 * 颗粒：一张 64×64 的随机噪声贴图，平铺盖在模糊图上。
 *
 * 为什么需要：模糊图是 8 位色，大片渐变区域会出现**带状条纹**（banding）。
 * 一层极淡的噪声相当于抖动（dither），把条纹打散。
 * alpha 只给到 6/255，肉眼看不出"脏"，条纹没了。
 */
private fun grainBrush(): ShaderBrush {
    val side = 64
    val pixels = IntArray(side * side)
    val rnd = Random(20261210)
    for (i in pixels.indices) {
        val v = rnd.nextInt(0, 256)
        val a = rnd.nextInt(0, 7)
        pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
    }
    val bitmap = Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
    return ShaderBrush(ImageShader(bitmap, TileMode.Repeated, TileMode.Repeated))
}
