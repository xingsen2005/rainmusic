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
    @param:StringRes val labelRes: Int,
    /**
     * 「确认」在该语言里的写法，用于语言选择页右上角按钮——选中哪门语言，
     * 按钮就立刻显示那门语言的确认词，不必等落盘重建。
     *
     * [SYSTEM] 没有自己的词，退回 [R.string.action_language_confirm]（随当前界面语言翻译）。
     * 其余各门语言指向默认 values 里的固定词条（`translatable=false`），
     * 因为它们是「该语言的拼写」本身，不能再按界面语言二次翻译。
     */
    @param:StringRes val confirmLabelRes: Int
) {
    SYSTEM("", R.string.lang_system, R.string.action_language_confirm),
    ZH_CN("zh-CN", R.string.lang_zh_cn, R.string.lang_confirm_zh_cn),
    ZH_TW("zh-TW", R.string.lang_zh_tw, R.string.lang_confirm_zh_tw),
    EN_US("en-US", R.string.lang_en_us, R.string.lang_confirm_en),
    EN_GB("en-GB", R.string.lang_en_gb, R.string.lang_confirm_en),
    EN_CA("en-CA", R.string.lang_en_ca, R.string.lang_confirm_en),
    JA("ja-JP", R.string.lang_ja, R.string.lang_confirm_ja),
    KO("ko-KR", R.string.lang_ko, R.string.lang_confirm_ko),
    FR_FR("fr-FR", R.string.lang_fr_fr, R.string.lang_confirm_fr),
    FR_CA("fr-CA", R.string.lang_fr_ca, R.string.lang_confirm_fr),
    RU("ru-RU", R.string.lang_ru, R.string.lang_confirm_ru),
    DE("de-DE", R.string.lang_de, R.string.lang_confirm_de),
    ES("es-ES", R.string.lang_es, R.string.lang_confirm_es),
    PT_PT("pt-PT", R.string.lang_pt_pt, R.string.lang_confirm_pt),
    PT_BR("pt-BR", R.string.lang_pt_br, R.string.lang_confirm_pt);

    /** 跟随系统时返回 null，调用方据此跳过 locale 覆盖 */
    val locale: Locale?
        get() = tag.takeIf { it.isNotEmpty() }?.let(Locale::forLanguageTag)

    companion object {
        fun fromName(name: String?): AppLanguage =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}
