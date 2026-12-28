package com.jmcomiccu.data

/** Cross-platform replacements for the Android framework formatting helpers. */
object AppFormat {
    const val MINUTE_IN_MILLIS: Long = 60_000L
    const val FORMAT_SHOW_DATE: Int = 0x10
    const val FORMAT_SHOW_TIME: Int = 0x20
    const val FORMAT_SHOW_YEAR: Int = 0x40
}

expect fun relativeTimeSpan(time: Long, now: Long, minResolution: Long): String
expect fun formatDateTime(millis: Long, flags: Int): String
expect fun formatShortFileSize(bytes: Long): String
