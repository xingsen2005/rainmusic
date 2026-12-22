package com.xingsen.rainmusic.util

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 播放页配色（规格稿 §23.19 · B11）。
 *
 * ## 底色不再来自取色算法
 *
 * 播放页的底色已经改成「**模糊封面 + 压暗遮罩**」——颜色由封面自己带进来。
 * 再用取色算法算一套"封面色相的淡版底色 + 浓版字色"就成了重复建设：
 * 底色被模糊图取代了，字色算出来（封面色相的"浓"版）落在模糊背景上
 * 并不比纯白更好看。所以现在的分工是：
 *
 * | 位置 | 颜色 |
 * |---|---|
 * | 背景 | 模糊封面图 + [Colors.scrim] 压暗遮罩 |
 * | 正文（曲名、进度条、上一曲/下一曲、播放键、已覆盖歌词） | **主白** [Primary] |
 * | 次要文字（艺名、时间、未覆盖歌词、关闭态快捷按钮） | **次白** [Secondary]（白 72%） |
 * | 白底上的镂空（播放键图标、进度推子、A-B 字母、时间气泡文字） | **墨色** [Ink] |
 *
 * "固定白色"是**两档白**而不是一档：全白会让艺名和曲名抢同一个视觉重心，
 * 次要文字压到 72% 之后层级还在。两档都是纯白不带色相，不跟封面走。
 *
 * ## 遮罩浓度为什么还要跟封面走
 *
 * 模糊之后背景的明暗完全取决于封面本身：一张接近纯白的专辑封面，
 * 白字压在上面是读不出来的。所以遮罩浓度按封面的实际像素算，
 * 保证**次白**（最弱的一档文字）在压暗后的背景上仍达到 [MinContrast]。
 *
 * 取样走 [CoverTint.SampleSide]（24×24）——和 [CoverTint] 同一套采样，
 * 只是输出换成了"固定白色阶 + 一个遮罩浓度"。算法是**纯函数**
 * （[fromPixels] / [scrimForPixel]），可用 JUnit 钉死；只有 [load] 碰 IO。
 */
object PlayerPalette {

    /**
     * 播放页的底色基准：近黑。
     *
     * 模糊封面之下垫着它，遮罩失手（封面极亮时）也只会是一块深色，
     * 不会漏出白底；状态栏那条（AppScaffold 的底色）也用它，
 * 这样顶部那条与页面顶边是同一个颜色，看不出接缝。
     */
    const val Base = 0xFF0E1013.toInt()

    /** 主白：曲名、进度条已播段、上一曲/下一曲、播放键、已覆盖歌词 */
    const val Primary = 0xFFFFFFFF.toInt()

    /** 次白：白 72%。艺名、时间、未覆盖歌词、关闭态快捷按钮 */
    const val Secondary = 0xB8FFFFFF.toInt()

    /** 墨色：白底上的镂空（播放键图标、进度推子、A-B 字母、时间气泡文字） */
    const val Ink = 0xFF101216.toInt()

    /** 正文与背景的最低对比度。WCAG AA 正文要求 4.5:1 */
    const val MinContrast = 4.5f

    /** 遮罩浓度的下限：再低也留这一层，模糊图的色彩不至于糊成一片灰 */
    const val MinScrim = 0.50f

    /** 遮罩浓度的上限：超过这一层封面就完全看不见了 */
    const val MaxScrim = 0.86f

    /**
     * 统计用的缩略图边长：64×64 = 4096 个样本。
     *
     * 为什么不用 [CoverTint.SampleSide] 的 24×24：24 格平均的是**整张封面**的一小块，
     * 一张有大片纯白区域的专辑封面会被稀释成中灰——而背景上真正会露出来的
     * 恰恰是那片白（模糊只做局部平均，几十像素的白块仍然是白的）。
     * 64 格比模糊的窗口还细，能如实反映"这一小块本身有多亮"。
     */
    const val SampleSide = 64

    /**
     * 汇总时取的分位数。
     *
     * 取 98 而不是 90：模糊背景的**局部最亮处**才是白字真正要压住的地方，
     * 而它对应的是封面里成片的亮区；90 分位会漏掉占封面 10% 以内的那片亮区，
     * 白字压上去就只有 3:1 出头。98 分位能让"最亮的那 2%"也基本达标，
     * 又不至于被一个针尖大的高光点拖着整页变黑。
     */
    private const val ScrimPercentile = 0.98f

    /** 次白的不透明度：72%。压到这一档时它与背景的对比度最吃紧，护栏按它算 */
    private const val SecondaryAlpha = 0.72f

    /**
     * 播放页的一套配色。
     *
     * 三个颜色分量都是 **ARGB Int**（不是 `Color`）：纯 JVM 单元测试里
     * `Color` 的成员函数需要 Compose 运行时，核心算法必须保持零 Compose 依赖
     * （同 [CoverTint] 的理由）。
     */
    data class Colors(
        /** 压暗之后的页面底色：模糊封面 + 遮罩的"平均底色"。歌词视口的上下遮罩、状态栏条都用它 */
        val background: Int,
        /** 主白 */
        val lyric: Int,
        /** 次白 */
        val secondary: Int,
        /** 墨色 */
        val ink: Int,
        /** 压暗遮罩的浓度（0..1） */
        val scrim: Float
    ) {
        fun backgroundColor(): Color = Color(background)
        fun lyricColor(): Color = Color(lyric)
        fun secondaryColor(): Color = Color(secondary)
        fun inkColor(): Color = Color(ink)
    }

    /**
     * 没有封面时的配色：近黑底 + 固定白字 + 中等遮罩。
     *
     * 遮罩给 0.62 是折中：占位图本身是黑底浅灰音符（本来就暗），
     * 但它要同时充当播放页的背景层，给一点点遮罩才不会在底栏附近显出一块亮斑。
     */
    fun fixed(): Colors = Colors(
        background = Base,
        lyric = Primary,
        secondary = Secondary,
        ink = Ink,
        scrim = 0.62f
    )

    /**
     * 由一组采样像素产出一套播放页配色。
     *
     * 与 [CoverTint.tintFromPixels] 共用采样，但输出完全换了：
     * 文字色永远是固定的两档白，只有**遮罩浓度**跟着封面走。
     */
    fun fromPixels(pixels: IntArray): Colors {
        val stats = stats(pixels) ?: return fixed()
        return Colors(
            background = composite(stats.meanR, stats.meanG, stats.meanB, stats.scrim),
            lyric = Primary,
            secondary = Secondary,
            ink = Ink,
            scrim = stats.scrim
        )
    }

    /**
     * 采样统计：(平均 RGB, 遮罩浓度)。
     *
     * 遮罩浓度取**每个像素各自所需的最小遮罩**的高分位，而不是平均值：
     * 均值会被大面积的暗部拉低（一张深色封面配一个白色 logo，均值只反映深色部分），
     * 于是 logo 那一块会白得看不清；高分位则保证"画面里最亮的那一片压得住"。
     */
    private data class Stats(
        val meanR: Int,
        val meanG: Int,
        val meanB: Int,
        val scrim: Float
    )

    private fun stats(pixels: IntArray): Stats? {
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0
        val required = FloatArray(pixels.size)
        var n = 0
        for (px in pixels) {
            val alpha = (px ushr 24) and 0xFF
            // 半透明像素（PNG 封面常见）统计进来会把平均色拉偏，整格跳过
            if (alpha < 0x80) continue
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            sumR += r
            sumG += g
            sumB += b
            count++
            required[n++] = scrimForPixel(r, g, b)
        }
        if (count == 0) return null
        // 只排序**用到的前 n 个**：required 是按像素数组开的长度，
        // 尾部还留着 0.0f，直接 sort 全体会把这些 0 排到前面、分位数就取错了。
        val used = required.copyOf(n)
        used.sort()
        val idx = (n * ScrimPercentile).toInt().coerceIn(0, n - 1)
        val p = used[idx]
        return Stats(
            meanR = (sumR / count).toInt(),
            meanG = (sumG / count).toInt(),
            meanB = (sumB / count).toInt(),
            scrim = p.coerceIn(MinScrim, MaxScrim)
        )
    }

    /**
     * 一个像素压暗到**次白仍读得清**所需的最小遮罩浓度。
     *
     * 判据用 WCAG 相对对比度（[CoverTint.contrast]）：背景按黑色遮罩 a 压暗后，
     * 次白（白 72%）叠在它上面，两者的对比度要不低于 [MinContrast]。
     *
     * a 越大背景越暗、次白与它的差距越大，所以从 0 起线性找第一个满足的值即可。
     * 步长 0.02：遮罩浓度的可见差异本来就在 2% 量级，再细只是白烧 CPU。
     */
    fun scrimForPixel(r: Int, g: Int, b: Int): Float {
        var a = 0f
        while (a <= MaxScrim) {
            val br = darken(r, a)
            val bg = darken(g, a)
            val bb = darken(b, a)
            val fr = overlaySecondary(br)
            val fg = overlaySecondary(bg)
            val fb = overlaySecondary(bb)
            val ratio = CoverTint.contrast(
                CoverTint.pack(fr, fg, fb),
                CoverTint.pack(br, bg, bb)
            )
            if (ratio >= MinContrast) return a
            a += 0.02f
        }
        return MaxScrim
    }

    /** 一个通道被黑色遮罩 a 压暗后的值 */
    private fun darken(channel: Int, a: Float): Int =
        (channel * (1f - a)).toInt().coerceIn(0, 255)

    /** 次白（白 72%）叠在背景通道上的值 */
    private fun overlaySecondary(background: Int): Int =
        (SecondaryAlpha * 255f + (1f - SecondaryAlpha) * background).toInt().coerceIn(0, 255)

    /** 平均色被黑色遮罩 a 压暗后的整色 */
    private fun composite(r: Int, g: Int, b: Int, a: Float): Int =
        CoverTint.pack(darken(r, a), darken(g, a), darken(b, a))

    /**
     * 读一张封面的播放页配色。
     *
     * 走 `ContentResolver` 而不是 Coil：这里只要 64×64 个像素，
     * 用 `BitmapFactory` 的 `inSampleSize` 直接跳采样解，比让图片库做一次全尺寸解码便宜得多。
     */
    suspend fun load(context: Context, uri: Uri?): Colors? {
        if (uri == null) return null
        return withContext(Dispatchers.IO) {
            val bitmap = runCatching { decodeSampled(context, uri) }.getOrNull() ?: return@withContext null
            try {
                val side = SampleSide
                val scaled = if (bitmap.width == side && bitmap.height == side) {
                    bitmap
                } else {
                    Bitmap.createScaledBitmap(bitmap, side, side, true)
                }
                val pixels = IntArray(side * side)
                scaled.getPixels(pixels, 0, side, 0, 0, side, side)
                if (scaled !== bitmap) scaled.recycle()
                fromPixels(pixels)
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun decodeSampled(context: Context, uri: Uri): Bitmap? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val side = SampleSide
        while (bounds.outWidth / (sample * 2) >= side * 2 &&
            bounds.outHeight / (sample * 2) >= side * 2
        ) {
            sample *= 2
        }
        val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, options)
        }
    }
}
