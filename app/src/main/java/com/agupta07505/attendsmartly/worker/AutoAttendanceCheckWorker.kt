/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.agupta07505.attendsmartly.location.AutoAttendanceScheduler
import com.agupta07505.attendsmartly.location.LocationAttendanceManager

/**
 * One-shot worker triggered by window-start / dwell checkpoint alarms or geofence events.
 * Performs a single optimized location check without blocking a BroadcastReceiver past ANR limits.
 */
class AutoAttendanceCheckWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            LocationAttendanceManager.checkOngoingClassPresence(context)
            AutoAttendanceScheduler.scheduleForToday(context)
            Result.success()
        } catch (e: Throwable) {
            e.printStackTrace()
            Result.success()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "AttendSmartly_auto_attendance_check"

        fun enqueueCheck(context: Context) {
            try {
                val request = OneTimeWorkRequestBuilder<AutoAttendanceCheckWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()

                WorkManager.getInstance(context).enqueueUniqueWork(
                    UNIQUE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }
}
