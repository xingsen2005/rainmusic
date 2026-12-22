package com.xingsen.rainmusic.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 材质档的存档兼容测试。
 *
 * 上一版材质档存的是**动画枚举**的名字（`OFF` / `LESS` / `BALANCED` / `MORE` / `EXTREME`），
 * 这一版换成了独立的 [MaterialLevel] 枚举。旧存档里还躺着 `LESS` / `MORE`，
 * 如果不显式映射，老用户升级后会被静默弹回"极致"。
 */
class MaterialLevelTest {

    @Test
    fun `旧存档的 LESS 映射到 SOFT`() {
        assertEquals(MaterialLevel.SOFT, MaterialLevel.fromName("LESS"))
    }

    @Test
    fun `旧存档的 MORE 映射到 RICH`() {
        assertEquals(MaterialLevel.RICH, MaterialLevel.fromName("MORE"))
    }

    @Test
    fun `同名档位原样映射`() {
        assertEquals(MaterialLevel.OFF, MaterialLevel.fromName("OFF"))
        assertEquals(MaterialLevel.BALANCED, MaterialLevel.fromName("BALANCED"))
        assertEquals(MaterialLevel.EXTREME, MaterialLevel.fromName("EXTREME"))
    }

    @Test
    fun `新枚举自己的名字也能读`() {
        assertEquals(MaterialLevel.SOFT, MaterialLevel.fromName("SOFT"))
        assertEquals(MaterialLevel.RICH, MaterialLevel.fromName("RICH"))
    }

    @Test
    fun `空值与脏值回落到极致`() {
        assertEquals(MaterialLevel.EXTREME, MaterialLevel.fromName(null))
        assertEquals(MaterialLevel.EXTREME, MaterialLevel.fromName(""))
        assertEquals(MaterialLevel.EXTREME, MaterialLevel.fromName("NOT_A_LEVEL"))
    }

    @Test
    fun `材质强度是 0 到 4 且严格递增`() {
        val tiers = MaterialLevel.entries.map { it.tier }
        assertEquals(listOf(0, 1, 2, 3, 4), tiers)
    }

    @Test
    fun `材质档与动画档是两个独立枚举_互不继承`() {
        // 这是这一版的硬性修正：曾经两者共用一个枚举、用 ordinal 兼任材质强度，
        // 于是中间档落进"有面有亮线有投影却拿不到真折射"的语义空洞。
        assertEquals(5, MaterialLevel.entries.size)
        assertEquals(5, EffectLevel.entries.size)
        // 名字不再重叠：材质档没有 LESS / MORE
        assertEquals(
            emptyList<String>(),
            MaterialLevel.entries.map { it.name }.filter { it == "LESS" || it == "MORE" }
        )
    }
}
