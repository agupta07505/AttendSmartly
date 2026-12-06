/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.location

import android.content.Context
import android.content.SharedPreferences
import com.agupta07505.attendsmartly.AttendSmartlyApplication
import com.agupta07505.attendsmartly.data.local.entity.AttendanceSessionEntity
import com.agupta07505.attendsmartly.data.local.entity.AttendanceUnitEntity
import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.data.local.entity.TimetableEntryEntity
import com.agupta07505.attendsmartly.data.repository.AttendSmartlyRepository
import com.agupta07505.attendsmartly.domain.calculator.AutoAttendanceWindowHelper
import com.agupta07505.attendsmartly.domain.calculator.ResolvedCheckWindow
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.domain.model.ClassScheduleItem
import com.agupta07505.attendsmartly.notification.NotificationHelper
import com.agupta07505.attendsmartly.util.DateUtils
import com.agupta07505.attendsmartly.util.LocationHelper
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

sealed class LocationCheckResult {
    object NoPermission : LocationCheckResult()
    object Disabled : LocationCheckResult()
    object NoOngoingClass : LocationCheckResult()
    data class WaitingForWindow(val subjectName: String, val windowStart: String, val windowEnd: String) : LocationCheckResult()
    data class OutsideRange(val subjectName: String, val distanceMeters: Float, val radiusMeters: Int) : LocationCheckResult()
    data class Dwelling(val subjectName: String, val elapsedSeconds: Long, val targetSeconds: Long) : LocationCheckResult()
    data class AutoMarked(val subjectName: String, val room: String, val dwellMinutes: Int = 5) : LocationCheckResult()
    data class AlreadyMarked(val subjectName: String) : LocationCheckResult()
}

object LocationAttendanceManager {

    private const val PREFS_NAME = "location_attendance_tracker"

    private data class CandidateEntry(
        val entry: TimetableEntryEntity,
        val subject: SubjectEntity,
        val existingSession: AttendanceSessionEntity?,
        val window: ResolvedCheckWindow,
        val targetLat: Double,
        val targetLng: Double,
        val targetRadius: Int,
        val trackerKey: String,
        val firstSeenMillis: Long
    )

    /**
     * In-memory fast check (zero GPS calls) to determine whether any unmarked, location-enabled
     * schedule item is currently inside its configured verification window.
     */
    fun hasActiveCheckWindowInSchedule(
        context: Context,
        schedules: List<ClassScheduleItem>,
        defaultDwellMinutes: Int,
        defaultTiming: String = "FULL_CLASS",
        now: LocalTime = LocalTime.now()
    ): Boolean {
        val todayIso = DateUtils.todayIso()
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        for (item in schedules) {
            if (item.timetableEntry.id <= 0L) continue
            if (item.isHoliday || item.isRescheduledAway) continue
            val hasCoords = (item.timetableEntry.latitude != null && item.timetableEntry.longitude != null) ||
                (item.subject.latitude != null && item.subject.longitude != null)
            if (!hasCoords) continue
            val alreadyMarked = item.units.any { it.status != AttendanceStatus.UNMARKED.name }
            if (alreadyMarked) continue

            val window = AutoAttendanceWindowHelper.resolveCheckWindow(
                entry = item.timetableEntry,
                defaultDwellMinutes = defaultDwellMinutes,
                defaultTiming = defaultTiming
            ) ?: continue
            val trackerKey = buildTrackerKey(item.timetableEntry.id, todayIso, window.windowStart)
            val hasActiveFirstSeen = sharedPrefs.getLong(trackerKey, 0L) > 0L
            if (AutoAttendanceWindowHelper.isTimeWithinCheckWindow(now, window, hasActiveFirstSeen)) {
                return true
            }
        }
        return false
    }

    suspend fun checkOngoingClassPresence(context: Context): LocationCheckResult {
        val app = context.applicationContext as AttendSmartlyApplication
        val prefs = app.userPreferencesRepository.userPreferencesFlow.first()

        if (!prefs.autoAttendanceEnabled) {
            return LocationCheckResult.Disabled
        }

        if (!LocationHelper.hasLocationPermission(context)) {
            return LocationCheckResult.NoPermission
        }

        val todayIso = DateUtils.todayIso()

        if (prefs.trackBySemester) {
            if (prefs.semesterStartDate.isNotBlank() && todayIso < prefs.semesterStartDate) {
                return LocationCheckResult.NoOngoingClass
            }
            if (prefs.semesterEndDate.isNotBlank() && todayIso > prefs.semesterEndDate) {
                return LocationCheckResult.NoOngoingClass
            }
        }

        val repository = app.repository
        if (repository.getHolidayByDate(todayIso) != null) {
            return LocationCheckResult.NoOngoingClass
        }

        val dayOfWeek = DateUtils.getDayOfWeekInt(todayIso)
        val timetable = repository.getTimetableForDayAndDate(dayOfWeek, todayIso).first()
        val allSubjects = repository.allSubjects.first().associateBy { it.id }
        val todaySessions = repository.getSessionsForDate(todayIso).first()
        val allUnits = repository.allUnits.first()
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = LocalTime.now()

        val activeCandidates = mutableListOf<CandidateEntry>()
        var upcomingWaitingResult: LocationCheckResult.WaitingForWindow? = null
        var alreadyMarkedResult: LocationCheckResult.AlreadyMarked? = null

        for (entry in timetable) {
            val subject = allSubjects[entry.subjectId] ?: continue
            if (subject.isArchived) continue

            val targetLat = entry.latitude ?: subject.latitude
            val targetLng = entry.longitude ?: subject.longitude
            if (targetLat == null || targetLng == null) continue

            val session = todaySessions.find {
                (it.timetableEntryId != null && it.timetableEntryId == entry.id) ||
                    (it.subjectId == entry.subjectId && it.startTime == entry.startTime)
            }
            if (session?.rescheduledToDate != null) continue

            val sessionUnits = if (session != null) allUnits.filter { it.sessionId == session.id } else emptyList()
            val anyMarked = sessionUnits.any { it.status != AttendanceStatus.UNMARKED.name }
            if (anyMarked) {
                if (alreadyMarkedResult == null && sessionUnits.all { it.status == AttendanceStatus.PRESENT.name }) {
                    alreadyMarkedResult = LocationCheckResult.AlreadyMarked(subject.name)
                }
                continue
            }

            val window = AutoAttendanceWindowHelper.resolveCheckWindow(
                entry = entry,
                defaultDwellMinutes = prefs.autoAttendanceDwellMinutes,
                defaultTiming = prefs.autoAttendanceCheckTiming
            )
                ?: continue
            val trackerKey = buildTrackerKey(entry.id, todayIso, window.windowStart)
            val firstSeen = sharedPrefs.getLong(trackerKey, 0L)
            val hasActiveFirstSeen = firstSeen > 0L

            if (AutoAttendanceWindowHelper.isTimeWithinCheckWindow(now, window, hasActiveFirstSeen)) {
                val targetRadius = entry.locationRadiusMeters.takeIf { it > 0 }
                    ?: subject.locationRadiusMeters.takeIf { it > 0 }
                    ?: prefs.autoAttendanceRadiusMeters
                activeCandidates.add(
                    CandidateEntry(
                        entry = entry,
                        subject = subject,
                        existingSession = session,
                        window = window,
                        targetLat = targetLat,
                        targetLng = targetLng,
                        targetRadius = targetRadius,
                        trackerKey = trackerKey,
                        firstSeenMillis = firstSeen
                    )
                )
            } else {
                // Clean up stale tracker once the window expires
                if (hasActiveFirstSeen && !AutoAttendanceWindowHelper.isBeforeCheckWindow(now, window)) {
                    sharedPrefs.edit().remove(trackerKey).apply()
                } else if (AutoAttendanceWindowHelper.isBeforeCheckWindow(now, window) && upcomingWaitingResult == null) {
                    upcomingWaitingResult = LocationCheckResult.WaitingForWindow(
                        subjectName = subject.name,
                        windowStart = window.windowStart,
                        windowEnd = window.windowEnd
                    )
                }
            }
        }

        // Zero location wakeups when no class is currently inside its verification window
        if (activeCandidates.isEmpty()) {
            return alreadyMarkedResult ?: upcomingWaitingResult ?: LocationCheckResult.NoOngoingClass
        }

        val primaryCandidate = activeCandidates.first()
        val userLocation = LocationHelper.getLocationForAutoAttendance(
            context = context,
            batteryMode = prefs.autoAttendanceBatteryMode,
            targetLat = primaryCandidate.targetLat,
            targetLng = primaryCandidate.targetLng,
            targetRadiusMeters = primaryCandidate.targetRadius
        ) ?: return LocationCheckResult.NoOngoingClass

        val currentTime = System.currentTimeMillis()
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()

        var autoMarkedResult: LocationCheckResult.AutoMarked? = null
        var dwellingResult: LocationCheckResult.Dwelling? = null
        var outsideResult: LocationCheckResult.OutsideRange? = null

        for (candidate in activeCandidates) {
            val distance = LocationHelper.distanceMeters(
                userLocation.latitude,
                userLocation.longitude,
                candidate.targetLat,
                candidate.targetLng
            )
            val windowStartTime = DateUtils.parseTimeOrNull(candidate.window.windowStart) ?: LocalTime.MIN
            val windowStartMillis = LocalDateTime.of(today, windowStartTime).atZone(zone).toInstant().toEpochMilli()
            val windowEndMillis = windowStartMillis + ((candidate.window.windowEndMinute - candidate.window.windowStartMinute) * 60_000L)

            if (distance <= candidate.targetRadius) {
                if (candidate.firstSeenMillis == 0L) {
                    sharedPrefs.edit().putLong(candidate.trackerKey, currentTime).apply()
                    AutoAttendanceWindowHelper.computeNextCheckDelayMillis(
                        nowMillis = currentTime,
                        windowEndMillis = windowEndMillis,
                        firstSeenMillis = currentTime,
                        effectiveRequiredMillis = candidate.window.effectiveRequiredMillis
                    )?.let { delay ->
                        AutoAttendanceScheduler.scheduleFollowUpCheck(context, candidate.entry.id, delay)
                    }
                    if (dwellingResult == null) {
                        dwellingResult = LocationCheckResult.Dwelling(
                            subjectName = candidate.subject.name,
                            elapsedSeconds = 0L,
                            targetSeconds = candidate.window.effectiveRequiredMillis / 1000L
                        )
                    }
                } else {
                    val elapsedMillis = currentTime - candidate.firstSeenMillis
                    if (elapsedMillis >= candidate.window.effectiveRequiredMillis) {
                        val room = markEntryAutoPresent(
                            context = context,
                            repository = repository,
                            sharedPrefs = sharedPrefs,
                            entry = candidate.entry,
                            subject = candidate.subject,
                            existingSession = candidate.existingSession,
                            todayIso = todayIso,
                            trackerKey = candidate.trackerKey,
                            window = candidate.window
                        )
                        if (autoMarkedResult == null) {
                            autoMarkedResult = LocationCheckResult.AutoMarked(
                                subjectName = candidate.subject.name,
                                room = room,
                                dwellMinutes = candidate.window.requiredMinutes
                            )
                        }
                    } else {
                        AutoAttendanceWindowHelper.computeNextCheckDelayMillis(
                            nowMillis = currentTime,
                            windowEndMillis = windowEndMillis,
                            firstSeenMillis = candidate.firstSeenMillis,
                            effectiveRequiredMillis = candidate.window.effectiveRequiredMillis
                        )?.let { delay ->
                            AutoAttendanceScheduler.scheduleFollowUpCheck(context, candidate.entry.id, delay)
                        }
                        if (dwellingResult == null) {
                            dwellingResult = LocationCheckResult.Dwelling(
                                subjectName = candidate.subject.name,
                                elapsedSeconds = elapsedMillis / 1000L,
                                targetSeconds = candidate.window.effectiveRequiredMillis / 1000L
                            )
                        }
                    }
                }
            } else {
                sharedPrefs.edit().remove(candidate.trackerKey).apply()
                AutoAttendanceWindowHelper.computeNextCheckDelayMillis(
                    nowMillis = currentTime,
                    windowEndMillis = windowEndMillis,
                    firstSeenMillis = null,
                    effectiveRequiredMillis = candidate.window.effectiveRequiredMillis
                )?.let { delay ->
                    AutoAttendanceScheduler.scheduleFollowUpCheck(context, candidate.entry.id, delay)
                }
                if (outsideResult == null) {
                    outsideResult = LocationCheckResult.OutsideRange(
                        subjectName = candidate.subject.name,
                        distanceMeters = distance,
                        radiusMeters = candidate.targetRadius
                    )
                }
            }
        }

        return autoMarkedResult
            ?: dwellingResult
            ?: outsideResult
            ?: alreadyMarkedResult
            ?: upcomingWaitingResult
            ?: LocationCheckResult.NoOngoingClass
    }

    private suspend fun markEntryAutoPresent(
        context: Context,
        repository: AttendSmartlyRepository,
        sharedPrefs: SharedPreferences,
        entry: TimetableEntryEntity,
        subject: SubjectEntity,
        existingSession: AttendanceSessionEntity?,
        todayIso: String,
        trackerKey: String,
        window: ResolvedCheckWindow
    ): String {
        val windowLabel = if (window.hasCustomWindow) {
            " during ${DateUtils.formatTime(window.windowStart)}–${DateUtils.formatTime(window.windowEnd)}"
        } else {
            ""
        }
        val autoNote = "Auto-marked Present via location (${window.requiredMinutes}+ min$windowLabel)"

        val sessionId = if (existingSession != null) {
            val currentUnits = repository.getUnitsForSession(existingSession.id).first()
            val presentUnits = if (currentUnits.isNotEmpty()) {
                currentUnits.map { it.copy(status = AttendanceStatus.PRESENT.name, updatedAt = System.currentTimeMillis()) }
            } else {
                (0 until entry.attendanceUnitCount.coerceAtLeast(1)).map { idx ->
                    AttendanceUnitEntity(
                        sessionId = existingSession.id,
                        unitIndex = idx,
                        status = AttendanceStatus.PRESENT.name
                    )
                }
            }
            repository.createOrUpdateSessionWithUnits(
                existingSession.copy(
                    autoMarked = true,
                    notes = if (existingSession.notes.isBlank()) autoNote else existingSession.notes,
                    updatedAt = System.currentTimeMillis()
                ),
                presentUnits
            )
        } else {
            val newSession = AttendanceSessionEntity(
                subjectId = entry.subjectId,
                timetableEntryId = entry.id,
                sessionDate = todayIso,
                startTime = entry.startTime,
                endTime = entry.endTime,
                expectedUnitCount = entry.attendanceUnitCount,
                autoMarked = true,
                notes = autoNote
            )
            val units = (0 until entry.attendanceUnitCount.coerceAtLeast(1)).map { idx ->
                AttendanceUnitEntity(
                    sessionId = 0,
                    unitIndex = idx,
                    status = AttendanceStatus.PRESENT.name
                )
            }
            repository.createOrUpdateSessionWithUnits(newSession, units)
        }

        sharedPrefs.edit().remove(trackerKey).apply()
        AutoAttendanceScheduler.cancelForEntry(context, entry.id)
        ClassGeofenceManager.removeGeofenceById(context, "${entry.id}_${entry.subjectId}_$todayIso")

        val room = if (entry.roomOverride.isNotBlank()) entry.roomOverride else subject.room
        NotificationHelper.showAutoAttendanceNotification(
            context = context,
            notificationId = (entry.id * 100 + 77).toInt(),
            subjectName = subject.name,
            room = room,
            minutesDwell = window.requiredMinutes
        )
        return room
    }

    fun buildTrackerKey(entryId: Long, dateIso: String, windowStart: String): String {
        return "first_seen_${entryId}_${dateIso}_$windowStart"
    }
}
