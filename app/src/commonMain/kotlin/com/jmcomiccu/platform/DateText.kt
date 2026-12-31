package com.jmcomiccu.platform

import com.zeroui.kit.AppLanguage
import com.zeroui.kit.LanguageState
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

private val WeekdayShortEn = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val WeekdayShortZh = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val WeekdayNarrowEn = listOf("M", "T", "W", "T", "F", "S", "S")
private val WeekdayNarrowZh = listOf("一", "二", "三", "四", "五", "六", "日")
private val MonthShortEn = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val MonthShortZh = listOf("1月", "2月", "3月", "4月", "5月", "6月", "7月", "8月", "9月", "10月", "11月", "12月")

fun weekdayShort(day: DayOfWeek): String {
    val index = day.ordinal
    return when (LanguageState.current) {
        AppLanguage.Zh -> WeekdayShortZh[index]
        AppLanguage.En -> WeekdayShortEn[index]
    }
}

fun weekdayNarrow(day: DayOfWeek): String {
    val index = day.ordinal
    return when (LanguageState.current) {
        AppLanguage.Zh -> WeekdayNarrowZh[index]
        AppLanguage.En -> WeekdayNarrowEn[index]
    }
}

fun monthShort(monthNumber: Int): String {
    val index = (monthNumber - 1).coerceIn(0, 11)
    return when (LanguageState.current) {
        AppLanguage.Zh -> MonthShortZh[index]
        AppLanguage.En -> MonthShortEn[index]
    }
}

fun formatMediumDate(date: LocalDate): String = when (LanguageState.current) {
    AppLanguage.Zh -> "${date.year}年${date.month.ordinal + 1}月${date.day}日"
    AppLanguage.En -> "${monthShort(date.month.ordinal + 1)} ${date.day}, ${date.year}"
}

fun epochSecondsToDate(seconds: Long): String =
    Instant.fromEpochSeconds(seconds).toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()

fun currentLocalTime(): LocalTime =
    Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).time
