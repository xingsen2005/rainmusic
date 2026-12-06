package com.xingsen.rainmusic.util

import android.icu.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本地化的日期显示。
 *
 * 原来「创建时间」把 `R.string.date_pattern`（`%1$d 年 %2$d 月 %3$d 日`）直接喂给了
 * `SimpleDateFormat`。那个字符串是给 `stringResource` 占位用的，不是日期模式：
 * SimpleDateFormat 把 `%` 当普通字符、把 `$` 后面的数字当转义，于是屏幕上出现的是
 * 字面量 `%1$4 年%2$4 月 %1$4 日` —— 用户看到的就是这串乱码。
 *
 * 现在改用 ICU 的骨架（skeleton）：`getBestDateTimePattern` 按当前语言生成
 * 「2026年12月6日」/「Dec 6, 2026」这类正确模式，再交给 ICU 的 SimpleDateFormat
 * 格式化。骨架里的 `M`/`d` 个数只表达"要多详细"，具体顺序与分隔符由语言决定，
 * 这样 14 个语言都不用各自维护日期格式，也不会再有人把占位符当模式写。
 */
object LocalizedDate {

    /** 完整日期，如「2026年12月6日」/「Dec 6, 2026」 */
    const val SKELETON_FULL_DATE = "yMMMMd"

    fun format(epochMillis: Long, skeleton: String = SKELETON_FULL_DATE): String {
        val locale: Locale = Locale.getDefault()
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
        return SimpleDateFormat(pattern, locale).format(Date(epochMillis))
    }
}
