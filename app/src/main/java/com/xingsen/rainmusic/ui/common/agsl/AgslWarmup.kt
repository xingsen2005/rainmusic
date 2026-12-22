package com.xingsen.rainmusic.ui.common.agsl

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.xingsen.rainmusic.ui.glass.engine.LIQUID_CLAMP_AGSL
import com.xingsen.rainmusic.ui.glass.engine.LIQUID_DOWN_AGSL
import com.xingsen.rainmusic.ui.glass.engine.LIQUID_FACE_AGSL
import com.xingsen.rainmusic.ui.glass.engine.LIQUID_FINISH_AGSL
import com.xingsen.rainmusic.ui.glass.engine.LiquidClampKey
import com.xingsen.rainmusic.ui.glass.engine.LiquidDownKey
import com.xingsen.rainmusic.ui.glass.engine.LiquidFaceKey
import com.xingsen.rainmusic.ui.glass.engine.LiquidFinishKey
import kotlin.concurrent.thread

/**
 * AGSL program 后台预热（T-LOD-06）。
 *
 * ## 为什么要预热
 *
 * `RuntimeShader(source)` 的构造就是把源码交给 Skia 编译。没预热时，这份成本落在
 * **用户正盯着的那一帧**：底栏玻璃首帧（`LiquidNode` 的 4 个 program）、
 * 首次进播放页（`CoverPinch` / `BackdropScrim`）、首次进设置页（`SliderFill`）。
 *
 * `agslSelfCheck` 已经证明 `RuntimeShader` 可以在非绘制期安全构造，所以这里在
 * `Application.onCreate` 之后起一条低优先级线程把全部 program 先编译好、塞进
 * `Agsl.kt` 的 `shaderCache`；主线程首次绘制直接命中缓存，不再当场编译。
 *
 * ## 零观感变化
 *
 * 只挪了编译时机，不碰任何 uniform、源码、尺寸。编译失败照样进黑名单，绘制期回落现状。
 *
 * ## 并发
 *
 * 预热与主线程首次绘制可能同时命同一个 key：`compile` 里用锁串行化，谁先到谁编译，
 * 另一个阻塞等结果——所以不会分别编译两份、也不会出现"主线程看到半成品"。线程本身是
 * `minPriority`，冷启动时不会去抢首帧的 CPU。
 */
internal object AgslWarmup {

    private const val Tag = "AgslWarmup"

    /** 自研玻璃引擎的 4 个 program。key 只用于缓存与日志，绘制期各自持有实例 */
    private data class Entry(val key: String, val source: String)

    private val entries: List<Entry> = listOf(
        Entry(LiquidClampKey, LIQUID_CLAMP_AGSL),
        Entry(LiquidDownKey, LIQUID_DOWN_AGSL),
        Entry(LiquidFaceKey, LIQUID_FACE_AGSL),
        Entry(LiquidFinishKey, LIQUID_FINISH_AGSL)
    )

    /**
     * 起一条后台线程预热全部 program。重复调用无副作用（跑过一次就不再起线程）。
     *
     * @param alsoSelfCheck debug 下把 `AgslPrograms.all` 的 uniform 也设一遍（等价于启动自检），
     *   但放在同一条后台线程里跑，避免 debug 构建在 `onCreate` 里同步自检。
     */
    @Volatile
    private var started = false

    fun warmUp(alsoSelfCheck: Boolean = false) {
        if (started) return
        started = true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        thread(name = "agsl-warmup", priority = Thread.MIN_PRIORITY) {
            warmBlocking(alsoSelfCheck)
        }
    }

    /** 后台线程主体：编译 4 个自研 program + 登记的自检 program；失败不拦 */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun warmBlocking(alsoSelfCheck: Boolean) {
        val startedAt = System.nanoTime()
        for (e in entries) {
            runCatching { prewarmShader(e.key, e.source) }
                .onFailure { Log.e(Tag, "预热 `${e.key}` 失败", it) }
        }
        // 登记的 program（AgslProgramSpec）由绘制期各自的 AgslPass 编译；预热阶段把
        // debug 自检放在同一条后台线程里跑，它会把每个 program 的每个 uniform 设一遍、
        // 顺带把 `AgslPrograms.all` 也编译进缓存，主线程首次进入播放页/设置页直接命中
        if (alsoSelfCheck) {
            runCatching { agslSelfCheck() }
                .onFailure { Log.e(Tag, "AGSL 自检失败", it) }
        }
        // release 没有自检，登记的 program 这里补一遍编译；失败照样进黑名单、绘制期回落
        for (spec in AgslPrograms.all) {
            runCatching { prewarmShader(spec.key, spec.source) }
                .onFailure { Log.e(Tag, "预热 `${spec.key}` 失败", it) }
        }
        Log.i(Tag, "AGSL 预热完成：${entries.size} 个 glass program，用时 ${(System.nanoTime() - startedAt) / 1_000_000}ms")
    }
}
