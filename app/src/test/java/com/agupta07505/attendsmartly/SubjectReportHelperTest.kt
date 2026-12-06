/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly

import com.agupta07505.attendsmartly.data.local.entity.AttendanceSessionEntity
import com.agupta07505.attendsmartly.data.local.entity.AttendanceUnitEntity
import com.agupta07505.attendsmartly.data.local.entity.EventEntity
import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.domain.calculator.SubjectReportHelper
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SubjectReportHelperTest {

    @Test
    fun testBuildSubjectReportsOrganizesDatesStatusesAndMatchedEvents() {
        val algo = SubjectEntity(id = 1L, name = "Algorithms", code = "CS301", targetPercentage = 75.0)
        val dbms = SubjectEntity(id = 2L, name = "DBMS", code = "CS302", targetPercentage = 80.0)

        val s1 = AttendanceSessionEntity(id = 10L, subjectId = 1L, sessionDate = "2026-12-01", startTime = "09:00", endTime = "10:00", expectedUnitCount = 1)
        val s2 = AttendanceSessionEntity(id = 11L, subjectId = 1L, sessionDate = "2026-12-03", startTime = "09:00", endTime = "10:00", expectedUnitCount = 1)
        val s3 = AttendanceSessionEntity(id = 12L, subjectId = 1L, sessionDate = "2026-12-06", startTime = "10:00", endTime = "11:00", expectedUnitCount = 1, notes = "Event: Tech Fest")
        val s4 = AttendanceSessionEntity(id = 13L, subjectId = 2L, sessionDate = "2026-12-02", startTime = "11:00", endTime = "13:00", expectedUnitCount = 2)

        val units = listOf(
            AttendanceUnitEntity(id = 1L, sessionId = 10L, unitIndex = 0, status = AttendanceStatus.PRESENT.name),
            AttendanceUnitEntity(id = 2L, sessionId = 11L, unitIndex = 0, status = AttendanceStatus.ABSENT.name),
            AttendanceUnitEntity(id = 3L, sessionId = 12L, unitIndex = 0, status = AttendanceStatus.EVENT_ATTENDED.name),
            AttendanceUnitEntity(id = 4L, sessionId = 13L, unitIndex = 0, status = AttendanceStatus.PRESENT.name),
            AttendanceUnitEntity(id = 5L, sessionId = 13L, unitIndex = 1, status = AttendanceStatus.ABSENT.name)
        )

        val events = listOf(
            EventEntity(id = 1L, date = "2026-12-06", title = "Tech Fest", startTime = "09:30", endTime = "14:00", location = "Main Hall")
        )

        val reports = SubjectReportHelper.buildSubjectReports(
            subjects = listOf(dbms, algo),
            sessions = listOf(s1, s2, s3, s4),
            units = units,
            events = events,
            sortDescending = false
        )

        assertEquals(2, reports.size)
        // Sorted alphabetically by subject name: Algorithms first, DBMS second
        val algoReport = reports[0]
        val dbmsReport = reports[1]
        assertEquals("Algorithms", algoReport.subject.name)
        assertEquals("DBMS", dbmsReport.subject.name)

        // Algorithms summary: 1 Present, 1 Absent -> 50%, Event Attended = 1 (excluded from conducted)
        assertEquals(2, algoReport.summary.totalConductedUnits)
        assertEquals(1, algoReport.summary.presentUnits)
        assertEquals(1, algoReport.summary.absentUnits)
        assertEquals(1, algoReport.summary.eventAttendedUnits)
        assertEquals(50.0, algoReport.summary.percentage, 0.01)

        // Chronological rows
        assertEquals(listOf("2026-12-01", "2026-12-03", "2026-12-06"), algoReport.rows.map { it.session.sessionDate })
        assertEquals("Present", algoReport.rows[0].statusLabel)
        assertEquals("Absent", algoReport.rows[1].statusLabel)
        assertEquals("Event Attended", algoReport.rows[2].statusLabel)
        assertNull(algoReport.rows[0].matchedEvent)
        assertNotNull(algoReport.rows[2].matchedEvent)
        assertEquals("Tech Fest", algoReport.rows[2].matchedEvent!!.title)

        // Mixed 2-unit session on DBMS
        assertEquals(1, dbmsReport.rows.size)
        assertEquals("Partial (1 Present, 1 Absent)", dbmsReport.rows[0].statusLabel)
    }

    @Test
    fun testBuildSubjectReportsRespectsSemesterAndSubjectFilter() {
        val sBefore = AttendanceSessionEntity(id = 1L, subjectId = 1L, sessionDate = "2026-07-01", startTime = "09:00", endTime = "10:00")
        val sIn = AttendanceSessionEntity(id = 2L, subjectId = 1L, sessionDate = "2026-09-01", startTime = "09:00", endTime = "10:00")
        val sub1 = SubjectEntity(id = 1L, name = "Math")
        val sub2 = SubjectEntity(id = 2L, name = "Physics")

        val filtered = SubjectReportHelper.buildSubjectReports(
            subjects = listOf(sub1, sub2),
            sessions = listOf(sBefore, sIn),
            units = listOf(
                AttendanceUnitEntity(sessionId = 1L, unitIndex = 0, status = AttendanceStatus.ABSENT.name),
                AttendanceUnitEntity(sessionId = 2L, unitIndex = 0, status = AttendanceStatus.PRESENT.name)
            ),
            events = emptyList(),
            trackBySemester = true,
            semesterStartDate = "2026-08-01",
            semesterEndDate = "2026-12-31",
            subjectIdFilter = 1L
        )

        assertEquals(1, filtered.size)
        assertEquals(1, filtered[0].rows.size)
        assertEquals("2026-09-01", filtered[0].rows[0].session.sessionDate)
        assertEquals(1, filtered[0].summary.presentUnits)
        assertEquals(0, filtered[0].summary.absentUnits)
    }
}
