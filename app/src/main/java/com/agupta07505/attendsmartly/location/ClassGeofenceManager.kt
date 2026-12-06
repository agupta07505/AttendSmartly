/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.location

import android.annotation.SuppressLint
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
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object ClassGeofenceManager {

    private fun getGeofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java).apply {
            action = GeofenceBroadcastReceiver.ACTION_GEOFENCE_EVENT
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 1001, intent, flags)
    }

    /**
     * Registers finite-duration geofences ONLY for unmarked, non-rescheduled classes whose
     * check window has not yet ended. Geofences automatically expire at window end rather
     * than running 24/7.
     */
    @SuppressLint("MissingPermission")
    suspend fun registerGeofencesForDay(context: Context, dateIso: String = DateUtils.todayIso()) {
        try {
            if (!LocationHelper.isGooglePlayServicesAvailable(context)) return
            if (!LocationHelper.hasFineLocationPermission(context)) return
            if (!LocationHelper.hasBackgroundLocationPermission(context)) return

            val app = context.applicationContext as AttendSmartlyApplication
            val prefs = app.userPreferencesRepository.userPreferencesFlow.first()
            if (!prefs.autoAttendanceEnabled) {
                removeGeofences(context)
                return
            }

            val repository = app.repository
            if (repository.getHolidayByDate(dateIso) != null) {
                removeGeofences(context)
                return
            }

            val dayOfWeek = DateUtils.getDayOfWeekInt(dateIso)
            val entries = repository.getTimetableForDayAndDate(dayOfWeek, dateIso).first()
            val allSubjects = repository.allSubjects.first().associateBy { it.id }
            val sessions = repository.getSessionsForDate(dateIso).first()
            val allUnits = repository.allUnits.first()

            val targetDate = DateUtils.parseDateOrNull(dateIso) ?: LocalDate.now()
            val nowMillis = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()

            val geofenceList = mutableListOf<Geofence>()

            for (entry in entries) {
                val subject = allSubjects[entry.subjectId] ?: continue
                if (subject.isArchived) continue

                val lat = entry.latitude ?: subject.latitude
                val lng = entry.longitude ?: subject.longitude
                if (lat == null || lng == null) continue

                val session = sessions.find {
                    (it.timetableEntryId != null && it.timetableEntryId == entry.id) ||
                        (it.subjectId == entry.subjectId && it.startTime == entry.startTime)
                }
                if (session?.rescheduledToDate != null) continue
                val sessionUnits = if (session != null) allUnits.filter { it.sessionId == session.id } else emptyList()
                if (sessionUnits.any { it.status != AttendanceStatus.UNMARKED.name }) continue

                val window = AutoAttendanceWindowHelper.resolveCheckWindow(
                    entry = entry,
                    defaultDwellMinutes = prefs.autoAttendanceDwellMinutes,
                    defaultTiming = prefs.autoAttendanceCheckTiming
                )
                    ?: continue
                val windowStartTime = DateUtils.parseTimeOrNull(window.windowStart) ?: continue
                val windowStartMillis = LocalDateTime.of(targetDate, windowStartTime)
                    .atZone(zone).toInstant().toEpochMilli()
                val windowEndMillis = windowStartMillis + ((window.windowEndMinute - window.windowStartMinute) * 60_000L)
                val remainingMillis = (windowEndMillis + window.completionGraceMillis) - nowMillis
                if (remainingMillis <= 0L) continue

                val radius = entry.locationRadiusMeters.takeIf { it > 0 }
                    ?: subject.locationRadiusMeters.takeIf { it > 0 }
                    ?: prefs.autoAttendanceRadiusMeters

                val requestId = "${entry.id}_${entry.subjectId}_${dateIso}"
                val loiteringMillis = window.effectiveRequiredMillis.coerceIn(30_000L, 60 * 60_000L).toInt()

                val geofence = Geofence.Builder()
                    .setRequestId(requestId)
                    .setCircularRegion(lat, lng, radius.toFloat())
                    .setExpirationDuration(remainingMillis.coerceAtLeast(60_000L))
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_DWELL)
                    .setLoiteringDelay(loiteringMillis)
                    .build()

                geofenceList.add(geofence)
            }

            if (geofenceList.isEmpty()) {
                removeGeofences(context)
                return
            }

            val geofencingClient = LocationServices.getGeofencingClient(context)
            val request = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_DWELL)
                .addGeofences(geofenceList)
                .build()

            geofencingClient.addGeofences(request, getGeofencePendingIntent(context))
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }

    fun removeGeofenceById(context: Context, requestId: String) {
        try {
            if (!LocationHelper.isGooglePlayServicesAvailable(context)) return
            LocationServices.getGeofencingClient(context).removeGeofences(listOf(requestId))
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }

    fun removeGeofences(context: Context) {
        try {
            if (!LocationHelper.isGooglePlayServicesAvailable(context)) return
            val geofencingClient = LocationServices.getGeofencingClient(context)
            geofencingClient.removeGeofences(getGeofencePendingIntent(context))
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }
}
