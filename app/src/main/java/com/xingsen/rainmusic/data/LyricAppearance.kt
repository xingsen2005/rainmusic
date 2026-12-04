package com.xingsen.rainmusic.data

/**
 * 歌词外观与全局主题色配置。
 *
 * 颜色统一用 **ARGB Long**（`0xAARRGGBB`）存储，而不是十六进制字符串：
 * DataStore 有原生 long 键，读写不需要解析；字符串只出现在取色器的输入框里，
 * 由 UI 层负责与 Long 互转，data 层不依赖 Compose。
 *
 * 默认值说明：原型设置页写的是「未覆盖歌词颜色 #FFFFFF」，但歌词页原型是浅色底、
 * 非当前行实际是深灰。白色在浅底上不可见，这里取近黑色保证开箱可读，
 * 用户可在取色器里改成任意颜色。
 *
 * 「默认值跟随主题」：存储值等于 [Default] 里对应项时，渲染层会改取主题派生色
 * （深色模式下未覆盖行换成 [DarkUncoveredColor]、已覆盖行取主题 primary）。
 * 用户一旦显式选色，存储值不再等于默认值，就完全按用户的值渲染。
 */
data class LyricAppearance(
    val themeColor: Long = 0xFF0A59F7,
    val uncoveredColor: Long = 0xFF1A1A1A,
    val coveredColor: Long = 0xFF0A59F7,
    val strokeEnabled: Boolean = false,
    val strokeColor: Long = 0xFF000000,
    val strokeAlpha: Float = 0.3f
) {
    companion object {
        /** 描边透明度下限：低于 5% 等于没有描边，不如直接关掉开关 */
        const val MIN_STROKE_ALPHA = 0.05f

        /** 深色模式下未覆盖行的默认色：浅色的 #1A1A1A 在深底上等于隐形 */
        const val DarkUncoveredColor = 0xFFD8D8D8

        val Default = LyricAppearance()
    }
}
