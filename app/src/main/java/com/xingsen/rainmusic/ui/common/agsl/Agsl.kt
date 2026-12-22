package com.xingsen.rainmusic.ui.common.agsl

import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * AGSL（`RuntimeShader` + `RenderEffect`）的公共基建：能力位、program 缓存、
 * 可挂到 `graphicsLayer` 的 effect、以及启动期编译自检。
 *
 * ## shader 与 effect 都只建一次
 *
 * `RuntimeShader(source)` 的构造是真的把源码交给 Skia 编译，逐帧 new 等于把编译开销摊到每帧；
 * 而 shader 是"源码不变、uniform 可变"，所以按 key 缓存实例，每帧只 `setFloatUniform`。
 * effect 同理：在 `graphicsLayer { renderEffect = ... }` 里每帧换实例会让所在图层重新录音一次，
 * 比省下的那次分配贵得多（`ui/glass/engine/LiquidNode.kt` 也是这个写法）。
 *
 * ## 失败必须能回落
 *
 * API 33 只说明"有这套 API"，不代表这台机器的驱动一定编译得过。所以 [compile] 出错返回 null、
 * 进黑名单（一次失败永久停用，不每帧重试），[AgslPass.available] 为 false 时调用方按
 * "没有这个效果"处理、观感回到现状。**不要抛，也不要在绘制期打日志。**
 *
 * ## 红线
 *
 * 这些 shader 只允许读**自己图层**的内容（`content` 由 `RuntimeShaderEffect` 绑定）。
 * 不要在玻璃件内部再取自身/祖先的 `LayerBackdrop`——那是渲染树自引用，会 hwui 递归崩溃。
 */
internal const val AgslContentUniform = "content"

private const val AgslTag = "Agsl"

/** AGSL 能力位：`RuntimeShader` 是 API 33（TIRAMISU）起。绘制期也要判，不要只在组合期判一次 */
internal val agslReady: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** 一个进程内同一份源码只编译一次。预热线程与主线程会并发读写，用锁包住 */
private val shaderCache = HashMap<String, RuntimeShader>()

/** 编译失败过的：永久停用，避免每帧重试、每帧失败 */
private val brokenPrograms = HashSet<String>()

private val shaderLock = Any()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun compile(key: String, source: String): RuntimeShader? {
    synchronized(shaderLock) {
        shaderCache[key]?.let { return it }
        if (key in brokenPrograms) return null
        val shader = runCatching { RuntimeShader(source) }
            .onFailure {
                brokenPrograms += key
                Log.e(AgslTag, "AGSL program `$key` 编译失败，本次进程内停用", it)
            }
            .getOrNull()
        if (shader != null) shaderCache[key] = shader
        return shader
    }
}

/**
 * 把一份源码塞进缓存，供绘制期按 key 命中（`LiquidNode` 的 4 个自研 program 走这里）。
 *
 * 编译失败同样进黑名单，绘制期拿到的仍是 null、自己回落——与 [compile] 同一套失败语义。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun prewarmShader(key: String, source: String): Boolean = compile(key, source) != null

/** 预热过的 key 是否已经进缓存（自检里用来确认后台线程真的跑完了） */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun isShaderCached(key: String): Boolean = synchronized(shaderLock) { key in shaderCache }

/**
 * 取一份已编译（或由预热线程编译好）的 shader；失败或 API 不够时返回 null。
 *
 * 自研玻璃引擎的 program 不走 [AgslPass]（它们要自己设一堆 uniform、自己建 effect），
 * 但希望和登记的 program 共用同一份缓存与黑名单，所以走这个入口。
 */
internal fun agslShared(key: String, source: String): RuntimeShader? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) compile(key, source) else null

/** 同 [agslShared]，但保证有值：编译失败时退回直接构造（让原有的崩溃/回落语义保持不变） */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun agslSharedOrRaw(key: String, source: String): RuntimeShader =
    compile(key, source) ?: RuntimeShader(source)

/**
 * 一个备好的 AGSL pass。
 *
 * `bind` 每帧调用一次（绘制期 / 图层阶段），只改 uniform；返回的 effect 是**同一个实例**，
 * 可以放心赋给 `graphicsLayer { renderEffect = ... }`。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class AgslPass(spec: AgslProgramSpec) {

    private val shader: RuntimeShader? = compile(spec.key, spec.source)
    private var effect: RenderEffect? = null

    /** 这台机器上这一项能不能用（SDK 够不代表驱动一定能编译，见类注释） */
    val available: Boolean get() = shader != null

    /**
     * 设 `uSize` 与其余 uniform，交出可挂到 `graphicsLayer` 的 effect；shader 不可用时返回 null。
     *
     * `uSize` 统一在这里设：所有 program 都拿它做像素映射。尺寸变了也不用重建 effect——
     * 尺寸是 uniform，不是 effect 的结构。宽高收 float：`GraphicsLayerScope.size` 与
     * `DrawScope.size` 都是 `Size`，别在调用点来回转 `IntSize`。
     */
    fun bind(width: Float, height: Float, setUniforms: (RuntimeShader) -> Unit): RenderEffect? {
        val shader = shader ?: return null
        shader.setFloatUniform("uSize", width, height)
        setUniforms(shader)
        return effect ?: android.graphics.RenderEffect
            .createRuntimeShaderEffect(shader, AgslContentUniform)
            .asComposeRenderEffect()
            .also { effect = it }
    }
}

/** 取一个 AGSL pass；API < 33 或该 program 编译失败时返回 null（调用方按"没有效果"处理） */
internal fun agslPass(spec: AgslProgramSpec): AgslPass? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) AgslPass(spec) else null

/**
 * 把 AGSL 当**画刷**用（`drawRoundRect(brush = …)`、`drawRect(brush = …)`）。
 *
 * 与 [AgslPass] 的区别：`AgslPass` 是 `RuntimeShaderEffect`——读**图层自己**的内容、
 * 输出整层；这里的 program 没有 `content` 输入，直接按坐标算颜色。
 *
 * ## 尺寸：必须由调用方显式给
 *
 * **`createShader(size)` 收到的不是矩形尺寸，而是整个 `DrawScope` 的尺寸**
 * （真机实测：8dp 轨道上拿到的 `size.y` 是画布高 ≈105px，不是 21px）。所以 `uSize`
 * 不能从那个参数里取，否则纵向归一化全部错位——在滑块上表现为 `v` 只走到 0.2、
 * 明暗一直停在"提亮"分支、clamp 后是纯白，看起来像"shader 没生效"。
 *
 * `createShader` 的参数因此**不用**，改由 [brush] 的 `width / height` 显式传入。
 *
 * ## 坐标：调用方必须画在 (0,0)
 *
 * shader 里的 `c` 是**当前画布坐标**，框架会不会为了 `topLeft` 先把画布平移过去，
 * 这一层不承诺、也无法在编译期验证。所以约定：
 * **要涂非零位置的矩形时，用 `translate(x, y) { drawRoundRect(…, topLeft = Offset.Zero) }`**，
 * 不要直接把 `topLeft` 传进去。平移后矩形恰好从原点开始，`c` 就与传入的矩形尺寸对得上。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class AgslBrushPass(spec: AgslProgramSpec) {

    private val shader: RuntimeShader? = compile(spec.key, spec.source)

    val available: Boolean get() = shader != null

    /**
     * @param width / height **本次要涂的矩形**尺寸（像素）。不要图省事传 `size.width`，
     *   除非那次绘制本来就是铺满画布。
     * @param setUniforms 在**每次绘制**都会跑：拖动时明暗每帧在变，不能只在组合期设。
     */
    fun brush(
        width: Float,
        height: Float,
        setUniforms: (RuntimeShader) -> Unit
    ): ShaderBrush? {
        val shader = shader ?: return null
        return object : ShaderBrush() {
            @Suppress("UNUSED_PARAMETER")
            override fun createShader(size: Size): android.graphics.Shader {
                shader.setFloatUniform("uSize", width, height)
                setUniforms(shader)
                return shader
            }
        }
    }
}

/** 取一个画刷 pass；API < 33 或编译失败时返回 null */
internal fun agslBrushPass(spec: AgslProgramSpec): AgslBrushPass? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) AgslBrushPass(spec) else null

/**
 * 启动期编译自检（只在 debug 调，见 `RainMusicApplication`）。
 *
 * 抓的是"只在 API 33 真机首次绘制才暴露"的那类错：语法错、uniform 名拼错、类型/个数不对、
 * 被编译器优化掉的 uniform（设值会抛 `IllegalArgumentException`）。没有它，这些错的表现是
 * 一块黑，而不是一条日志。
 *
 * 自检失败不会拦住启动：失败的 program 自己进黑名单，对应效果静默回落现状。
 */
internal fun agslSelfCheck() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Log.i(AgslTag, "AGSL 不可用（API ${Build.VERSION.SDK_INT} < 33），全部效果走降级路径")
        return
    }
    var ok = 0
    for (spec in AgslPrograms.all) {
        val shader = compile(spec.key, spec.source) ?: continue
        var broken = false
        // uSize 由 bind 设，但自检不走 bind，这里补上
        runCatching { shader.setFloatUniform("uSize", 1080f, 1080f) }
            .onFailure {
                broken = true
                Log.e(AgslTag, "AGSL `${spec.key}` 不接受 uSize", it)
            }
        for ((name, value) in spec.uniforms) {
            runCatching { shader.setFloatUniform(name, value) }.onFailure {
                broken = true
                Log.e(AgslTag, "AGSL `${spec.key}` 不接受 uniform `$name`", it)
            }
        }
        // 成功也要出声：真机上没有这条日志就说明 shader 根本没跑起来
        if (!broken) {
            ok++
            Log.i(AgslTag, "AGSL `${spec.key}` 编译通过，${spec.uniforms.size + 1} 个 uniform 全部可设")
        }
    }
    Log.i(AgslTag, "AGSL 自检完成：$ok/${AgslPrograms.all.size} 个 program 可用")
}
