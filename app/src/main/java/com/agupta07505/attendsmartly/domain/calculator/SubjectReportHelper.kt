/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.domain.calculator

import com.agupta07505.attendsmartly.data.local.entity.AttendanceSessionEntity
import com.agupta07505.attendsmartly.data.local.entity.AttendanceUnitEntity
import com.agupta07505.attendsmartly.data.local.entity.EventEntity
import com.agupta07505.attendsmartly.data.local.entity.HolidayEntity
import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus

data class DetailedSessionReportRow(
    val session: AttendanceSessionEntity,
    val units: List<AttendanceUnitEntity>,
    val unitStatuses: List<AttendanceStatus>,
    val presentUnits: Int,
    val absentUnits: Int,
    val bunkedUnits: Int,
    val cancelledUnits: Int,
    val eventAttendedUnits: Int,
    val unmarkedUnits: Int,
    val statusLabel: String,
    val primaryStatus: AttendanceStatus,
    val matchedEvent: EventEntity?,
    val holidayTitle: String? = null
) {
    val isHoliday: Boolean get() = holidayTitle != null
}

data class SubjectDetailedReport(
    val subject: SubjectEntity,
    val summary: AttendanceSummary,
    val rows: List<DetailedSessionReportRow>,
    val totalSessions: Int,
    val presentSessionsCount: Int,
    val absentSessionsCount: Int,
    val eventSessionsCount: Int,
    val cancelledSessionsCount: Int
)

/**
 * Shared domain builder producing organized per-subject date-by-date attendance reports
 * for both in-app report UIs and CSV exports.
 */
object SubjectReportHelper {

    fun parseStatusSafe(raw: String): AttendanceStatus {
        return try {
            AttendanceStatus.valueOf(raw)
        } catch (_: Exception) {
            AttendanceStatus.UNMARKED
        }
    }

    fun filterActiveNonHolidaySessions(
        sessions: List<AttendanceSessionEntity>,
        holidays: List<HolidayEntity>,
        trackBySemester: Boolean = false,
        semesterStartDate: String = "",
        semesterEndDate: String = ""
    ): List<AttendanceSessionEntity> {
        return sessions.filter { session ->
            val inSemester = if (trackBySemester && (semesterStartDate.isNotBlank() || semesterEndDate.isNotBlank())) {
                val afterStart = semesterStartDate.isBlank() || session.sessionDate >= semesterStartDate
                val beforeEnd = semesterEndDate.isBlank() || session.sessionDate <= semesterEndDate
                afterStart && beforeEnd
            } else {
                true
            }
            inSemester && holidays.none { it.coversDate(session.sessionDate) }
        }
    }

    fun buildSessionRow(
        session: AttendanceSessionEntity,
        sessionUnits: List<AttendanceUnitEntity>,
        eventsOnDate: List<EventEntity>,
        holidayTitle: String? = null
    ): DetailedSessionReportRow {
        val sortedUnits = sessionUnits.sortedBy { it.unitIndex }
        val statuses = if (sortedUnits.isNotEmpty()) {
            sortedUnits.map { parseStatusSafe(it.status) }
        } else {
            List(session.expectedUnitCount.coerceAtLeast(1)) { AttendanceStatus.UNMARKED }
        }

        if (holidayTitle != null) {
            val matchedEvent = EventOverlapHelper.findOverlappingEvent(
                classStart = session.startTime,
                classEnd = session.endTime,
                eventsOnDate = eventsOnDate
            )
            return DetailedSessionReportRow(
                session = session,
                units = sortedUnits,
                unitStatuses = statuses,
                presentUnits = 0,
                absentUnits = 0,
                bunkedUnits = 0,
                cancelledUnits = statuses.size,
                eventAttendedUnits = 0,
                unmarkedUnits = 0,
                statusLabel = "Holiday ($holidayTitle)",
                primaryStatus = AttendanceStatus.CANCELLED,
                matchedEvent = matchedEvent,
                holidayTitle = holidayTitle
            )
        }

        val present = statuses.count { it == AttendanceStatus.PRESENT }
        val absent = statuses.count { it == AttendanceStatus.ABSENT }
        val bunked = statuses.count { it == AttendanceStatus.BUNKED }
        val cancelled = statuses.count { it == AttendanceStatus.CANCELLED }
        val eventAttended = statuses.count { it == AttendanceStatus.EVENT_ATTENDED }
        val unmarked = statuses.count { it == AttendanceStatus.UNMARKED }
        val total = statuses.size

        val primaryStatus = when {
            present == total -> AttendanceStatus.PRESENT
            absent == total -> AttendanceStatus.ABSENT
            bunked == total -> AttendanceStatus.BUNKED
            cancelled == total -> AttendanceStatus.CANCELLED
            eventAttended == total -> AttendanceStatus.EVENT_ATTENDED
            unmarked == total -> AttendanceStatus.UNMARKED
            present > 0 -> AttendanceStatus.PRESENT
            eventAttended > 0 -> AttendanceStatus.EVENT_ATTENDED
            absent > 0 -> AttendanceStatus.ABSENT
            bunked > 0 -> AttendanceStatus.BUNKED
            cancelled > 0 -> AttendanceStatus.CANCELLED
            else -> AttendanceStatus.UNMARKED
        }

        val statusLabel = when {
            session.rescheduledToDate != null -> "Rescheduled Away"
            present == total -> AttendanceStatus.PRESENT.displayLabel
            absent == total -> AttendanceStatus.ABSENT.displayLabel
            bunked == total -> AttendanceStatus.BUNKED.displayLabel
            cancelled == total -> AttendanceStatus.CANCELLED.displayLabel
            eventAttended == total -> AttendanceStatus.EVENT_ATTENDED.displayLabel
            unmarked == total -> AttendanceStatus.UNMARKED.displayLabel
            else -> {
                val parts = buildList {
                    if (present > 0) add("$present Present")
                    if (absent > 0) add("$absent Absent")
                    if (bunked > 0) add("$bunked Bunked")
                    if (eventAttended > 0) add("$eventAttended Event")
                    if (cancelled > 0) add("$cancelled Cancelled")
                    if (unmarked > 0) add("$unmarked Unmarked")
                }
                "Partial (${parts.joinToString(", ")})"
            }
        }

        val matchedEvent = EventOverlapHelper.findOverlappingEvent(
            classStart = session.startTime,
            classEnd = session.endTime,
            eventsOnDate = eventsOnDate
        )

        return DetailedSessionReportRow(
            session = session,
            units = sortedUnits,
            unitStatuses = statuses,
            presentUnits = present,
            absentUnits = absent,
            bunkedUnits = bunked,
            cancelledUnits = cancelled,
            eventAttendedUnits = eventAttended,
            unmarkedUnits = unmarked,
            statusLabel = statusLabel,
            primaryStatus = primaryStatus,
            matchedEvent = matchedEvent
        )
    }

    fun buildSubjectReports(
        subjects: List<SubjectEntity>,
        sessions: List<AttendanceSessionEntity>,
        units: List<AttendanceUnitEntity>,
        events: List<EventEntity>,
        holidays: List<HolidayEntity> = emptyList(),
        trackBySemester: Boolean = false,
        semesterStartDate: String = "",
        semesterEndDate: String = "",
        subjectIdFilter: Long? = null,
        includeArchivedSubjects: Boolean = false,
        sortDescending: Boolean = true
    ): List<SubjectDetailedReport> {
        val validSessions = if (trackBySemester && (semesterStartDate.isNotBlank() || semesterEndDate.isNotBlank())) {
            sessions.filter { session ->
                val afterStart = semesterStartDate.isBlank() || session.sessionDate >= semesterStartDate
                val beforeEnd = semesterEndDate.isBlank() || session.sessionDate <= semesterEndDate
                afterStart && beforeEnd
            }
        } else {
            sessions
        }

        val unitsBySessionId = units.groupBy { it.sessionId }
        val eventsByDate = events.groupBy { it.date }
        val sessionsBySubjectId = validSessions.groupBy { it.subjectId }

        val targetSubjects = subjects
            .filter { subject ->
                if (subjectIdFilter != null) subject.id == subjectIdFilter
                else includeArchivedSubjects || !subject.isArchived || !sessionsBySubjectId[subject.id].isNullOrEmpty()
            }
            .sortedBy { it.name.lowercase() }

        return targetSubjects.map { subject ->
            val subSessions = sessionsBySubjectId[subject.id].orEmpty()
            val sortedSessions = if (sortDescending) {
                subSessions.sortedWith(
                    compareByDescending<AttendanceSessionEntity> { it.sessionDate }
                        .thenByDescending { it.startTime }
                )
            } else {
                subSessions.sortedWith(
                    compareBy<AttendanceSessionEntity> { it.sessionDate }
                        .thenBy { it.startTime }
                )
            }

            val rows = sortedSessions.map { session ->
                val holidayTitle = holidays.firstOrNull { it.coversDate(session.sessionDate) }?.title
                buildSessionRow(
                    session = session,
                    sessionUnits = unitsBySessionId[session.id].orEmpty(),
                    eventsOnDate = eventsByDate[session.sessionDate].orEmpty(),
                    holidayTitle = holidayTitle
                )
            }

            // Holiday-covered dates must NOT count as Present or Absent
            val allStatuses = rows.filter { !it.isHoliday }.flatMap { it.unitStatuses }
            val summary = AttendanceCalculator.calculate(allStatuses, subject.targetPercentage)

            SubjectDetailedReport(
                subject = subject,
                summary = summary,
                rows = rows,
                totalSessions = rows.size,
                presentSessionsCount = rows.count { !it.isHoliday && it.presentUnits > 0 },
                absentSessionsCount = rows.count { !it.isHoliday && (it.absentUnits > 0 || it.bunkedUnits > 0) },
                eventSessionsCount = rows.count { !it.isHoliday && it.eventAttendedUnits > 0 },
                cancelledSessionsCount = rows.count { it.cancelledUnits > 0 }
            )
        }
    }
}
