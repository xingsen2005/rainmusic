package com.xingsen.rainmusic.data

import androidx.annotation.StringRes
import com.xingsen.rainmusic.R
import java.util.Locale

/**
 * 界面语言。顺序即设置页列表顺序。
 *
 * [tag] 是 BCP-47 语言标签；[SYSTEM] 用空串表示"不覆盖系统语言"。
 * 不能直接用 [Locale] 做持久化键：同一语言在不同系统版本上 toString() 形式不稳定。
 */
enum class AppLanguage(
    val tag: String,
    @param:StringRes val labelRes: Int
) {
    SYSTEM("", R.string.lang_system),
    ZH_CN("zh-CN", R.string.lang_zh_cn),
    ZH_TW("zh-TW", R.string.lang_zh_tw),
    EN_US("en-US", R.string.lang_en_us),
    EN_GB("en-GB", R.string.lang_en_gb),
    EN_CA("en-CA", R.string.lang_en_ca),
    JA("ja-JP", R.string.lang_ja),
    KO("ko-KR", R.string.lang_ko),
    FR_FR("fr-FR", R.string.lang_fr_fr),
    FR_CA("fr-CA", R.string.lang_fr_ca),
    RU("ru-RU", R.string.lang_ru),
    DE("de-DE", R.string.lang_de),
    ES("es-ES", R.string.lang_es),
    PT_PT("pt-PT", R.string.lang_pt_pt),
    PT_BR("pt-BR", R.string.lang_pt_br);

    /** 跟随系统时返回 null，调用方据此跳过 locale 覆盖 */
    val locale: Locale?
        get() = tag.takeIf { it.isNotEmpty() }?.let(Locale::forLanguageTag)

    companion object {
        fun fromName(name: String?): AppLanguage =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}
