/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.util

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object DateUtils {

    val isoDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    val timeFormatter24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    val timeFormatter12: DateTimeFormatter = DateTimeFormatter.ofPattern("hh:mm a")

    fun todayIso(): String = LocalDate.now().format(isoDateFormatter)

    fun parseDateOrNull(dateStr: String?): LocalDate? {
        if (dateStr.isNullOrBlank()) return null
        val trimmed = dateStr.trim()
        val candidates = listOf(
            isoDateFormatter,
            DateTimeFormatter.ofPattern("yyyy-M-d"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ofPattern("yyyy/M/d"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("d-M-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("d/M/yyyy")
        )
        // Handle ISO timestamp prefixes like "2026-08-19T09:00:00Z"
        val dateOnly = if (trimmed.length >= 10 && trimmed[4] == '-' && trimmed[7] == '-' && trimmed.contains('T')) {
            trimmed.substringBefore('T')
        } else {
            trimmed
        }
        for (formatter in candidates) {
            try {
                return LocalDate.parse(dateOnly, formatter)
            } catch (_: Exception) {}
        }
        return null
    }

    fun normalizeDateIso(raw: String?, fallback: String = todayIso()): String {
        return parseDateOrNull(raw)?.format(isoDateFormatter) ?: fallback
    }

    fun normalizeDateIsoOrBlank(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return parseDateOrNull(raw)?.format(isoDateFormatter) ?: ""
    }

    fun parseTimeOrNull(timeStr: String?): LocalTime? {
        if (timeStr.isNullOrBlank()) return null
        val normalized = timeStr.trim()
            .replace(".", ":")
            .uppercase(Locale.US)
            .replace(Regex("\\s+"), " ")
        val candidates = listOf(
            timeFormatter24,
            DateTimeFormatter.ofPattern("H:mm", Locale.US),
            DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("H:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("hh:mm a", Locale.US),
            DateTimeFormatter.ofPattern("h:mm a", Locale.US),
            DateTimeFormatter.ofPattern("hh:mma", Locale.US),
            DateTimeFormatter.ofPattern("h:mma", Locale.US)
        )
        for (formatter in candidates) {
            try {
                return LocalTime.parse(normalized, formatter)
            } catch (_: Exception) {}
        }
        return null
    }

    fun normalizeTime24(raw: String?, fallback: String = "09:00"): String {
        return parseTimeOrNull(raw)?.format(timeFormatter24) ?: fallback
    }

    fun toMinutesOfDay(timeStr: String?): Int? {
        val parsed = parseTimeOrNull(timeStr) ?: return null
        return parsed.hour * 60 + parsed.minute
    }

    fun minutesToTime24(totalMinutes: Int): String {
        val clamped = totalMinutes.coerceIn(0, 23 * 60 + 59)
        return LocalTime.of(clamped / 60, clamped % 60).format(timeFormatter24)
    }

    fun formatDateToHuman(dateIso: String): String {
        return try {
            val date = parseDateOrNull(dateIso) ?: return dateIso
            val dayOfWeek = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            val month = date.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            "$dayOfWeek, ${date.dayOfMonth} $month ${date.year}"
        } catch (e: Exception) {
            dateIso
        }
    }

    fun formatTime(timeStr: String, use24Hr: Boolean = false): String {
        return try {
            val time = parseTimeOrNull(timeStr) ?: return timeStr
            if (use24Hr) {
                time.format(timeFormatter24)
            } else {
                time.format(timeFormatter12)
            }
        } catch (e: Exception) {
            timeStr
        }
    }

    fun getDayOfWeekInt(dateIso: String): Int {
        return try {
            val date = parseDateOrNull(dateIso) ?: return 1
            date.dayOfWeek.value // 1 = Monday, 7 = Sunday
        } catch (e: Exception) {
            1
        }
    }

    fun getDayOfWeekName(dayOfWeek: Int): String {
        return try {
            java.time.DayOfWeek.of(dayOfWeek.coerceIn(1, 7)).getDisplayName(TextStyle.FULL, Locale.getDefault())
        } catch (e: Exception) {
            "Monday"
        }
    }

    fun calculateDurationMinutes(startTime: String, endTime: String): Int {
        return try {
            val start = parseTimeOrNull(startTime) ?: return 60
            val end = parseTimeOrNull(endTime) ?: return 60
            var minutes = (end.toSecondOfDay() - start.toSecondOfDay()) / 60
            if (minutes <= 0) minutes += 24 * 60 // Handle overnight class
            minutes
        } catch (e: Exception) {
            60
        }
    }
}
