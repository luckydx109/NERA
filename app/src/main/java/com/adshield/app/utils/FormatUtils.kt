package com.adshield.app.utils

import java.text.DateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    fun formatCount(value: Long): String = when {
        value >= 1_000_000L -> String.format(Locale.US, "%.1fM", value / 1_000_000f)
        value >= 10_000L -> String.format(Locale.US, "%.1fK", value / 1_000f)
        else -> String.format(Locale.US, "%,d", value)
    }

    fun formatPercent(value: Float): String =
        String.format(Locale.US, "%.1f%%", value.coerceIn(0f, 100f))

    fun formatDuration(startedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (startedAtMs <= 0L || nowMs <= startedAtMs) return "00:00:00"
        val totalSec = (nowMs - startedAtMs) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    fun formatTimestamp(ms: Long): String {
        if (ms <= 0L) return "Not downloaded yet"
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
