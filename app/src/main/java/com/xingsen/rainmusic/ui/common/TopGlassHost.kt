package com.xingsen.rainmusic.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 顶层玻璃件的宿主。
 *
 * #### 为什么需要它
 *
 * 玻璃件要采样背后的内容（`drawBackdrop`），而**采样源必须是被采样节点之外的图层**：
 * 被采样节点里若包含采样者自己，渲染树就成了环——hwui 的 `prepareTree` 会无限递归，
 * 直接 native crash（`libhwui` SIGSEGV，真机已复现：500+ 层 `prepareTreeImpl` 栈帧）。
 *
 * 底栏 / 迷你条天生安全：它们是内容 Box 的**兄弟节点**，画在采集节点之外。
 * 返回键则天生不安全：它在详情页内容**内部**（列表的第一个 item / 顶栏的第一格），
 * 于是它一接真折射就把整页采样成了自己所在的子树——必崩。
 *
 * 所以返回键的**视觉**必须搬到内容之外。搬的方式不是"让每个详情页各自改结构"
 * （那是 16 个调用点、外加各页自己的坐标），而是本宿主：
 * 页面里仍然按原样放一个**占位盒**（48dp，尺寸与原来完全一致，布局零变化），
 * 占位盒把自己的位置报给宿主，宿主在**内容采集节点之外**那一层画出真正的玻璃按钮。
 *
 * 这样做的三个好处：
 * 1. 16 个调用点一行都不用改——组件自己决定"有宿主就托管、没宿主就地画"；
 * 2. 位置由占位盒实测上报，资料库 4 页（左侧 16dp）与设置 15 页（左侧 12dp）
 *    的差异、各页顶栏自己的 padding，全部自动对上；
 * 3. 宿主在内容之外 → 采样安全 → 返回键真的能吃到真折射。
 *
 * @param x 相对**根坐标**的左上角 x（宿主会减去自己的原点）
 * @param y 相对根坐标的左上角 y
 * @param scale 转场锚点缩放（进入 0.80 → 1.00）
 * @param alpha 转场锚点透明度
 */
@Stable
class TopGlassSlot {
    var x by mutableIntStateOf(0)
    var y by mutableIntStateOf(0)
    var scale by mutableFloatStateOf(1f)
    var alpha by mutableFloatStateOf(1f)
    var onClick by mutableStateOf<(() -> Unit)?>(null)
    var contentDescription by mutableStateOf<String?>(null)
}

/**
 * 顶层玻璃宿主：由 [com.xingsen.rainmusic.ui.AppScaffold] 建一份，
 * 在**内容采集节点之外**渲染它托管的玻璃件。
 */
@Stable
class TopGlassHost {
    private val slots = mutableStateMapOf<String, TopGlassSlot>()
    private var nextId by mutableIntStateOf(0)

    /** 领一个唯一 id：同一个页面里可能有多个玻璃件（目前只有返回键） */
    fun newId(): String = "glass-${nextId++}"

    fun attach(id: String, slot: TopGlassSlot) {
        slots[id] = slot
    }

    fun detach(id: String) {
        slots.remove(id)
    }

    /** 已托管的 id 列表：只在**挂/摘**时变，用来决定宿主要画几个 */
    val ids: List<String> get() = slots.keys.toList()

    /** 有没有托管件。比 [ids] 便宜：不复制一份列表（脚手架每次重组都会问一次） */
    val any: Boolean get() = slots.isNotEmpty()

    fun slot(id: String): TopGlassSlot? = slots[id]
}

/** 顶层玻璃宿主。没有宿主时（AppScaffold 之外）玻璃件就地画。 */
val LocalTopGlassHost = staticCompositionLocalOf<TopGlassHost?> { null }
