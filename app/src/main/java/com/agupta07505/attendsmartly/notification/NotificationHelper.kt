/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.notification

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import com.agupta07505.attendsmartly.MainActivity
import com.agupta07505.attendsmartly.R
import com.agupta07505.attendsmartly.receiver.ReminderNotificationReceiver

object NotificationHelper {

    const val CHANNEL_ID = "AttendSmartly_class_reminders"
    const val CHANNEL_NAME = "Class Reminders"

    const val CHANNEL_AUTO_ATTENDANCE_ID = "AttendSmartly_auto_attendance"
    const val CHANNEL_AUTO_ATTENDANCE_NAME = "Auto-Attendance Alerts"

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            
            val reminderChannel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reminders for upcoming college classes"
                enableVibration(true)
            }
            manager.createNotificationChannel(reminderChannel)

            val autoChannel = NotificationChannel(
                CHANNEL_AUTO_ATTENDANCE_ID,
                CHANNEL_AUTO_ATTENDANCE_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications when attendance is automatically marked via location"
                enableVibration(true)
            }
            manager.createNotificationChannel(autoChannel)
        }
    }

    fun showClassReminderNotification(
        context: Context,
        notificationId: Int,
        sessionId: Long,
        subjectName: String,
        startTime: String,
        room: String,
        teacher: String,
        durationMinutes: Int,
        unitCount: Int,
        minutesBefore: Int
    ) {
        createNotificationChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Present action
        val presentIntent = Intent(context, ReminderNotificationReceiver::class.java).apply {
            action = ReminderNotificationReceiver.ACTION_MARK_PRESENT
            putExtra(ReminderNotificationReceiver.EXTRA_SESSION_ID, sessionId)
            putExtra(ReminderNotificationReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val presentPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 1,
            presentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Absent action
        val absentIntent = Intent(context, ReminderNotificationReceiver::class.java).apply {
            action = ReminderNotificationReceiver.ACTION_MARK_ABSENT
            putExtra(ReminderNotificationReceiver.EXTRA_SESSION_ID, sessionId)
            putExtra(ReminderNotificationReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val absentPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 2,
            absentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val locationInfo = if (room.isNotBlank()) " in $room" else ""
        val teacherInfo = if (teacher.isNotBlank()) " with $teacher" else ""
        val timeMessage = if (minutesBefore > 0) "starts in $minutesBefore mins at $startTime" else "starts now at $startTime"
        
        val contentText = "$subjectName$locationInfo$teacherInfo ($durationMinutes mins • $unitCount ${if (unitCount == 1) "unit" else "units"}) $timeMessage."

        val appIconLarge = try {
            BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
        } catch (_: Exception) {
            null
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .apply {
                if (appIconLarge != null) {
                    setLargeIcon(appIconLarge)
                }
            }
            .setContentTitle("Upcoming Class: $subjectName")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent)
            .addAction(0, "Mark Present", presentPendingIntent)
            .addAction(0, "Mark Absent", absentPendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notificationId, builder.build())
    }

    fun scheduleAlarm(
        context: Context,
        triggerAtMillis: Long,
        sessionId: Long,
        subjectName: String,
        startTime: String,
        room: String = "",
        teacher: String = "",
        durationMinutes: Int = 60,
        unitCount: Int = 1,
        minutesBefore: Int = 10,
        scheduledDate: String = ""
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderNotificationReceiver::class.java).apply {
            action = ReminderNotificationReceiver.ACTION_TRIGGER_REMINDER
            putExtra(ReminderNotificationReceiver.EXTRA_SESSION_ID, sessionId)
            putExtra(ReminderNotificationReceiver.EXTRA_SUBJECT_NAME, subjectName)
            putExtra(ReminderNotificationReceiver.EXTRA_START_TIME, startTime)
            putExtra(ReminderNotificationReceiver.EXTRA_ROOM, room)
            putExtra(ReminderNotificationReceiver.EXTRA_TEACHER, teacher)
            putExtra(ReminderNotificationReceiver.EXTRA_DURATION, durationMinutes)
            putExtra(ReminderNotificationReceiver.EXTRA_UNIT_COUNT, unitCount)
            putExtra(ReminderNotificationReceiver.EXTRA_MINUTES_BEFORE, minutesBefore)
            if (scheduledDate.isNotBlank()) {
                putExtra(ReminderNotificationReceiver.EXTRA_SCHEDULED_DATE, scheduledDate)
            }
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            sessionId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Cancels any scheduled reminder alarm and removes an existing reminder notification
     * once a class is already marked, rescheduled, or no longer eligible.
     */
    fun cancelClassReminder(context: Context, timetableEntryId: Long) {
        if (timetableEntryId <= 0L) return
        try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ReminderNotificationReceiver::class.java).apply {
                action = ReminderNotificationReceiver.ACTION_TRIGGER_REMINDER
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                timetableEntryId.toInt(),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        } catch (_: Exception) {}

        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(timetableEntryId.toInt())
        } catch (_: Exception) {}
    }

    fun showAutoAttendanceNotification(
        context: Context,
        notificationId: Int,
        subjectName: String,
        room: String,
        minutesDwell: Int = 5
    ) {
        createNotificationChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val roomText = if (room.isNotBlank()) " in $room" else ""
        val contentTitle = "✅ Marked Present: $subjectName"
        val contentText = "Automatically marked present$roomText after being in classroom for $minutesDwell minutes."

        val appIconLarge = try {
            BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
        } catch (_: Exception) {
            null
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_AUTO_ATTENDANCE_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .apply {
                if (appIconLarge != null) {
                    setLargeIcon(appIconLarge)
                }
            }
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notificationId, builder.build())
    }
}
