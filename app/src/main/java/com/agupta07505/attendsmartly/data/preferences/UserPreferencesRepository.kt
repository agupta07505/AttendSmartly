/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "AttendSmartly_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler(
        produceNewData = { emptyPreferences() }
    )
)

data class UserPreferences(
    val notificationsEnabled: Boolean = true,
    val defaultTargetAttendance: Double = 75.0,
    val defaultReminderMinutes: Int = 10,
    val trackBySemester: Boolean = false,
    val semesterStartDate: String = "",
    val semesterEndDate: String = "",
    val firstDayOfWeek: Int = 1, // 1 = Monday
    val timeFormat24Hr: Boolean = false,
    val themeMode: String = "SYSTEM", // "SYSTEM", "LIGHT", "DARK"
    val dynamicColors: Boolean = true,
    val themeColorStyle: String = "DYNAMIC", // "DYNAMIC", "DEFAULT", "CUSTOM"
    val customThemeColor: String = "#6750A4",
    val onboardingCompleted: Boolean = false,
    val confirmMarkingAbsent: Boolean = false,
    val notificationSound: Boolean = true,
    val notificationVibrate: Boolean = true,
    val geminiApiKey: String = "",
    val autoAttendanceEnabled: Boolean = true,
    val autoAttendanceDwellMinutes: Int = 5,
    val autoAttendanceRadiusMeters: Int = 50,
    val autoAttendanceBatteryMode: String = "ADAPTIVE", // "ADAPTIVE", "POWER_SAVER", "HIGH_ACCURACY"
    val autoAttendanceCheckTiming: String = "FULL_CLASS" // "FULL_CLASS", "START_OF_CLASS", "MID_CLASS", "END_OF_CLASS"
)

class UserPreferencesRepository(private val context: Context) {

    private object PreferencesKeys {
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val DEFAULT_TARGET_ATTENDANCE = doublePreferencesKey("default_target_attendance")
        val DEFAULT_REMINDER_MINUTES = intPreferencesKey("default_reminder_minutes")
        val TRACK_BY_SEMESTER = booleanPreferencesKey("track_by_semester")
        val SEMESTER_START_DATE = stringPreferencesKey("semester_start_date")
        val SEMESTER_END_DATE = stringPreferencesKey("semester_end_date")
        val FIRST_DAY_OF_WEEK = intPreferencesKey("first_day_of_week")
        val TIME_FORMAT_24HR = booleanPreferencesKey("time_format_24hr")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors")
        val THEME_COLOR_STYLE = stringPreferencesKey("theme_color_style")
        val CUSTOM_THEME_COLOR = stringPreferencesKey("custom_theme_color")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val CONFIRM_MARKING_ABSENT = booleanPreferencesKey("confirm_marking_absent")
        val NOTIFICATION_SOUND = booleanPreferencesKey("notification_sound")
        val NOTIFICATION_VIBRATE = booleanPreferencesKey("notification_vibrate")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val AUTO_ATTENDANCE_ENABLED = booleanPreferencesKey("auto_attendance_enabled")
        val AUTO_ATTENDANCE_DWELL_MINUTES = intPreferencesKey("auto_attendance_dwell_minutes")
        val AUTO_ATTENDANCE_RADIUS_METERS = intPreferencesKey("auto_attendance_radius_meters")
        val AUTO_ATTENDANCE_BATTERY_MODE = stringPreferencesKey("auto_attendance_battery_mode")
        val AUTO_ATTENDANCE_CHECK_TIMING = stringPreferencesKey("auto_attendance_check_timing")
    }

    val userPreferencesFlow: Flow<UserPreferences> = context.dataStore.data
        .catch { _ ->
            emit(emptyPreferences())
        }
        .map { preferences ->
            UserPreferences(
                notificationsEnabled = preferences[PreferencesKeys.NOTIFICATIONS_ENABLED] ?: true,
                defaultTargetAttendance = preferences[PreferencesKeys.DEFAULT_TARGET_ATTENDANCE] ?: 75.0,
                defaultReminderMinutes = preferences[PreferencesKeys.DEFAULT_REMINDER_MINUTES] ?: 10,
                trackBySemester = preferences[PreferencesKeys.TRACK_BY_SEMESTER] ?: false,
                semesterStartDate = preferences[PreferencesKeys.SEMESTER_START_DATE] ?: "",
                semesterEndDate = preferences[PreferencesKeys.SEMESTER_END_DATE] ?: "",
                firstDayOfWeek = preferences[PreferencesKeys.FIRST_DAY_OF_WEEK] ?: 1,
                timeFormat24Hr = preferences[PreferencesKeys.TIME_FORMAT_24HR] ?: false,
                themeMode = preferences[PreferencesKeys.THEME_MODE] ?: "SYSTEM",
                dynamicColors = preferences[PreferencesKeys.DYNAMIC_COLORS] ?: true,
                themeColorStyle = preferences[PreferencesKeys.THEME_COLOR_STYLE] ?: if (preferences[PreferencesKeys.DYNAMIC_COLORS] == false) "DEFAULT" else "DYNAMIC",
                customThemeColor = preferences[PreferencesKeys.CUSTOM_THEME_COLOR] ?: "#6750A4",
                onboardingCompleted = preferences[PreferencesKeys.ONBOARDING_COMPLETED] ?: false,
                confirmMarkingAbsent = preferences[PreferencesKeys.CONFIRM_MARKING_ABSENT] ?: false,
                notificationSound = preferences[PreferencesKeys.NOTIFICATION_SOUND] ?: true,
                notificationVibrate = preferences[PreferencesKeys.NOTIFICATION_VIBRATE] ?: true,
                geminiApiKey = preferences[PreferencesKeys.GEMINI_API_KEY] ?: "",
                autoAttendanceEnabled = preferences[PreferencesKeys.AUTO_ATTENDANCE_ENABLED] ?: true,
                autoAttendanceDwellMinutes = preferences[PreferencesKeys.AUTO_ATTENDANCE_DWELL_MINUTES] ?: 5,
                autoAttendanceRadiusMeters = preferences[PreferencesKeys.AUTO_ATTENDANCE_RADIUS_METERS] ?: 50,
                autoAttendanceBatteryMode = preferences[PreferencesKeys.AUTO_ATTENDANCE_BATTERY_MODE] ?: "ADAPTIVE",
                autoAttendanceCheckTiming = preferences[PreferencesKeys.AUTO_ATTENDANCE_CHECK_TIMING] ?: "FULL_CLASS"
            )
        }

    suspend fun updateNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun updateDefaultTargetAttendance(target: Double) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DEFAULT_TARGET_ATTENDANCE] = target
        }
    }

    suspend fun updateDefaultReminderMinutes(minutes: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DEFAULT_REMINDER_MINUTES] = minutes
        }
    }

    suspend fun updateTrackBySemester(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.TRACK_BY_SEMESTER] = enabled
        }
    }

    suspend fun updateSemesterDates(startDate: String, endDate: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SEMESTER_START_DATE] = startDate
            preferences[PreferencesKeys.SEMESTER_END_DATE] = endDate
        }
    }

    suspend fun updateThemeMode(mode: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.THEME_MODE] = mode
        }
    }

    suspend fun updateDynamicColors(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DYNAMIC_COLORS] = enabled
            if (enabled) {
                preferences[PreferencesKeys.THEME_COLOR_STYLE] = "DYNAMIC"
            }
        }
    }

    suspend fun updateThemeColorStyle(style: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.THEME_COLOR_STYLE] = style
            preferences[PreferencesKeys.DYNAMIC_COLORS] = (style == "DYNAMIC")
        }
    }

    suspend fun updateCustomThemeColor(hex: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.CUSTOM_THEME_COLOR] = hex.trim()
            preferences[PreferencesKeys.THEME_COLOR_STYLE] = "CUSTOM"
            preferences[PreferencesKeys.DYNAMIC_COLORS] = false
        }
    }

    suspend fun updateOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun updateConfirmMarkingAbsent(confirm: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.CONFIRM_MARKING_ABSENT] = confirm
        }
    }

    suspend fun updateNotificationSound(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.NOTIFICATION_SOUND] = enabled
        }
    }

    suspend fun updateNotificationVibrate(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.NOTIFICATION_VIBRATE] = enabled
        }
    }

    suspend fun updateGeminiApiKey(apiKey: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.GEMINI_API_KEY] = apiKey.trim()
        }
    }

    suspend fun updateAutoAttendanceEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_ATTENDANCE_ENABLED] = enabled
        }
    }

    suspend fun updateAutoAttendanceDwellMinutes(minutes: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_ATTENDANCE_DWELL_MINUTES] = minutes
        }
    }

    suspend fun updateAutoAttendanceRadiusMeters(radius: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_ATTENDANCE_RADIUS_METERS] = radius
        }
    }

    suspend fun updateAutoAttendanceBatteryMode(mode: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_ATTENDANCE_BATTERY_MODE] = mode
        }
    }

    suspend fun updateAutoAttendanceCheckTiming(timing: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_ATTENDANCE_CHECK_TIMING] = timing
        }
    }

    suspend fun clearAll() {
        context.dataStore.edit { preferences ->
            preferences.clear()
        }
    }
}
