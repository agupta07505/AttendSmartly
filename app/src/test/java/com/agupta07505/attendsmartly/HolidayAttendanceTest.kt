/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly

import com.agupta07505.attendsmartly.data.local.dao.AttendanceDao
import com.agupta07505.attendsmartly.data.local.dao.EventDao
import com.agupta07505.attendsmartly.data.local.dao.HolidayDao
import com.agupta07505.attendsmartly.data.local.dao.SubjectDao
import com.agupta07505.attendsmartly.data.local.dao.TimetableDao
import com.agupta07505.attendsmartly.data.local.entity.AttendanceSessionEntity
import com.agupta07505.attendsmartly.data.local.entity.AttendanceUnitEntity
import com.agupta07505.attendsmartly.data.local.entity.EventEntity
import com.agupta07505.attendsmartly.data.local.entity.HolidayEntity
import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.data.local.entity.TimetableEntryEntity
import com.agupta07505.attendsmartly.data.repository.AttendSmartlyRepository
import com.agupta07505.attendsmartly.domain.calculator.AttendanceCalculator
import com.agupta07505.attendsmartly.domain.calculator.SubjectReportHelper
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.util.DateUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HolidayAttendanceTest {

    @Test
    fun testHolidayEntityCoversStartMiddleAndEndDatesInclusively() {
        val multiDay = HolidayEntity(
            date = "2026-10-18",
            endDate = "2026-10-22",
            title = "Diwali Vacation"
        )
        assertFalse(multiDay.coversDate("2026-10-17"))
        assertTrue(multiDay.coversDate("2026-10-18")) // start date inclusive
        assertTrue(multiDay.coversDate("2026-10-19")) // between date
        assertTrue(multiDay.coversDate("2026-10-20")) // between date
        assertTrue(multiDay.coversDate("2026-10-21")) // between date
        assertTrue(multiDay.coversDate("2026-10-22")) // end date inclusive
        assertFalse(multiDay.coversDate("2026-10-23"))

        val singleDayBlankEnd = HolidayEntity(date = "2026-08-15", endDate = "", title = "Independence Day")
        assertEquals("2026-08-15", singleDayBlankEnd.effectiveEndDate())
        assertTrue(singleDayBlankEnd.coversDate("2026-08-15"))
        assertFalse(singleDayBlankEnd.coversDate("2026-08-16"))
    }

    @Test
    fun testSaveHolidayNormalizesInvertedEndDate() = runBlocking {
        val repo = createInMemoryRepository()
        val id = repo.saveHoliday(
            HolidayEntity(
                date = "2026-11-05",
                endDate = "2026-11-01",
                title = "Swapped Range"
            )
        )
        val saved = repo.allHolidays.first().first { it.id == id }
        assertEquals("2026-11-05", saved.date)
        // endDate < date should clamp to single day
        assertEquals("2026-11-05", saved.effectiveEndDate())
        assertTrue(saved.coversDate("2026-11-05"))
        assertFalse(saved.coversDate("2026-11-01"))
    }

    @Test
    fun testHolidaySessionsExcludedFromAttendanceCountsAndReports() {
        val subject = SubjectEntity(id = 1L, name = "Computer Networks", type = "Lecture", targetPercentage = 75.0)
        val sessions = listOf(
            AttendanceSessionEntity(id = 10L, subjectId = 1L, sessionDate = "2026-12-09", startTime = "09:00", endTime = "10:00", expectedUnitCount = 1),
            AttendanceSessionEntity(id = 11L, subjectId = 1L, sessionDate = "2026-12-10", startTime = "09:00", endTime = "10:00", expectedUnitCount = 1),
            AttendanceSessionEntity(id = 12L, subjectId = 1L, sessionDate = "2026-12-11", startTime = "09:00", endTime = "10:00", expectedUnitCount = 1),
            AttendanceSessionEntity(id = 13L, subjectId = 1L, sessionDate = "2026-12-12", startTime = "09:00", endTime = "10:00", expectedUnitCount = 1),
            AttendanceSessionEntity(id = 14L, subjectId = 1L, sessionDate = "2026-12-13", startTime = "09:00", endTime = "10:00", expectedUnitCount = 1)
        )
        // Even if sessions on holiday dates (Dec 10-12) have PRESENT/ABSENT units, they must NOT be counted
        val units = listOf(
            AttendanceUnitEntity(id = 100L, sessionId = 10L, unitIndex = 0, status = AttendanceStatus.PRESENT.name),
            AttendanceUnitEntity(id = 101L, sessionId = 11L, unitIndex = 0, status = AttendanceStatus.ABSENT.name),
            AttendanceUnitEntity(id = 102L, sessionId = 12L, unitIndex = 0, status = AttendanceStatus.ABSENT.name),
            AttendanceUnitEntity(id = 103L, sessionId = 13L, unitIndex = 0, status = AttendanceStatus.PRESENT.name),
            AttendanceUnitEntity(id = 104L, sessionId = 14L, unitIndex = 0, status = AttendanceStatus.ABSENT.name)
        )
        val holidays = listOf(
            HolidayEntity(id = 1L, date = "2026-12-10", endDate = "2026-12-12", title = "College Fest")
        )

        val activeSessions = SubjectReportHelper.filterActiveNonHolidaySessions(sessions, holidays)
        assertEquals(listOf(10L, 14L), activeSessions.map { it.id })

        val activeStatuses = units
            .filter { u -> activeSessions.any { it.id == u.sessionId } }
            .map { AttendanceStatus.valueOf(it.status) }
        val summary = AttendanceCalculator.calculate(activeStatuses, 75.0)
        assertEquals(2, summary.totalConductedUnits)
        assertEquals(1, summary.presentUnits)
        assertEquals(1, summary.absentUnits)
        assertEquals(50.0, summary.percentage, 0.01)

        val reports = SubjectReportHelper.buildSubjectReports(
            subjects = listOf(subject),
            sessions = sessions,
            units = units,
            events = emptyList(),
            holidays = holidays
        )
        assertEquals(1, reports.size)
        val report = reports.first()
        assertEquals(2, report.summary.totalConductedUnits)
        assertEquals(1, report.summary.presentUnits)
        assertEquals(1, report.summary.absentUnits)

        val holidayRows = report.rows.filter { it.isHoliday }
        assertEquals(3, holidayRows.size)
        assertTrue(holidayRows.all { it.statusLabel == "Holiday (College Fest)" })
    }

    @Test
    fun testPastAttendanceAutoFillSkipsMultiDayHolidayRange() = runBlocking {
        val repo = createInMemoryRepository()
        val subId = repo.insertSubject(SubjectEntity(name = "Operating Systems"))

        // Add daily timetable entry for every day of week 1..7 so yesterday..yesterday-4 always match
        for (dow in 1..7) {
            repo.insertTimetableEntry(
                TimetableEntryEntity(
                    subjectId = subId,
                    dayOfWeek = dow,
                    startTime = "10:00",
                    endTime = "11:00",
                    attendanceUnitCount = 1
                )
            )
        }

        val today = LocalDate.now()
        val holidayStart = today.minusDays(3).format(DateUtils.isoDateFormatter)
        val holidayMid = today.minusDays(2).format(DateUtils.isoDateFormatter)
        val holidayEnd = today.minusDays(1).format(DateUtils.isoDateFormatter) // yesterday
        val expectedFilledDay = today.minusDays(4).format(DateUtils.isoDateFormatter)

        repo.saveHoliday(
            HolidayEntity(
                date = holidayStart,
                endDate = holidayEnd,
                title = "Midterm Break"
            )
        )

        val (ok, _) = repo.markPastAttendanceForSubject(subId, 1)
        assertTrue(ok)

        val sessions = repo.allSessions.first()
        assertFalse("Start date of holiday must be skipped", sessions.any { it.sessionDate == holidayStart })
        assertFalse("Middle date of holiday must be skipped", sessions.any { it.sessionDate == holidayMid })
        assertFalse("End date of holiday must be skipped", sessions.any { it.sessionDate == holidayEnd })
        assertTrue("First non-holiday past date should be marked", sessions.any { it.sessionDate == expectedFilledDay })
    }

    private fun createInMemoryRepository(): AttendSmartlyRepository {
        val subjects = MutableStateFlow<List<SubjectEntity>>(emptyList())
        val entriesFlow = MutableStateFlow<List<TimetableEntryEntity>>(emptyList())
        val sessions = MutableStateFlow<List<AttendanceSessionEntity>>(emptyList())
        val unitsFlow = MutableStateFlow<List<AttendanceUnitEntity>>(emptyList())
        val holidays = MutableStateFlow<List<HolidayEntity>>(emptyList())
        val events = MutableStateFlow<List<EventEntity>>(emptyList())

        var nextSubId = 1L
        var nextEntryId = 1L
        var nextSessionId = 1L
        var nextUnitId = 1L
        var nextHolidayId = 1L
        var nextEventId = 1L

        val subjectDao = object : SubjectDao {
            override fun getActiveSubjects(): Flow<List<SubjectEntity>> = subjects.map { l -> l.filter { !it.isArchived } }
            override fun getAllSubjects(): Flow<List<SubjectEntity>> = subjects
            override fun getSubjectByIdFlow(id: Long): Flow<SubjectEntity?> = subjects.map { l -> l.find { it.id == id } }
            override suspend fun getSubjectById(id: Long): SubjectEntity? = subjects.value.find { it.id == id }
            override suspend fun insertSubject(subject: SubjectEntity): Long {
                val id = if (subject.id > 0) subject.id else nextSubId++
                subjects.value = subjects.value.filterNot { it.id == id } + subject.copy(id = id)
                return id
            }
            override suspend fun updateSubject(subject: SubjectEntity) { subjects.value = subjects.value.map { if (it.id == subject.id) subject else it } }
            override suspend fun setArchivedStatus(id: Long, isArchived: Boolean) { subjects.value = subjects.value.map { if (it.id == id) it.copy(isArchived = isArchived) else it } }
            override suspend fun deleteSubject(subject: SubjectEntity) = deleteSubjectById(subject.id)
            override suspend fun deleteSubjectById(id: Long) { subjects.value = subjects.value.filterNot { it.id == id } }
        }

        val timetableDao = object : TimetableDao {
            override fun getAllActiveEntries(currentDate: String): Flow<List<TimetableEntryEntity>> = entriesFlow
            override fun getAllActiveEntriesRaw(): Flow<List<TimetableEntryEntity>> = entriesFlow
            override fun getAllEntries(): Flow<List<TimetableEntryEntity>> = entriesFlow
            override fun getEntriesForDay(dayOfWeek: Int, currentDate: String): Flow<List<TimetableEntryEntity>> = entriesFlow.map { it.filter { e -> e.dayOfWeek == dayOfWeek && e.isActive } }
            override fun getEntriesForDayAndDate(dayOfWeek: Int, date: String): Flow<List<TimetableEntryEntity>> = entriesFlow.map { it.filter { e -> e.dayOfWeek == dayOfWeek && e.isActive } }
            override fun getEntriesForSubject(subjectId: Long): Flow<List<TimetableEntryEntity>> = entriesFlow.map { it.filter { e -> e.subjectId == subjectId } }
            override suspend fun getEntryById(id: Long): TimetableEntryEntity? = entriesFlow.value.find { it.id == id }
            override suspend fun insertEntry(entry: TimetableEntryEntity): Long {
                val id = if (entry.id > 0) entry.id else nextEntryId++
                entriesFlow.value = entriesFlow.value.filterNot { it.id == id } + entry.copy(id = id)
                return id
            }
            override suspend fun insertEntries(entries: List<TimetableEntryEntity>): List<Long> = entries.map { insertEntry(it) }
            override suspend fun updateEntry(entry: TimetableEntryEntity) { entriesFlow.value = entriesFlow.value.map { if (it.id == entry.id) entry else it } }
            override suspend fun updateEntries(entries: List<TimetableEntryEntity>) = entries.forEach { updateEntry(it) }
            override suspend fun deleteEntry(entry: TimetableEntryEntity) = deleteEntryById(entry.id)
            override suspend fun deleteEntryById(id: Long) { entriesFlow.value = entriesFlow.value.filterNot { it.id == id } }
            override suspend fun endActiveTimetableEntries(endDate: String, updatedAt: Long) {}
            override suspend fun setEntryEndDate(id: Long, endDate: String, updatedAt: Long) {}
            override suspend fun deleteAllEntries() { entriesFlow.value = emptyList() }
        }

        val attendanceDao = object : AttendanceDao {
            override fun getSessionsForDate(date: String): Flow<List<AttendanceSessionEntity>> = sessions.map { it.filter { s -> s.sessionDate == date } }
            override suspend fun getSessionForSubjectAndDate(subjectId: Long, date: String): AttendanceSessionEntity? = sessions.value.firstOrNull { it.subjectId == subjectId && it.sessionDate == date }
            override suspend fun getSessionForSubjectDateAndTime(subjectId: Long, date: String, startTime: String): AttendanceSessionEntity? = sessions.value.firstOrNull { it.subjectId == subjectId && it.sessionDate == date && it.startTime == startTime }
            override suspend fun getSessionForTimetableAndDate(timetableEntryId: Long, date: String): AttendanceSessionEntity? = sessions.value.firstOrNull { it.timetableEntryId == timetableEntryId && it.sessionDate == date }
            override fun getSessionsForSubject(subjectId: Long): Flow<List<AttendanceSessionEntity>> = sessions.map { it.filter { s -> s.subjectId == subjectId } }
            override fun getAllSessions(): Flow<List<AttendanceSessionEntity>> = sessions
            override suspend fun getSessionById(sessionId: Long): AttendanceSessionEntity? = sessions.value.find { it.id == sessionId }
            override suspend fun insertSession(session: AttendanceSessionEntity): Long {
                val id = if (session.id > 0) session.id else nextSessionId++
                sessions.value = sessions.value.filterNot { it.id == id } + session.copy(id = id)
                return id
            }
            override suspend fun updateSession(session: AttendanceSessionEntity) { sessions.value = sessions.value.map { if (it.id == session.id) session else it } }
            override suspend fun deleteSession(session: AttendanceSessionEntity) = deleteSessionById(session.id)
            override suspend fun deleteSessionById(sessionId: Long) {
                sessions.value = sessions.value.filterNot { it.id == sessionId }
                deleteUnitsForSession(sessionId)
            }
            override suspend fun getSessionsForTimetableEntry(timetableEntryId: Long): List<AttendanceSessionEntity> = sessions.value.filter { it.timetableEntryId == timetableEntryId }
            override suspend fun getSessionsForTimetableEntryFromDate(timetableEntryId: Long, fromDate: String): List<AttendanceSessionEntity> = sessions.value.filter { it.timetableEntryId == timetableEntryId && it.sessionDate >= fromDate }
            override fun getUnitsForSessionFlow(sessionId: Long): Flow<List<AttendanceUnitEntity>> = unitsFlow.map { it.filter { u -> u.sessionId == sessionId }.sortedBy { u -> u.unitIndex } }
            override suspend fun getUnitsForSession(sessionId: Long): List<AttendanceUnitEntity> = unitsFlow.value.filter { it.sessionId == sessionId }.sortedBy { it.unitIndex }
            override fun getAllUnitsForSubject(subjectId: Long): Flow<List<AttendanceUnitEntity>> = unitsFlow
            override fun getAllUnits(): Flow<List<AttendanceUnitEntity>> = unitsFlow
            override suspend fun getUnitById(unitId: Long): AttendanceUnitEntity? = unitsFlow.value.find { it.id == unitId }
            override suspend fun insertUnit(unit: AttendanceUnitEntity): Long {
                val id = if (unit.id > 0) unit.id else nextUnitId++
                unitsFlow.value = unitsFlow.value.filterNot { it.id == id } + unit.copy(id = id)
                return id
            }
            override suspend fun insertUnits(units: List<AttendanceUnitEntity>): List<Long> = units.map { insertUnit(it) }
            override suspend fun updateUnit(unit: AttendanceUnitEntity) { unitsFlow.value = unitsFlow.value.map { if (it.id == unit.id) unit else it } }
            override suspend fun updateUnits(units: List<AttendanceUnitEntity>) = units.forEach { updateUnit(it) }
            override suspend fun deleteUnit(unit: AttendanceUnitEntity) { unitsFlow.value = unitsFlow.value.filterNot { it.id == unit.id } }
            override suspend fun deleteUnitsForSession(sessionId: Long) { unitsFlow.value = unitsFlow.value.filterNot { it.sessionId == sessionId } }
        }

        val holidayDao = object : HolidayDao {
            override fun getAllHolidays(): Flow<List<HolidayEntity>> = holidays
            override suspend fun getHolidayByDate(date: String): HolidayEntity? = holidays.value.firstOrNull { it.coversDate(date) }
            override suspend fun getHolidayById(id: Long): HolidayEntity? = holidays.value.firstOrNull { it.id == id }
            override suspend fun insertHoliday(holiday: HolidayEntity): Long {
                val id = if (holiday.id > 0) holiday.id else nextHolidayId++
                holidays.value = holidays.value.filterNot { it.id == id } + holiday.copy(id = id)
                return id
            }
            override suspend fun updateHoliday(holiday: HolidayEntity) { holidays.value = holidays.value.map { if (it.id == holiday.id) holiday else it } }
            override suspend fun deleteHoliday(holiday: HolidayEntity) = deleteHolidayById(holiday.id)
            override suspend fun deleteHolidayById(id: Long) { holidays.value = holidays.value.filterNot { it.id == id } }
        }

        val eventDao = object : EventDao {
            override fun getAllEvents(): Flow<List<EventEntity>> = events
            override fun getEventsForDate(date: String): Flow<List<EventEntity>> = events.map { it.filter { ev -> ev.date == date } }
            override suspend fun getEventsForDateSync(date: String): List<EventEntity> = events.value.filter { it.date == date }
            override suspend fun getEventById(id: Long): EventEntity? = events.value.firstOrNull { it.id == id }
            override suspend fun insertEvent(event: EventEntity): Long {
                val id = if (event.id > 0) event.id else nextEventId++
                events.value = events.value.filterNot { it.id == id } + event.copy(id = id)
                return id
            }
            override suspend fun updateEvent(event: EventEntity) { events.value = events.value.map { if (it.id == event.id) event else it } }
            override suspend fun deleteEvent(event: EventEntity) = deleteEventById(event.id)
            override suspend fun deleteEventById(id: Long) { events.value = events.value.filterNot { it.id == id } }
            override suspend fun deleteAllEvents() { events.value = emptyList() }
        }

        return AttendSmartlyRepository(subjectDao, timetableDao, attendanceDao, holidayDao, eventDao)
    }
}
