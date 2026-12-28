package com.jmcomiccu.data

import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.AppEnvironment
import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformSync
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.readTextOrNull
import io.kazusa.jmcomic.core.platform.writeText
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** In-memory ring buffer of detailed app/network logs, exportable from Settings. */
object DetailedLog {
    private const val MaxEntries = 600
    private const val MaxExportChars = 600_000
    private val lock = Any()
    private val entries = ArrayDeque<String>()

    fun log(tag: String, message: String) {
        val now = Instant.fromEpochMilliseconds(platformCurrentTimeMillis())
            .toLocalDateTime(TimeZone.currentSystemDefault())
        val time = buildString {
            append(now.hour.toString().padStart(2, '0')).append(':')
            append(now.minute.toString().padStart(2, '0')).append(':')
            append(now.second.toString().padStart(2, '0'))
        }
        val line = "[$time][$tag] $message"
        platformSync(lock) {
            entries.addLast(line)
            while (entries.size > MaxEntries) entries.removeFirst()
        }
    }

    fun snapshot(): String = platformSync(lock) { entries.joinToString("\n") }

    fun logCount(): Int = platformSync(lock) { entries.size }

    /** Writes a detailed log file to the cache directory and returns its path. */
    fun exportToFile(context: AppContext): String? = runCatching {
        val stamp = platformCurrentTimeMillis()
        val crash = context.filesDir.child("last_crash.txt").readTextOrNull()
        val text = buildString {
            appendLine("CoComic detailed log")
            appendLine("Time: $stamp")
            appendLine("App: ${AppEnvironment.appVersion}")
            appendLine("Device: ${AppEnvironment.deviceModel}")
            appendLine("OS: ${AppEnvironment.osVersion}")
            appendLine("Language: ${AppEnvironment.systemLanguageTag}")
            appendLine("Entries: ${logCount()}")
            appendLine()
            appendLine("===== recent logs =====")
            appendLine(snapshot())
            if (!crash.isNullOrBlank()) {
                appendLine()
                appendLine("===== last crash =====")
                appendLine(crash)
            }
        }.takeLast(MaxExportChars)
        val dir = context.cacheDir.child("logs").apply { ensureDirectory() }
        val file = dir.child("copycu_log_$stamp.txt")
        file.writeText(text)
        file.toString()
    }.getOrNull()
}
