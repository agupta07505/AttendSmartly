/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.location

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.agupta07505.attendsmartly.AttendSmartlyApplication
import com.agupta07505.attendsmartly.domain.calculator.AutoAttendanceWindowHelper
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.receiver.GeofenceBroadcastReceiver
import com.agupta07505.attendsmartly.util.DateUtils
import com.agupta07505.attendsmartly.util.LocationHelper
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Schedules on-demand, window-bounded alarms for auto-attendance so location is
 * queried ONLY inside a class's configured verification window.
 */
object AutoAttendanceScheduler {

    private const val PREFS_ALARMS = "auto_attendance_alarms"
    private const val KEY_ACTIVE_REQUEST_CODES = "active_request_codes"
    private const val PREFS_TRACKER = "location_attendance_tracker"

    private fun buildCheckPendingIntent(
        context: Context,
        requestCode: Int,
        timetableEntryId: Long
    ): PendingIntent {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java).apply {
            action = GeofenceBroadcastReceiver.ACTION_WINDOW_CHECK
            putExtra(GeofenceBroadcastReceiver.EXTRA_ENTRY_ID, timetableEntryId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun startRequestCode(entryId: Long): Int = ((entryId.toInt() and 0x0FFFFFFF) * 10) + 1
    private fun followUpRequestCode(entryId: Long): Int = ((entryId.toInt() and 0x0FFFFFFF) * 10) + 2

    fun scheduleAlarm(
        context: Context,
        requestCode: Int,
        timetableEntryId: Long,
        triggerAtMillis: Long
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildCheckPendingIntent(context, requestCode, timetableEntryId)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
            val prefs = context.getSharedPreferences(PREFS_ALARMS, Context.MODE_PRIVATE)
            val existing = prefs.getStringSet(KEY_ACTIVE_REQUEST_CODES, emptySet())?.toMutableSet() ?: mutableSetOf()
            existing.add("$requestCode:$timetableEntryId")
            prefs.edit().putStringSet(KEY_ACTIVE_REQUEST_CODES, existing).apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun scheduleFollowUpCheck(
        context: Context,
        timetableEntryId: Long,
        delayMillis: Long
    ) {
        val triggerAtMillis = System.currentTimeMillis() + delayMillis.coerceAtLeast(15_000L)
        scheduleAlarm(context, followUpRequestCode(timetableEntryId), timetableEntryId, triggerAtMillis)
    }

    fun cancelForEntry(context: Context, timetableEntryId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val codes = listOf(startRequestCode(timetableEntryId), followUpRequestCode(timetableEntryId))
        for (code in codes) {
            try {
                alarmManager.cancel(buildCheckPendingIntent(context, code, timetableEntryId))
            } catch (_: Exception) {}
        }
        val prefs = context.getSharedPreferences(PREFS_ALARMS, Context.MODE_PRIVATE)
        val existing = prefs.getStringSet(KEY_ACTIVE_REQUEST_CODES, emptySet())?.toMutableSet() ?: return
        existing.removeAll { it.endsWith(":$timetableEntryId") }
        prefs.edit().putStringSet(KEY_ACTIVE_REQUEST_CODES, existing).apply()
    }

    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val prefs = context.getSharedPreferences(PREFS_ALARMS, Context.MODE_PRIVATE)
        val existing = prefs.getStringSet(KEY_ACTIVE_REQUEST_CODES, emptySet()) ?: emptySet()
        for (item in existing) {
            val parts = item.split(":")
            val code = parts.getOrNull(0)?.toIntOrNull() ?: continue
            val entryId = parts.getOrNull(1)?.toLongOrNull() ?: -1L
            try {
                alarmManager.cancel(buildCheckPendingIntent(context, code, entryId))
            } catch (_: Exception) {}
        }
        prefs.edit().remove(KEY_ACTIVE_REQUEST_CODES).apply()
    }

    /**
     * Inspects today's remaining unmarked location-enabled classes and schedules
     * window-start alarms + finite-expiration geofences. Cancels everything if disabled,
     * on holidays, outside semester, or when no location classes remain.
     */
    suspend fun scheduleForToday(context: Context) {
        try {
            val app = context.applicationContext as? AttendSmartlyApplication ?: return
            val prefs = app.userPreferencesRepository.userPreferencesFlow.first()

            if (!prefs.autoAttendanceEnabled || !LocationHelper.hasLocationPermission(context)) {
                cancelAll(context)
                ClassGeofenceManager.removeGeofences(context)
                return
            }

            val todayIso = DateUtils.todayIso()
            if (prefs.trackBySemester) {
                if (prefs.semesterStartDate.isNotBlank() && todayIso < prefs.semesterStartDate) {
                    cancelAll(context)
                    ClassGeofenceManager.removeGeofences(context)
                    return
                }
                if (prefs.semesterEndDate.isNotBlank() && todayIso > prefs.semesterEndDate) {
                    cancelAll(context)
                    ClassGeofenceManager.removeGeofences(context)
                    return
                }
            }

            val repository = app.repository
            if (repository.getHolidayByDate(todayIso) != null) {
                cancelAll(context)
                ClassGeofenceManager.removeGeofences(context)
                return
            }

            val dayOfWeek = DateUtils.getDayOfWeekInt(todayIso)
            val entries = repository.getTimetableForDayAndDate(dayOfWeek, todayIso).first()
            val subjects = repository.allSubjects.first().associateBy { it.id }
            val sessions = repository.getSessionsForDate(todayIso).first()
            val allUnits = repository.allUnits.first()
            val trackerPrefs = context.getSharedPreferences(PREFS_TRACKER, Context.MODE_PRIVATE)

            val today = LocalDate.now()
            val now = LocalTime.now()
            val nowMillis = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()

            var activeOrUpcomingCount = 0

            for (entry in entries) {
                val subject = subjects[entry.subjectId] ?: continue
                if (subject.isArchived) continue

                val hasCoords = (entry.latitude != null && entry.longitude != null) ||
                    (subject.latitude != null && subject.longitude != null)
                if (!hasCoords) continue

                val session = sessions.find {
                    (it.timetableEntryId != null && it.timetableEntryId == entry.id) ||
                        (it.subjectId == entry.subjectId && it.startTime == entry.startTime)
                }
                if (session?.rescheduledToDate != null) {
                    cancelForEntry(context, entry.id)
                    continue
                }
                val sessionUnits = if (session != null) allUnits.filter { it.sessionId == session.id } else emptyList()
                val alreadyMarked = sessionUnits.any { it.status != AttendanceStatus.UNMARKED.name }
                if (alreadyMarked) {
                    cancelForEntry(context, entry.id)
                    continue
                }

                val window = AutoAttendanceWindowHelper.resolveCheckWindow(
                    entry = entry,
                    defaultDwellMinutes = prefs.autoAttendanceDwellMinutes,
                    defaultTiming = prefs.autoAttendanceCheckTiming
                )
                    ?: continue
                val trackerKey = "first_seen_${entry.id}_${todayIso}_${window.windowStart}"
                val firstSeen = trackerPrefs.getLong(trackerKey, 0L)

                val windowStartTime = DateUtils.parseTimeOrNull(window.windowStart) ?: continue
                val windowStartMillis = LocalDateTime.of(today, windowStartTime)
                    .atZone(zone).toInstant().toEpochMilli()
                val windowEndMillis = windowStartMillis + ((window.windowEndMinute - window.windowStartMinute) * 60_000L)

                if (nowMillis > windowEndMillis + window.completionGraceMillis) {
                    cancelForEntry(context, entry.id)
                    continue
                }

                activeOrUpcomingCount++

                if (AutoAttendanceWindowHelper.isBeforeCheckWindow(now, window)) {
                    scheduleAlarm(context, startRequestCode(entry.id), entry.id, windowStartMillis)
                } else {
                    val nextDelay = AutoAttendanceWindowHelper.computeNextCheckDelayMillis(
                        nowMillis = nowMillis,
                        windowEndMillis = windowEndMillis,
                        firstSeenMillis = firstSeen.takeIf { it > 0L },
                        effectiveRequiredMillis = window.effectiveRequiredMillis
                    )
                    if (nextDelay != null) {
                        scheduleFollowUpCheck(context, entry.id, nextDelay)
                    }
                }
            }

            if (activeOrUpcomingCount == 0) {
                ClassGeofenceManager.removeGeofences(context)
            } else {
                ClassGeofenceManager.registerGeofencesForDay(context, todayIso)
            }
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }
}
