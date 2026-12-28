package com.jmcomiccu.data

import com.zeroui.kit.AppLanguage
import com.zeroui.kit.LanguageState
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

actual fun relativeTimeSpan(time: Long, now: Long, minResolution: Long): String {
    val diff = (now - time).coerceAtLeast(0L)
    val minutes = diff / AppFormat.MINUTE_IN_MILLIS
    val hours = minutes / 60
    val days = hours / 24
    val language = LanguageState.current
    return when {
        minutes < 1 -> when (language) {
            AppLanguage.Zh -> "刚刚"
            AppLanguage.Ru -> "только что"
            else -> "just now"
        }
        minutes < 60 -> when (language) {
            AppLanguage.Zh -> "$minutes 分钟前"
            AppLanguage.Ru -> "$minutes мин назад"
            else -> if (minutes == 1L) "1 minute ago" else "$minutes minutes ago"
        }
        hours < 24 -> when (language) {
            AppLanguage.Zh -> "$hours 小时前"
            AppLanguage.Ru -> "$hours ч назад"
            else -> if (hours == 1L) "1 hour ago" else "$hours hours ago"
        }
        days < 7 -> when (language) {
            AppLanguage.Zh -> "$days 天前"
            AppLanguage.Ru -> "$days дн назад"
            else -> if (days == 1L) "1 day ago" else "$days days ago"
        }
        else -> formatLocalDate(time)
    }
}

private fun formatLocalDate(millis: Long): String {
    val date = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault()).date
    return buildString {
        append(date.year.toString().padStart(4, '0')).append('-')
        append((date.month.ordinal + 1).toString().padStart(2, '0')).append('-')
        append(date.day.toString().padStart(2, '0'))
    }
}

actual fun formatDateTime(millis: Long, flags: Int): String {
    val time = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault())
    return buildString {
        append(time.year.toString().padStart(4, '0')).append('-')
        append((time.month.ordinal + 1).toString().padStart(2, '0')).append('-')
        append(time.day.toString().padStart(2, '0')).append(' ')
        append(time.hour.toString().padStart(2, '0')).append(':')
        append(time.minute.toString().padStart(2, '0'))
    }
}

actual fun formatShortFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return formatOneDecimal(kb) + " KB"
    val mb = kb / 1024.0
    if (mb < 1024.0) return formatOneDecimal(mb) + " MB"
    val gb = mb / 1024.0
    return formatOneDecimal(gb) + " GB"
}

private fun formatOneDecimal(value: Double): String {
    val tenths = (value * 10.0 + 0.5).toLong()
    return "${tenths / 10}.${tenths % 10}"
}
