/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.domain.calculator

import com.agupta07505.attendsmartly.data.local.entity.TimetableEntryEntity
import com.agupta07505.attendsmartly.util.DateUtils
import java.time.LocalTime

enum class AutoAttendanceWindowMode(val label: String) {
    FULL_CLASS("Full Class"),
    MID_CLASS("Mid Class"),
    START_OF_CLASS("Start"),
    END_OF_CLASS("End"),
    CUSTOM("Custom")
}

data class ResolvedCheckWindow(
    val windowStart: String,
    val windowEnd: String,
    val windowStartMinute: Int,
    val windowEndMinute: Int,
    val requiredMinutes: Int,
    val effectiveRequiredMillis: Long,
    val completionGraceMillis: Long,
    val hasCustomWindow: Boolean
)

/**
 * Pure Kotlin helper for resolving per-class auto-attendance verification windows,
 * computing presets (e.g. mid-class), and scheduling minimal follow-up check delays.
 */
object AutoAttendanceWindowHelper {

    fun resolveCheckWindow(
        entry: TimetableEntryEntity,
        defaultDwellMinutes: Int,
        defaultTiming: String = "FULL_CLASS"
    ): ResolvedCheckWindow? {
        val rawClassStart = DateUtils.toMinutesOfDay(entry.startTime) ?: return null
        val rawClassEnd = DateUtils.toMinutesOfDay(entry.endTime) ?: return null
        val adjustedClassEnd = if (rawClassEnd <= rawClassStart) rawClassEnd + 24 * 60 else rawClassEnd

        val rawWinStart = DateUtils.toMinutesOfDay(entry.autoMarkWindowStart)
        val rawWinEnd = DateUtils.toMinutesOfDay(entry.autoMarkWindowEnd)

        val validCustom = if (rawWinStart != null && rawWinEnd != null) {
            val adjWinStart = if (rawWinStart < rawClassStart && adjustedClassEnd > 24 * 60) rawWinStart + 24 * 60 else rawWinStart
            val adjWinEnd = if (rawWinEnd <= adjWinStart) rawWinEnd + 24 * 60 else rawWinEnd
            if (adjWinStart >= rawClassStart && adjWinEnd <= adjustedClassEnd && adjWinEnd > adjWinStart) {
                adjWinStart to adjWinEnd
            } else {
                null
            }
        } else {
            null
        }

        val defaultMode = try {
            AutoAttendanceWindowMode.valueOf(defaultTiming)
        } catch (_: Exception) {
            AutoAttendanceWindowMode.FULL_CLASS
        }

        val requestedDurationForPreset = (entry.autoMarkRequiredMinutes ?: defaultDwellMinutes).coerceAtLeast(1)
        val fallbackPreset = if (validCustom == null &&
            defaultMode != AutoAttendanceWindowMode.FULL_CLASS &&
            defaultMode != AutoAttendanceWindowMode.CUSTOM
        ) {
            val (pStart, pEnd) = computePresetWindow(entry.startTime, entry.endTime, defaultMode, requestedDurationForPreset)
            val pStartMin = DateUtils.toMinutesOfDay(pStart)
            val pEndMin = DateUtils.toMinutesOfDay(pEnd)
            if (pStartMin != null && pEndMin != null) {
                val adjPStart = if (pStartMin < rawClassStart && adjustedClassEnd > 24 * 60) pStartMin + 24 * 60 else pStartMin
                val adjPEnd = if (pEndMin <= adjPStart) pEndMin + 24 * 60 else pEndMin
                if (adjPStart >= rawClassStart && adjPEnd <= adjustedClassEnd && adjPEnd > adjPStart) {
                    adjPStart to adjPEnd
                } else {
                    null
                }
            } else {
                null
            }
        } else {
            null
        }

        val chosenWindow = validCustom ?: fallbackPreset
        val winStartMin = chosenWindow?.first ?: rawClassStart
        val winEndMin = chosenWindow?.second ?: adjustedClassEnd
        val hasCustomWindow = chosenWindow != null

        val windowSpanMinutes = (winEndMin - winStartMin).coerceAtLeast(1)
        val requestedMinutes = (entry.autoMarkRequiredMinutes ?: defaultDwellMinutes).coerceAtLeast(1)
        val clampedRequiredMinutes = requestedMinutes.coerceAtMost(windowSpanMinutes)

        val windowSpanMillis = windowSpanMinutes * 60_000L
        val effectiveRequiredMillis = if (clampedRequiredMinutes >= windowSpanMinutes) {
            // When user requires presence across the entire configured window (e.g., 10 min in 10:00-10:10),
            // allow a small GPS acquisition margin so a few seconds of fix latency don't reject a valid presence.
            val acquisitionMargin = minOf(60_000L, (windowSpanMillis * 15L) / 100L)
            (windowSpanMillis - acquisitionMargin).coerceAtLeast(30_000L)
        } else {
            clampedRequiredMinutes * 60_000L
        }

        val completionGraceMillis = if (clampedRequiredMinutes >= windowSpanMinutes) 90_000L else 60_000L

        return ResolvedCheckWindow(
            windowStart = DateUtils.minutesToTime24(winStartMin % (24 * 60)),
            windowEnd = DateUtils.minutesToTime24(winEndMin % (24 * 60)),
            windowStartMinute = winStartMin,
            windowEndMinute = winEndMin,
            requiredMinutes = clampedRequiredMinutes,
            effectiveRequiredMillis = effectiveRequiredMillis,
            completionGraceMillis = completionGraceMillis,
            hasCustomWindow = hasCustomWindow
        )
    }

    fun isTimeWithinCheckWindow(
        now: LocalTime,
        window: ResolvedCheckWindow,
        hasActiveFirstSeen: Boolean
    ): Boolean {
        val nowMillis = (now.hour * 3600L + now.minute * 60L + now.second) * 1000L
        val adjustedNowMillis = if (window.windowEndMinute >= 24 * 60 && now.hour * 60 + now.minute < window.windowStartMinute) {
            nowMillis + 24 * 60 * 60_000L
        } else {
            nowMillis
        }
        val startMillis = window.windowStartMinute * 60_000L
        val endMillis = window.windowEndMinute * 60_000L

        if (adjustedNowMillis < startMillis) return false
        if (adjustedNowMillis <= endMillis) return true
        return hasActiveFirstSeen && adjustedNowMillis <= endMillis + window.completionGraceMillis
    }

    fun isBeforeCheckWindow(now: LocalTime, window: ResolvedCheckWindow): Boolean {
        val nowMinutes = now.hour * 60 + now.minute
        return nowMinutes < window.windowStartMinute
    }

    fun computePresetWindow(
        classStart: String,
        classEnd: String,
        mode: AutoAttendanceWindowMode,
        durationMinutes: Int
    ): Pair<String?, String?> {
        if (mode == AutoAttendanceWindowMode.FULL_CLASS) {
            return Pair(null, null)
        }
        val startMin = DateUtils.toMinutesOfDay(classStart) ?: return Pair(null, null)
        val rawEndMin = DateUtils.toMinutesOfDay(classEnd) ?: return Pair(null, null)
        val endMin = if (rawEndMin <= startMin) rawEndMin + 24 * 60 else rawEndMin
        val classSpan = (endMin - startMin).coerceAtLeast(1)
        val safeDur = durationMinutes.coerceIn(1, classSpan)

        val (wStart, wEnd) = when (mode) {
            AutoAttendanceWindowMode.MID_CLASS -> {
                val mid = (startMin + endMin) / 2
                val s = (mid - safeDur / 2).coerceAtLeast(startMin)
                val e = (s + safeDur).coerceAtMost(endMin)
                val adjustedS = (e - safeDur).coerceAtLeast(startMin)
                adjustedS to e
            }
            AutoAttendanceWindowMode.START_OF_CLASS -> {
                startMin to (startMin + safeDur).coerceAtMost(endMin)
            }
            AutoAttendanceWindowMode.END_OF_CLASS -> {
                (endMin - safeDur).coerceAtLeast(startMin) to endMin
            }
            AutoAttendanceWindowMode.CUSTOM -> {
                startMin to endMin
            }
            AutoAttendanceWindowMode.FULL_CLASS -> return Pair(null, null)
        }

        return Pair(
            DateUtils.minutesToTime24(wStart % (24 * 60)),
            DateUtils.minutesToTime24(wEnd % (24 * 60))
        )
    }

    fun detectPresetMode(
        classStart: String,
        classEnd: String,
        windowStart: String?,
        windowEnd: String?,
        requiredMinutes: Int
    ): AutoAttendanceWindowMode {
        if (windowStart.isNullOrBlank() || windowEnd.isNullOrBlank()) {
            return AutoAttendanceWindowMode.FULL_CLASS
        }
        val normStart = DateUtils.normalizeTime24(windowStart, "")
        val normEnd = DateUtils.normalizeTime24(windowEnd, "")
        if (normStart.isBlank() || normEnd.isBlank()) return AutoAttendanceWindowMode.FULL_CLASS

        val normClassStart = DateUtils.normalizeTime24(classStart, "")
        val normClassEnd = DateUtils.normalizeTime24(classEnd, "")
        if (normStart == normClassStart && normEnd == normClassEnd) {
            return AutoAttendanceWindowMode.FULL_CLASS
        }

        val winSpan = DateUtils.calculateDurationMinutes(normStart, normEnd)
        val checkDur = requiredMinutes.coerceAtLeast(1).let { if (winSpan == it) it else winSpan }

        val midPreset = computePresetWindow(normClassStart, normClassEnd, AutoAttendanceWindowMode.MID_CLASS, checkDur)
        if (midPreset.first == normStart && midPreset.second == normEnd) return AutoAttendanceWindowMode.MID_CLASS

        val startPreset = computePresetWindow(normClassStart, normClassEnd, AutoAttendanceWindowMode.START_OF_CLASS, checkDur)
        if (startPreset.first == normStart && startPreset.second == normEnd) return AutoAttendanceWindowMode.START_OF_CLASS

        val endPreset = computePresetWindow(normClassStart, normClassEnd, AutoAttendanceWindowMode.END_OF_CLASS, checkDur)
        if (endPreset.first == normStart && endPreset.second == normEnd) return AutoAttendanceWindowMode.END_OF_CLASS

        return AutoAttendanceWindowMode.CUSTOM
    }

    /**
     * Computes delay in milliseconds until the next on-demand location check, or null if no
     * further check is needed for this window (e.g., completed or insufficient time left).
     */
    fun computeNextCheckDelayMillis(
        nowMillis: Long,
        windowEndMillis: Long,
        firstSeenMillis: Long?,
        effectiveRequiredMillis: Long
    ): Long? {
        if (firstSeenMillis != null && firstSeenMillis > 0L) {
            val elapsed = (nowMillis - firstSeenMillis).coerceAtLeast(0L)
            val remaining = effectiveRequiredMillis - elapsed
            if (remaining <= 0L) return null

            // For longer dwell windows (>= 6m), verify once near the midpoint so presence isn't spoofed
            // by checking only at start and end.
            val halfTarget = effectiveRequiredMillis / 2L
            if (effectiveRequiredMillis >= 6 * 60_000L && elapsed < halfTarget - 30_000L) {
                return (halfTarget - elapsed + 2_000L).coerceAtLeast(60_000L)
            }

            return (remaining + 3_000L).coerceAtLeast(15_000L)
        }

        val timeLeftInWindow = windowEndMillis - nowMillis
        if (timeLeftInWindow < effectiveRequiredMillis - 60_000L) {
            // Not enough time left in the window to complete the required dwell
            return null
        }

        // Retry at most every 2 minutes while waiting for late arrival inside the window
        return minOf(120_000L, maxOf(60_000L, timeLeftInWindow / 3L))
    }
}
