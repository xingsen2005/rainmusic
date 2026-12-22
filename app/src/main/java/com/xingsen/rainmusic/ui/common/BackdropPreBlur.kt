package com.xingsen.rainmusic.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 播放页背景的**预模糊位图缓存**（F-06a）。
 *
 * 原来 `CoverBackdrop` 在组合里挂 `Modifier.blur(24.dp)`：整页内容每帧都会被
 * `mochiLayerBackdrop` 重录，RenderEffect 的高斯模糊也跟着每帧重跑。这里在 IO 线程
 * 把 160px 源图放大到 320px、按等价的 σ 用三次盒式模糊（逼近高斯）预糊一次，结果
 * 放进一个只有几张图的 LRU；绘制期只画一张位图，不再创建 RenderEffect。
 *
 * 等价性：Compose 的 `Modifier.blur(radius)` 是在**放大到整屏之后**按半径
 * `24dp × density` 做像素模糊。对图像先缩放再模糊与先模糊再缩放在高斯下等价，
 * 所以把整屏半径换算回 320px 源图坐标：
 *
 *     σ_src = (24dp × density) / (max(屏宽, 屏高) / 320)
 *
 * 三次半径 r 的盒式模糊总 σ ≈ sqrt(3 × ((2r+1)² − 1) / 12)，反解 r 即可。
 * 边缘按 clamp 采样，与 `BlurredEdgeTreatment.Unbounded` 的边界延伸一致。
 *
 * 加载失败返回 null，调用方退回原来的 `AsyncImage + Modifier.blur` 路径，
 * 不会因为预模糊失败而丢封面。
 */
internal object BackdropPreBlur {

    /** 预模糊源图边长：报告指定的 320px（显示端仍用 FilterQuality.Low 放大） */
    const val SIDE = 320

    /** 同时缓存几张（播放页封面 + 上一首/占位图） */
    private const val CACHE_ENTRIES = 4

    private val cache = LruCache<String, ImageBitmap>(CACHE_ENTRIES)

    fun cached(key: String): ImageBitmap? = cache.get(key)

    /**
     * 在 Coil 的 IO 调度上解码 + 预模糊，结果写入缓存。
     *
     * @param data 与 `CoverBackdrop` 的 `AsyncImage` 相同的数据（uri 或占位图资源 ID）
     * @param key 缓存键（uri / 占位图 / 屏幕尺寸 / 模糊半径一起决定）
     * @param sigmaSrc 320px 源图坐标下的高斯 σ（px）
     */
    suspend fun load(
        context: Context,
        data: Any,
        key: String,
        sigmaSrc: Float
    ): ImageBitmap? {
        cached(key)?.let { return it }
        return try {
            val request = ImageRequest.Builder(context)
                .data(data)
                .size(SIDE, SIDE)
                .scale(Scale.FILL)
                // 模糊要读像素：硬件位图不能 getPixels
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request)
            val drawable = (result as? SuccessResult)?.drawable ?: return null
            // 解码完成后的位图转换 + 模糊不能落在主线程（LaunchedEffect 默认 Main）
            withContext(Dispatchers.Default) {
                val source = drawable.toSoftwareBitmap() ?: return@withContext null
                val blurred = boxBlur(source, sigmaSrc)
                val image = blurred.asImageBitmap()
                cache.put(key, image)
                image
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 布局被取消 / 解码失败 / OOM 都退回旧路径，绝不让背景变空
            null
        }
    }

    private fun Drawable.toSoftwareBitmap(): Bitmap? {
        if (this is BitmapDrawable) {
            val b = bitmap ?: return null
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                b.config != Bitmap.Config.HARDWARE
            ) {
                return b
            }
            return b.copy(Bitmap.Config.ARGB_8888, false)
        }
        val w = intrinsicWidth.coerceAtLeast(1)
        val h = intrinsicHeight.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        setBounds(0, 0, w, h)
        draw(canvas)
        return out
    }

    /**
     * 三次可分离盒式模糊 ≈ 高斯。源图 320px，单次 320×320×4 字节，纯 Kotlin 在 IO 线程
     * 只需几毫秒；结果缓存后绘制期零计算。
     */
    private fun boxBlur(source: Bitmap, sigma: Float): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        if (sigma <= 0.25f) return source
        // 先预乘 alpha 再模糊（Skia / RenderEffect 也是预乘空间里做高斯）：
        // 否则半透明占位图的透明边缘会把颜色往黑里拉，出现一圈暗边。
        for (i in src.indices) {
            val p = src[i]
            val a = (p ushr 24) and 0xFF
            if (a in 1..254) {
                val r = ((p ushr 16) and 0xFF) * a / 255
                val g = ((p ushr 8) and 0xFF) * a / 255
                val b = (p and 0xFF) * a / 255
                src[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        // 3 次盒式模糊：σ_total² = 3 × ((2r+1)² − 1) / 12 → 2r+1 = sqrt(4σ² + 1)
        val radius = ((sqrt(4f * sigma * sigma + 1f) - 1f) / 2f)
            .roundToInt().coerceAtLeast(1)
        var a = src
        var b = IntArray(w * h)
        repeat(3) {
            boxHorizontal(a, b, w, h, radius)
            boxVertical(b, a, w, h, radius)
        }
        for (i in a.indices) {
            val p = a[i]
            val alpha = (p ushr 24) and 0xFF
            if (alpha in 1..254) {
                val r = (((p ushr 16) and 0xFF) * 255 / alpha).coerceAtMost(255)
                val g = (((p ushr 8) and 0xFF) * 255 / alpha).coerceAtMost(255)
                val b = ((p and 0xFF) * 255 / alpha).coerceAtMost(255)
                a[i] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(a, 0, w, 0, 0, w, h)
        return out
    }

    private fun boxHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val window = 2 * r + 1
        val half = window / 2
        for (y in 0 until h) {
            val row = y * w
            var sa = 0
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -r..r) {
                val p = src[row + i.coerceIn(0, w - 1)]
                sa += (p ushr 24) and 0xFF
                sr += (p ushr 16) and 0xFF
                sg += (p ushr 8) and 0xFF
                sb += p and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = (((sa + half) / window) shl 24) or
                    (((sr + half) / window) shl 16) or
                    (((sg + half) / window) shl 8) or
                    ((sb + half) / window)
                val outP = src[row + (x - r).coerceIn(0, w - 1)]
                val inP = src[row + (x + r + 1).coerceIn(0, w - 1)]
                sa += ((inP ushr 24) and 0xFF) - ((outP ushr 24) and 0xFF)
                sr += ((inP ushr 16) and 0xFF) - ((outP ushr 16) and 0xFF)
                sg += ((inP ushr 8) and 0xFF) - ((outP ushr 8) and 0xFF)
                sb += (inP and 0xFF) - (outP and 0xFF)
            }
        }
    }

    private fun boxVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val window = 2 * r + 1
        val half = window / 2
        for (x in 0 until w) {
            var sa = 0
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -r..r) {
                val p = src[i.coerceIn(0, h - 1) * w + x]
                sa += (p ushr 24) and 0xFF
                sr += (p ushr 16) and 0xFF
                sg += (p ushr 8) and 0xFF
                sb += p and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = (((sa + half) / window) shl 24) or
                    (((sr + half) / window) shl 16) or
                    (((sg + half) / window) shl 8) or
                    ((sb + half) / window)
                val outP = src[(y - r).coerceIn(0, h - 1) * w + x]
                val inP = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                sa += ((inP ushr 24) and 0xFF) - ((outP ushr 24) and 0xFF)
                sr += ((inP ushr 16) and 0xFF) - ((outP ushr 16) and 0xFF)
                sg += ((inP ushr 8) and 0xFF) - ((outP ushr 8) and 0xFF)
                sb += (inP and 0xFF) - (outP and 0xFF)
            }
        }
    }
}
