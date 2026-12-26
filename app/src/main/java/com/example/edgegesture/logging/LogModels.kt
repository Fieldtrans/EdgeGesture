package com.example.edgegesture.logging

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel(
    val code: Char,
    val androidPriority: Int,
) {
    DEBUG('D', Log.DEBUG),
    INFO('I', Log.INFO),
    WARN('W', Log.WARN),
    ERROR('E', Log.ERROR),
    ;

    companion object {
        fun fromCode(code: String): LogLevel {
            return when (code.firstOrNull()) {
                'D' -> DEBUG
                'W' -> WARN
                'E' -> ERROR
                else -> INFO
            }
        }

        fun fromPriority(priority: Int): LogLevel {
            return when {
                priority >= Log.ERROR -> ERROR
                priority >= Log.WARN -> WARN
                priority >= Log.INFO -> INFO
                else -> DEBUG
            }
        }
    }
}

enum class LogSource(val label: String) {
    APP("APP"),
    A11Y("A11Y"),
    HOOK("HOOK"),
    CRASH("CRASH"),
    ;

    companion object {
        fun fromLabel(label: String): LogSource {
            return entries.firstOrNull { it.label == label } ?: APP
        }
    }
}

data class LogRecord(
    val timestampText: String,
    val level: LogLevel,
    val source: LogSource,
    val category: String,
    val message: String,
) {
    fun formatLine(): String {
        val header = "$timestampText ${level.code}/${source.label} [$category]"
        val normalized = message.replace("\r\n", "\n").trimEnd('\n')
        val lines = normalized.split('\n')
        if (lines.size <= 1) {
            return "$header $normalized"
        }
        return buildString {
            append(header)
            append(' ')
            append(lines.first())
            for (i in 1 until lines.size) {
                append('\n')
                append("  ")
                append(lines[i])
            }
        }
    }
}

private val LOG_HEADER_REGEX =
    Regex("""^(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}) ([DIWE])/([A-Z0-9]+) \[([^\]]+)] (.*)$""")

private val TIMESTAMP_FORMATTER =
    object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat {
            return SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        }
    }

fun formatTimestamp(epochMs: Long = System.currentTimeMillis()): String {
    return TIMESTAMP_FORMATTER.get()?.format(Date(epochMs)) ?: epochMs.toString()
}

fun parseLogLines(lines: List<String>): List<LogRecord> {
    val records = ArrayList<LogRecord>(lines.size)
    for (rawLine in lines) {
        if (rawLine.isEmpty()) continue
        val match = LOG_HEADER_REGEX.matchEntire(rawLine)
        if (match != null) {
            val (timestamp, levelCode, sourceLabel, category, message) = match.destructured
            records.add(
                LogRecord(
                    timestampText = timestamp,
                    level = LogLevel.fromCode(levelCode),
                    source = LogSource.fromLabel(sourceLabel),
                    category = category,
                    message = message,
                ),
            )
        } else if (records.isNotEmpty()) {
            val previous = records[records.lastIndex]
            val continuation = rawLine.removePrefix("  ")
            records[records.lastIndex] = previous.copy(message = "${previous.message}\n$continuation")
        }
    }
    return records
}
