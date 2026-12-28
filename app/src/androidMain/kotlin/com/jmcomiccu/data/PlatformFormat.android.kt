package com.jmcomiccu.data

import android.text.format.DateUtils
import android.text.format.Formatter
import com.jmcomiccu.platform.AndroidHost

actual fun relativeTimeSpan(time: Long, now: Long, minResolution: Long): String =
    DateUtils.getRelativeTimeSpanString(time, now, minResolution).toString()

actual fun formatDateTime(millis: Long, flags: Int): String =
    DateUtils.formatDateTime(AndroidHost.appContext, millis, flags)

actual fun formatShortFileSize(bytes: Long): String =
    Formatter.formatShortFileSize(AndroidHost.appContext, bytes)
