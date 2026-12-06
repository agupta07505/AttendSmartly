/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.agupta07505.attendsmartly.worker.AutoAttendanceCheckWorker
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent

class GeofenceBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_WINDOW_CHECK) {
            AutoAttendanceCheckWorker.enqueueCheck(context)
            return
        }

        val geofencingEvent = try {
            GeofencingEvent.fromIntent(intent)
        } catch (_: Throwable) {
            null
        } ?: return

        if (geofencingEvent.hasError()) return

        if (geofencingEvent.geofenceTransition == Geofence.GEOFENCE_TRANSITION_DWELL) {
            // Route through LocationAttendanceManager via WorkManager so window rules,
            // holiday guards, and dwell-start timestamps inside custom windows are strictly enforced.
            AutoAttendanceCheckWorker.enqueueCheck(context)
        }
    }

    companion object {
        const val ACTION_GEOFENCE_EVENT = "com.agupta07505.attendsmartly.ACTION_GEOFENCE_EVENT"
        const val ACTION_WINDOW_CHECK = "com.agupta07505.attendsmartly.ACTION_WINDOW_CHECK"
        const val EXTRA_ENTRY_ID = "extra_entry_id"
    }
}
