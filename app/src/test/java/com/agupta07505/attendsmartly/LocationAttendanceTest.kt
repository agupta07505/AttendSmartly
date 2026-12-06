/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly

import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.data.local.entity.TimetableEntryEntity
import com.agupta07505.attendsmartly.data.preferences.UserPreferences
import com.agupta07505.attendsmartly.domain.calculator.AutoAttendanceWindowHelper
import com.agupta07505.attendsmartly.domain.calculator.AutoAttendanceWindowMode
import com.agupta07505.attendsmartly.notification.NotificationHelper
import com.agupta07505.attendsmartly.util.LocationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class LocationAttendanceTest {

    @Test
    fun testSubjectLocationDefaults() {
        val subject = SubjectEntity(
            name = "Mathematics",
            code = "MATH101"
        )
        assertNull(subject.latitude)
        assertNull(subject.longitude)
        assertEquals(50, subject.locationRadiusMeters)
    }

    @Test
    fun testSubjectLocationCustom() {
        val subject = SubjectEntity(
            name = "Computer Networks",
            code = "CS302",
            latitude = 28.6139,
            longitude = 77.2090,
            locationRadiusMeters = 100
        )
        assertEquals(28.6139, subject.latitude!!, 0.0001)
        assertEquals(77.2090, subject.longitude!!, 0.0001)
        assertEquals(100, subject.locationRadiusMeters)
    }

    @Test
    fun testLocationInheritanceFromSubject() {
        val subject = SubjectEntity(
            id = 1,
            name = "Physics",
            latitude = 28.6139,
            longitude = 77.2090,
            locationRadiusMeters = 75
        )

        // Timetable entry without override: inherits subject location
        val entryWithoutOverride = TimetableEntryEntity(
            id = 10,
            subjectId = 1,
            dayOfWeek = 1,
            startTime = "09:00",
            endTime = "10:00"
        )

        val resolvedLat = entryWithoutOverride.latitude ?: subject.latitude
        val resolvedLng = entryWithoutOverride.longitude ?: subject.longitude
        val resolvedRadius = entryWithoutOverride.locationRadiusMeters.takeIf { it > 0 } ?: subject.locationRadiusMeters

        assertEquals(28.6139, resolvedLat!!, 0.0001)
        assertEquals(77.2090, resolvedLng!!, 0.0001)
        assertEquals(50, resolvedRadius) // Timetable entry has default 50 unless overridden

        // Timetable entry with override (different lab room)
        val entryWithOverride = TimetableEntryEntity(
            id = 11,
            subjectId = 1,
            dayOfWeek = 3,
            startTime = "14:00",
            endTime = "16:00",
            latitude = 28.6150,
            longitude = 77.2100,
            locationRadiusMeters = 30
        )

        val overrideLat = entryWithOverride.latitude ?: subject.latitude
        val overrideLng = entryWithOverride.longitude ?: subject.longitude
        val overrideRadius = entryWithOverride.locationRadiusMeters

        assertEquals(28.6150, overrideLat!!, 0.0001)
        assertEquals(77.2100, overrideLng!!, 0.0001)
        assertEquals(30, overrideRadius)
    }

    @Test
    fun testFiveMinuteDwellThresholdLogic() {
        val dwellTargetMinutes = 5
        val dwellTargetMillis = dwellTargetMinutes * 60 * 1000L // 300,000 ms

        val firstSeenTimestamp = 1000000L

        // After 2 minutes (120,000 ms)
        val checkTime2Min = firstSeenTimestamp + (2 * 60 * 1000L)
        val elapsed2Min = checkTime2Min - firstSeenTimestamp
        assertFalse("2 minutes should not satisfy 5-minute dwell", elapsed2Min >= dwellTargetMillis)

        // After 4 minutes 59 seconds (299,000 ms)
        val checkTimeJustBefore = firstSeenTimestamp + (4 * 60 * 1000L) + (59 * 1000L)
        val elapsedJustBefore = checkTimeJustBefore - firstSeenTimestamp
        assertFalse("4m59s should not satisfy 5-minute dwell", elapsedJustBefore >= dwellTargetMillis)

        // After exactly 5 minutes (300,000 ms)
        val checkTime5Min = firstSeenTimestamp + (5 * 60 * 1000L)
        val elapsed5Min = checkTime5Min - firstSeenTimestamp
        assertTrue("5 minutes exact should satisfy dwell requirement", elapsed5Min >= dwellTargetMillis)

        // After 6 minutes (360,000 ms)
        val checkTime6Min = firstSeenTimestamp + (6 * 60 * 1000L)
        val elapsed6Min = checkTime6Min - firstSeenTimestamp
        assertTrue("6 minutes should satisfy dwell requirement", elapsed6Min >= dwellTargetMillis)
    }

    @Test
    fun testAutoAttendanceUserPreferencesDefaults() {
        val prefs = UserPreferences()
        assertTrue("Auto-attendance should be enabled by default", prefs.autoAttendanceEnabled)
        assertEquals(5, prefs.autoAttendanceDwellMinutes)
        assertEquals(50, prefs.autoAttendanceRadiusMeters)
        assertEquals("FULL_CLASS", prefs.autoAttendanceCheckTiming)
        assertEquals("ADAPTIVE", prefs.autoAttendanceBatteryMode)
    }

    @Test
    fun testNotificationChannelConstants() {
        assertEquals("AttendSmartly_auto_attendance", NotificationHelper.CHANNEL_AUTO_ATTENDANCE_ID)
        assertEquals("Auto-Attendance Alerts", NotificationHelper.CHANNEL_AUTO_ATTENDANCE_NAME)
    }

    @Test
    fun testSpecificMidClassWindowEnforcement() {
        // Class 09:00-11:00, student requires 10 mins specifically from 10:00 to 10:10
        val entry = TimetableEntryEntity(
            id = 1,
            subjectId = 1,
            dayOfWeek = 1,
            startTime = "09:00",
            endTime = "11:00",
            autoMarkWindowStart = "10:00",
            autoMarkWindowEnd = "10:10",
            autoMarkRequiredMinutes = 10
        )

        val resolved = AutoAttendanceWindowHelper.resolveCheckWindow(entry, defaultDwellMinutes = 5)
        assertNotNull(resolved)
        resolved!!
        assertTrue(resolved.hasCustomWindow)
        assertEquals("10:00", resolved.windowStart)
        assertEquals("10:10", resolved.windowEnd)
        assertEquals(10, resolved.requiredMinutes)

        // Outside the 10:00-10:10 window (even though inside 09:00-11:00 class hours) -> must NOT check
        assertFalse(AutoAttendanceWindowHelper.isTimeWithinCheckWindow(LocalTime.of(9, 30), resolved, false))
        assertFalse(AutoAttendanceWindowHelper.isTimeWithinCheckWindow(LocalTime.of(9, 59), resolved, false))
        assertFalse(AutoAttendanceWindowHelper.isTimeWithinCheckWindow(LocalTime.of(10, 11), resolved, false))

        // Inside 10:00-10:10 window -> MUST check
        assertTrue(AutoAttendanceWindowHelper.isTimeWithinCheckWindow(LocalTime.of(10, 0), resolved, false))
        assertTrue(AutoAttendanceWindowHelper.isTimeWithinCheckWindow(LocalTime.of(10, 5), resolved, false))
        assertTrue(AutoAttendanceWindowHelper.isTimeWithinCheckWindow(LocalTime.of(10, 10), resolved, false))

        // Small grace only applies if student already started dwelling inside the window
        assertTrue(AutoAttendanceWindowHelper.isTimeWithinCheckWindow(LocalTime.of(10, 10, 45), resolved, true))
        assertFalse(AutoAttendanceWindowHelper.isTimeWithinCheckWindow(LocalTime.of(10, 12, 0), resolved, true))
    }

    @Test
    fun testMidClassPresetCalculation() {
        val (start, end) = AutoAttendanceWindowHelper.computePresetWindow(
            classStart = "09:00",
            classEnd = "11:00",
            mode = AutoAttendanceWindowMode.MID_CLASS,
            durationMinutes = 10
        )
        assertEquals("09:55", start)
        assertEquals("10:05", end)
    }

    @Test
    fun testInvalidCustomWindowFallsBackToFullClass() {
        val entry = TimetableEntryEntity(
            id = 2,
            subjectId = 1,
            dayOfWeek = 1,
            startTime = "09:00",
            endTime = "11:00",
            autoMarkWindowStart = "12:00", // outside class
            autoMarkWindowEnd = "12:10",
            autoMarkRequiredMinutes = 10
        )
        val resolved = AutoAttendanceWindowHelper.resolveCheckWindow(entry, defaultDwellMinutes = 5)
        assertNotNull(resolved)
        assertFalse(resolved!!.hasCustomWindow)
        assertEquals("09:00", resolved.windowStart)
        assertEquals("11:00", resolved.windowEnd)
    }

    @Test
    fun testNextCheckDelayStopsWhenInsufficientTimeLeft() {
        val now = 1_000_000L
        val windowEnd = now + 2 * 60_000L // only 2 minutes left
        val required10Min = 10 * 60_000L

        val delay = AutoAttendanceWindowHelper.computeNextCheckDelayMillis(
            nowMillis = now,
            windowEndMillis = windowEnd,
            firstSeenMillis = null,
            effectiveRequiredMillis = required10Min
        )
        assertNull("Should stop polling when remaining window cannot satisfy dwell duration", delay)
    }

    @Test
    fun testNextCheckDelaySchedulesMidpointForLongDwell() {
        val firstSeen = 1_000_000L
        val required10Min = 10 * 60_000L
        val windowEnd = firstSeen + 10 * 60_000L

        val delay = AutoAttendanceWindowHelper.computeNextCheckDelayMillis(
            nowMillis = firstSeen,
            windowEndMillis = windowEnd,
            firstSeenMillis = firstSeen,
            effectiveRequiredMillis = required10Min
        )
        assertNotNull(delay)
        // Midpoint is 5 min (300,000 ms) + 2,000 ms buffer
        assertTrue("Expected midpoint delay around 5m, got $delay", delay!! in 295_000L..310_000L)
    }

    @Test
    fun testGlobalTimingStartMidEndBoundedByClassHours() {
        val longEntry = TimetableEntryEntity(
            id = 10,
            subjectId = 1,
            dayOfWeek = 1,
            startTime = "09:00",
            endTime = "11:00"
        )

        val startWin = AutoAttendanceWindowHelper.resolveCheckWindow(
            entry = longEntry,
            defaultDwellMinutes = 10,
            defaultTiming = "START_OF_CLASS"
        )!!
        assertEquals("09:00", startWin.windowStart)
        assertEquals("09:10", startWin.windowEnd)
        assertEquals(10, startWin.requiredMinutes)

        val midWin = AutoAttendanceWindowHelper.resolveCheckWindow(
            entry = longEntry,
            defaultDwellMinutes = 10,
            defaultTiming = "MID_CLASS"
        )!!
        assertEquals("09:55", midWin.windowStart)
        assertEquals("10:05", midWin.windowEnd)
        assertEquals(10, midWin.requiredMinutes)

        val endWin = AutoAttendanceWindowHelper.resolveCheckWindow(
            entry = longEntry,
            defaultDwellMinutes = 10,
            defaultTiming = "END_OF_CLASS"
        )!!
        assertEquals("10:50", endWin.windowStart)
        assertEquals("11:00", endWin.windowEnd)
        assertEquals(10, endWin.requiredMinutes)

        // When dwell exceeds class length, lower and upper bounds are strictly class start & end
        val shortEntry = TimetableEntryEntity(
            id = 11,
            subjectId = 1,
            dayOfWeek = 1,
            startTime = "09:00",
            endTime = "09:07"
        )
        listOf("START_OF_CLASS", "MID_CLASS", "END_OF_CLASS", "FULL_CLASS").forEach { timing ->
            val bounded = AutoAttendanceWindowHelper.resolveCheckWindow(
                entry = shortEntry,
                defaultDwellMinutes = 15,
                defaultTiming = timing
            )!!
            assertEquals("09:00", bounded.windowStart)
            assertEquals("09:07", bounded.windowEnd)
            assertEquals(7, bounded.requiredMinutes)
        }

        // Per-slot custom window takes precedence over global timing
        val customOverrideEntry = longEntry.copy(
            autoMarkWindowStart = "10:15",
            autoMarkWindowEnd = "10:30",
            autoMarkRequiredMinutes = 10
        )
        val overridden = AutoAttendanceWindowHelper.resolveCheckWindow(
            entry = customOverrideEntry,
            defaultDwellMinutes = 5,
            defaultTiming = "START_OF_CLASS"
        )!!
        assertEquals("10:15", overridden.windowStart)
        assertEquals("10:30", overridden.windowEnd)
        assertEquals(10, overridden.requiredMinutes)
    }

    @Test
    fun testSmallClassroomRadiusGeoCheck() {
        val roomLat = 28.6139
        val roomLng = 77.2090
        // ~11.1 meters north of room center
        val elevenMetersAwayLat = roomLat + 0.0001

        assertTrue(LocationHelper.isWithinRange(roomLat, roomLng, roomLat, roomLng, radiusMeters = 5))
        assertFalse(LocationHelper.isWithinRange(elevenMetersAwayLat, roomLng, roomLat, roomLng, radiusMeters = 5))
        assertFalse(LocationHelper.isWithinRange(elevenMetersAwayLat, roomLng, roomLat, roomLng, radiusMeters = 10))
        assertTrue(LocationHelper.isWithinRange(elevenMetersAwayLat, roomLng, roomLat, roomLng, radiusMeters = 20))
    }
}
