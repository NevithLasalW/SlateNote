package com.slatenote.app.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Formats epoch timestamps into concise relative labels ("now", "5m", "2h", "3d", or "MMM d").
 */
object RelativeTimeFormatter {

    fun format(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffMs = (nowMs - timestampMs).coerceAtLeast(0L)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(diffMs)
        if (minutes < 1L) return "now"
        if (minutes < 60L) return "${minutes}m"

        val hours = TimeUnit.MILLISECONDS.toHours(diffMs)
        if (hours < 24L) return "${hours}h"

        val days = TimeUnit.MILLISECONDS.toDays(diffMs)
        if (days < 7L) return "${days}d"

        val formatter = SimpleDateFormat("MMM d", Locale.getDefault())
        return formatter.format(Date(timestampMs))
    }
}
