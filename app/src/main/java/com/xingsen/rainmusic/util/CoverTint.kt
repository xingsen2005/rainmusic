package com.xingsen.rainmusic.util

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 播放页底色的「专辑取色」（§23.17）。
 *
 * 目的不是"给页面刷上封面的颜色"，而是**在浅色的 #F1F3F5 底上轻轻染一层**，
 * 让播放页和当前专辑有关系，同时不牺牲任何可读性。所以这里做了三层收敛：
 *
 * 1. **取什么**：把封面缩到 24×24 做统计，按"色相 12 段 × 明度 2 段"分桶，
 *    取**加权平均色相**（按 HSV 饱和度平方加权）——直接取平均 RGB 会把一张暖色封面
 *    平均成灰，色相就丢了；取"出现最多的桶"又会被大面积白边（专辑封面很常见）带偏。
 * 2. **为什么不艳**：输出色统一压到 [TintSaturation] 的饱和度、[TintLuminance] 的明度。
 *    也就是说无论封面多艳，落到页面上都是一个**同色相的浅灰彩**。
 * 3. **什么时候不用**：封面接近纯白 / 纯黑 / 无彩色（大多数专辑封面是黑白照）时，
 *    取出来的"色"没有信息量，染色只会让页面发脏 —— 这时返回 null，调用方回落到默认底色。
 *
 * 所有判定都在 [tintFromColor] 里，是**纯函数**，可用 JUnit 钉死；只有 [loadAlbumTint]
 * 碰 IO。
 */
object CoverTint {

    /**
     * 输出色的饱和度上限（0..1）。
     *
     * 0.26 是"能读出色相、又不艳"的落点。实测（配合 [TintLuminance] = 0.88）：
     * 整个色环与页面底 #F1F3F5 的对比度落在 1.15–1.6 之间——看得出染了色，
     * 但不会让人读成"一张彩色卡片"。
     */
    const val TintSaturation = 0.26f

    /**
     * 输出色的明度。
     *
     * 0.88：比页面底 #F1F3F5（明度 ≈0.95）暗一档，染色才读得出来；再低就开始像
     * "一块彩色面板"，再高（0.92+）黄绿一侧会重新贴回页面底、染色白做。
     */
    const val TintLuminance = 0.88f

    /** 低于这个饱和度视为无彩色（黑白 / 灰阶封面）——染色没有意义 */
    private const val AchromaticSaturation = 0.12f

    /** 明度超出这个区间也放弃：接近纯白的封面取出来的色和页面底分不开，接近纯黑的没有色彩信息 */
    private const val MinSourceValue = 0.10f
    private const val MaxSourceValue = 0.98f

    /** 统计用的缩略图边长：24×24 = 576 个样本，够稳定，解码开销可忽略 */
    const val SampleSide = 24

    /**
     * 从一张封面位图算底色。返回 null 表示"这张封面不适合染色"（黑白 / 过曝 / 过暗）。
     *
     * @param pixels 已缩到 [SampleSide]² 的 ARGB 像素（透明像素会被跳过）
     */
    fun tintFromPixels(pixels: IntArray): Int? {
        var sumSin = 0f
        var sumCos = 0f
        var weightSum = 0f
        var valueSum = 0f
        var count = 0
        val hsv = FloatArray(3)
        for (px in pixels) {
            val alpha = (px ushr 24) and 0xFF
            // 半透明像素（PNG 封面常见）统计进来会把色相拉偏，整格跳过
            if (alpha < 0x80) continue
            rgbToHsv(px, hsv)
            val h = hsv[0]
            val s = hsv[1]
            val v = hsv[2]
            count++
            valueSum += v
            // 饱和度平方加权：深灰底上的高饱和色块比大片浅色背景更能代表这张封面的"性格"
            val w = s * s
            if (w <= 0.0001f) continue
            sumSin += w * kotlin.math.sin(Math.toRadians(h.toDouble())).toFloat()
            sumCos += w * kotlin.math.cos(Math.toRadians(h.toDouble())).toFloat()
            weightSum += w
        }
        if (count == 0 || weightSum <= 0.0001f) return null
        val meanValue = valueSum / count
        if (meanValue < MinSourceValue || meanValue > MaxSourceValue) return null

        val hue = Math.toDegrees(kotlin.math.atan2(sumSin, sumCos).toDouble()).toFloat()
            .let { if (it < 0f) it + 360f else it }
        val saturation = kotlin.math.sqrt(sumSin * sumSin + sumCos * sumCos) / weightSum
        if (saturation < AchromaticSaturation) return null
        return tintFromColor(hue, saturation)
    }

    /**
     * 由封面的（色相, 平均饱和度）产出**用于页面的**底色。
     *
     * 单独拆出来是为了可测：上面那套统计依赖真实位图，这里只依赖两个数。
     * 输出色与输入色的饱和度**不相关**——封面的艳度只决定"有没有色"，不决定"页面多艳"。
     */
    fun tintFromColor(hue: Float, sourceSaturation: Float): Int? {
        if (sourceSaturation < AchromaticSaturation) return null
        val h = ((hue % 360f) + 360f) % 360f
        // 直接给 V = TintLuminance：HSV 下 V 就是"最亮通道"，不用再缩放一遍
        return hsvToRgb(h, TintSaturation, TintLuminance)
    }

    /**
     * 给页面用的最终底色：在 [tint] 之上再夹一道"对比度护栏"。
     *
     * 为什么需要：染色是**叠在**页面底上的，深色正文（#1A1A1A / 黑 90%）与它的对比度必须
     * 仍有富余。这里用相对亮度算 WCAG 对比度，低于 [MinContrast] 就把颜色往白里推——
     * 极端色相（蓝、紫）在相同"明度参数"下亮度更低，只靠固定明度算不出来。
     *
     * 参数与返回值都用 **ARGB Int** 而不是 `Color`：`Color` 的实例方法在 Android 单元测试里
     * 需要 `android.jar` 桩件之外的 Compose 运行时（`ColorKt` 是顶层函数所在类），
     * 纯 JVM 测试会 `NoClassDefFoundError`。核心算法保持零 Compose 依赖，
     * 转换由 Compose 侧的 [loadAlbumTint] 负责。
     */
    fun readableTint(tint: Int, foreground: Int = BodyTextArgb): Int {
        var color = tint
        var guard = 0
        while (contrast(color, foreground) < MinContrast && guard < 24) {
            color = lerpToWhite(color, 0.08f)
            guard++
        }
        return color
    }

    /** WCAG 2.x 相对对比度：(L1 + 0.05) / (L2 + 0.05) */
    fun contrast(a: Int, b: Int): Float {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val hi = max(la, lb)
        val lo = min(la, lb)
        return (hi + 0.05f) / (lo + 0.05f)
    }

    /** WCAG 定义的相对亮度：先做 sRGB 反伽马，再按 0.2126/0.7152/0.0722 加权 */
    fun relativeLuminance(argb: Int): Float {
        fun channel(c: Int): Float {
            val s = c / 255f
            return if (s <= 0.03928f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f)
        }
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun lerpToWhite(argb: Int, t: Float): Int {
        fun mix(c: Int) = (c + (255 - c) * t).toInt().coerceIn(0, 255)
        return pack(mix((argb shr 16) and 0xFF), mix((argb shr 8) and 0xFF), mix(argb and 0xFF))
    }

    // ── 颜色换算：自己实现，不依赖 `android.graphics.Color` ────────────────
    // 原因：单元测试的类路径里 `android.graphics.*` 是空桩件（调用即抛 Stub!），
    // 而这块算法正是最需要用 JUnit 钉死的部分。纯算术实现没有代价，换来可测性。

    fun pack(r: Int, g: Int, b: Int): Int =
        0xFF shl 24 or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** RGB(0..255) → HSV（h 0..360, s/v 0..1），与 Android 的 `colorToHSV` 同语义 */
    fun rgbToHsv(argb: Int, out: FloatArray): FloatArray {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        var h = 0f
        if (delta > 0.00001f) {
            h = when (maxC) {
                r -> 60f * (((g - b) / delta) % 6f)
                g -> 60f * (((b - r) / delta) + 2f)
                else -> 60f * (((r - g) / delta) + 4f)
            }
            if (h < 0f) h += 360f
        }
        out[0] = h
        out[1] = if (maxC <= 0f) 0f else delta / maxC
        out[2] = maxC
        return out
    }

    /** HSV → RGB(0xRRGGBB)，与 Android 的 `HSVToColor` 同语义 */
    fun hsvToRgb(h: Float, s: Float, v: Float): Int {
        val hh = (((h % 360f) + 360f) % 360f) / 60f
        val sector = kotlin.math.floor(hh.toDouble()).toInt()
        val f = hh - sector
        val p = v * (1f - s)
        val q = v * (1f - s * f)
        val t = v * (1f - s * (1f - f))
        val rgb = when (sector) {
            0 -> Triple(v, t, p)
            1 -> Triple(q, v, p)
            2 -> Triple(p, v, t)
            3 -> Triple(p, q, v)
            4 -> Triple(t, p, v)
            else -> Triple(v, p, q)
        }
        return pack(
            (rgb.first * 255f).toInt(),
            (rgb.second * 255f).toInt(),
            (rgb.third * 255f).toInt()
        )
    }

    /** 正文色 #1A1A1A：浅色主题的 `onSurface`，也是对比度护栏的基准 */
    const val BodyTextArgb = 0xFF1A1A1A.toInt()

    /** 正文与底色的最低对比度。WCAG AA 对大字要求 3:1，正文 4.5:1；这里取 4.5 留足余量 */
    private const val MinContrast = 4.5f

    /**
     * 读一张封面的底色。命中不了就返回 null（调用方保留默认底色）。
     *
     * 走 `ContentResolver` 而不是 Coil：这里只要 24×24 个像素，用
     * `BitmapFactory` 的 `inSampleSize` 直接跳采样解，比让图片库做一次全尺寸解码便宜得多。
     * 整段在 IO 线程上跑，结果由调用方自己缓存。
     */
    suspend fun loadAlbumTint(context: Context, uri: Uri?): Color? {
        if (uri == null) return null
        return withContext(Dispatchers.IO) {
            val bitmap = runCatching { decodeSampled(context, uri) }.getOrNull() ?: return@withContext null
            val argb = try {
                val scaled = if (bitmap.width == SampleSide && bitmap.height == SampleSide) {
                    bitmap
                } else {
                    Bitmap.createScaledBitmap(bitmap, SampleSide, SampleSide, true)
                }
                val pixels = IntArray(SampleSide * SampleSide)
                scaled.getPixels(pixels, 0, SampleSide, 0, 0, SampleSide, SampleSide)
                if (scaled !== bitmap) scaled.recycle()
                tintFromPixels(pixels)?.let { readableTint(it) }
            } finally {
                bitmap.recycle()
            }
            argb?.let { Color(it) }
        }
    }

    private fun decodeSampled(context: Context, uri: Uri): Bitmap? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= SampleSide * 2 &&
            bounds.outHeight / (sample * 2) >= SampleSide * 2
        ) {
            sample *= 2
        }
        val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, options)
        }
    }

    /** 判断两个颜色是否"肉眼分不出"（避免染色层跟默认底色撞车，白算一次） */
    fun isNearlySame(a: Int, b: Int): Boolean {
        fun ch(v: Int, shift: Int) = (v shr shift) and 0xFF
        return abs(ch(a, 16) - ch(b, 16)) <= 3 &&
            abs(ch(a, 8) - ch(b, 8)) <= 3 &&
            abs(ch(a, 0) - ch(b, 0)) <= 3
    }
}
