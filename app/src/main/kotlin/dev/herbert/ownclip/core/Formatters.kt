package dev.herbert.ownclip.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Formatters {

    fun duration(seconds: Int?): String? {
        if (seconds == null || seconds < 0) return null
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun bytes(bytes: Long?): String? {
        if (bytes == null || bytes < 0) return null
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1000.0 && index < units.lastIndex) {
            value /= 1000.0
            index++
        }
        return if (index == 0) {
            "${bytes} B"
        } else if (value < 10.0) {
            val truncated = (value * 10).toLong() / 10.0
            "${formatOneDecimal(truncated)} ${units[index]}"
        } else {
            "${value.toLong()} ${units[index]}"
        }
    }

    private fun formatOneDecimal(value: Double): String {
        val tenths = Math.round(value * 10.0)
        val whole = tenths / 10
        val frac = tenths % 10
        return if (frac == 0L) whole.toString() else "$whole.$frac"
    }

    fun savedTime(
        epochMs: Long,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val then = Instant.ofEpochMilli(epochMs).atZone(zone)
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        val thenDate: LocalDate = then.toLocalDate()
        val today: LocalDate = now.toLocalDate()
        val time = then.format(DateTimeFormatter.ofPattern("H:mm", Locale.US))
        return when {
            thenDate == today -> "Today, $time"
            thenDate == today.minusDays(1) -> "Yesterday"
            thenDate.year == today.year ->
                then.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
            else ->
                then.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
        }
    }
}
