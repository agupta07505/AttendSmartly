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
import com.agupta07505.attendsmartly.domain.calculator.EventOverlapHelper
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventAttendanceTest {

    @Test
    fun testEventOverlapHelperBoundaryCases() {
        // Adjacent classes do NOT overlap event
        assertFalse(EventOverlapHelper.doIntervalsOverlap("09:00", "10:00", "10:00", "13:00"))
        assertFalse(EventOverlapHelper.doIntervalsOverlap("13:00", "14:00", "10:00", "13:00"))

        // Partial and full containment overlap
        assertTrue(EventOverlapHelper.doIntervalsOverlap("09:30", "10:30", "10:00", "13:00"))
        assertTrue(EventOverlapHelper.doIntervalsOverlap("11:00", "12:00", "10:00", "13:00"))
        assertTrue(EventOverlapHelper.doIntervalsOverlap("08:00", "18:00", "10:00", "13:00"))

        // Full day overlap
        assertTrue(EventOverlapHelper.doIntervalsOverlap("14:00", "15:00", "00:00", "23:59"))
    }

    @Test
    fun testRecordEventMarksOnlyOverlappingClassesAndUserOverrideTakesPrecedence() = runBlocking {
        val repo = createInMemoryRepository()

        // 2026-12-07 is a Monday (dayOfWeek = 1)
        val mondayIso = "2026-12-07"
        val subMorning = repo.insertSubject(SubjectEntity(name = "Math"))
        val subMid1 = repo.insertSubject(SubjectEntity(name = "DBMS"))
        val subMid2 = repo.insertSubject(SubjectEntity(name = "OS Lab"))
        val subEvening = repo.insertSubject(SubjectEntity(name = "English"))

        val eMorning = repo.insertTimetableEntry(TimetableEntryEntity(subjectId = subMorning, dayOfWeek = 1, startTime = "08:00", endTime = "09:00", attendanceUnitCount = 1))
        val eMid1 = repo.insertTimetableEntry(TimetableEntryEntity(subjectId = subMid1, dayOfWeek = 1, startTime = "10:00", endTime = "11:00", attendanceUnitCount = 1))
        val eMid2 = repo.insertTimetableEntry(TimetableEntryEntity(subjectId = subMid2, dayOfWeek = 1, startTime = "11:30", endTime = "13:30", attendanceUnitCount = 2))
        val eEvening = repo.insertTimetableEntry(TimetableEntryEntity(subjectId = subEvening, dayOfWeek = 1, startTime = "15:00", endTime = "16:00", attendanceUnitCount = 1))

        val (eventId, markedCount) = repo.recordEventAndMarkClasses(
            EventEntity(
                date = mondayIso,
                title = "Tech Symposium",
                startTime = "10:00",
                endTime = "13:00",
                location = "Main Auditorium",
                organizer = "CSE Dept",
                notes = "Project Expo"
            ),
            overrideExistingMarks = false
        )

        assertTrue(eventId > 0)
        // Mid1 (10:00-11:00) and Mid2 (11:30-13:30) overlap 10:00-13:00
        assertEquals(2, markedCount)

        // Morning and Evening classes must NOT be marked
        assertEquals(null, repo.getSessionForTimetableAndDate(eMorning, mondayIso))
        assertEquals(null, repo.getSessionForTimetableAndDate(eEvening, mondayIso))

        val mid1Session = repo.getSessionForTimetableAndDate(eMid1, mondayIso)!!
        val mid2Session = repo.getSessionForTimetableAndDate(eMid2, mondayIso)!!
        val mid1Units = repo.getUnitsForSession(mid1Session.id).first()
        val mid2Units = repo.getUnitsForSession(mid2Session.id).first()

        assertEquals(listOf(AttendanceStatus.EVENT_ATTENDED.name), mid1Units.map { it.status })
        assertEquals(listOf(AttendanceStatus.EVENT_ATTENDED.name, AttendanceStatus.EVENT_ATTENDED.name), mid2Units.map { it.status })

        // Verify calculator does NOT count EVENT_ATTENDED as Present or Absent
        val initialSummary = AttendanceCalculator.calculate(
            (mid1Units + mid2Units).map { AttendanceStatus.valueOf(it.status) }
        )
        assertEquals(0, initialSummary.totalConductedUnits)
        assertEquals(0, initialSummary.presentUnits)
        assertEquals(0, initialSummary.absentUnits)
        assertEquals(3, initialSummary.eventAttendedUnits)

        // User marks Mid1 as PRESENT (e.g., OD credit approved!) -> now counts as Present!
        repo.markCompleteSessionStatus(mid1Session.id, AttendanceStatus.PRESENT)
        val afterUserMarkUnits = repo.getUnitsForSession(mid1Session.id).first() + repo.getUnitsForSession(mid2Session.id).first()
        val updatedSummary = AttendanceCalculator.calculate(
            afterUserMarkUnits.map { AttendanceStatus.valueOf(it.status) }
        )
        assertEquals(1, updatedSummary.totalConductedUnits)
        assertEquals(1, updatedSummary.presentUnits)
        assertEquals(0, updatedSummary.absentUnits)
        assertEquals(2, updatedSummary.eventAttendedUnits)
        assertEquals(100.0, updatedSummary.percentage, 0.01)

        // Deleting event reverts untouched EVENT_ATTENDED (Mid2) -> UNMARKED, but preserves user PRESENT (Mid1)
        repo.deleteEvent(eventId)
        assertEquals(listOf(AttendanceStatus.PRESENT.name), repo.getUnitsForSession(mid1Session.id).first().map { it.status })
        assertEquals(listOf(AttendanceStatus.UNMARKED.name, AttendanceStatus.UNMARKED.name), repo.getUnitsForSession(mid2Session.id).first().map { it.status })
    }

    @Test
    fun testEventRespectsExistingMarksUnlessOverrideEnabled() = runBlocking {
        val repo = createInMemoryRepository()
        val mondayIso = "2026-12-07"
        val subId = repo.insertSubject(SubjectEntity(name = "Networks"))
        val entryId = repo.insertTimetableEntry(TimetableEntryEntity(subjectId = subId, dayOfWeek = 1, startTime = "10:00", endTime = "11:00", attendanceUnitCount = 1))

        val sessId = repo.createOrUpdateSessionWithUnits(
            AttendanceSessionEntity(
                subjectId = subId,
                timetableEntryId = entryId,
                sessionDate = mondayIso,
                startTime = "10:00",
                endTime = "11:00",
                expectedUnitCount = 1
            ),
            listOf(AttendanceUnitEntity(sessionId = 0, unitIndex = 0, status = AttendanceStatus.ABSENT.name))
        )

        // Without override -> existing ABSENT mark stays untouched
        repo.recordEventAndMarkClasses(
            EventEntity(date = mondayIso, title = "Hackathon", startTime = "09:00", endTime = "17:00"),
            overrideExistingMarks = false
        )
        assertEquals(AttendanceStatus.ABSENT.name, repo.getUnitsForSession(sessId).first().first().status)

        // With override -> updates to EVENT_ATTENDED
        val (_, countWithOverride) = repo.recordEventAndMarkClasses(
            EventEntity(date = mondayIso, title = "Hackathon", startTime = "09:00", endTime = "17:00"),
            overrideExistingMarks = true
        )
        assertEquals(1, countWithOverride)
        assertEquals(AttendanceStatus.EVENT_ATTENDED.name, repo.getUnitsForSession(sessId).first().first().status)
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
            override suspend fun updateSubject(subject: SubjectEntity) {
                subjects.value = subjects.value.map { if (it.id == subject.id) subject else it }
            }
            override suspend fun setArchivedStatus(id: Long, isArchived: Boolean) {
                subjects.value = subjects.value.map { if (it.id == id) it.copy(isArchived = isArchived) else it }
            }
            override suspend fun deleteSubject(subject: SubjectEntity) = deleteSubjectById(subject.id)
            override suspend fun deleteSubjectById(id: Long) {
                subjects.value = subjects.value.filterNot { it.id == id }
            }
        }

        val timetableDao = object : TimetableDao {
            override fun getAllActiveEntries(currentDate: String): Flow<List<TimetableEntryEntity>> = entriesFlow
            override fun getAllActiveEntriesRaw(): Flow<List<TimetableEntryEntity>> = entriesFlow
            override fun getAllEntries(): Flow<List<TimetableEntryEntity>> = entriesFlow
            override fun getEntriesForDay(dayOfWeek: Int, currentDate: String): Flow<List<TimetableEntryEntity>> =
                entriesFlow.map { it.filter { e -> e.dayOfWeek == dayOfWeek && e.isActive } }
            override fun getEntriesForDayAndDate(dayOfWeek: Int, date: String): Flow<List<TimetableEntryEntity>> =
                entriesFlow.map { it.filter { e -> e.dayOfWeek == dayOfWeek && e.isActive } }
            override fun getEntriesForSubject(subjectId: Long): Flow<List<TimetableEntryEntity>> =
                entriesFlow.map { it.filter { e -> e.subjectId == subjectId } }
            override suspend fun getEntryById(id: Long): TimetableEntryEntity? = entriesFlow.value.find { it.id == id }
            override suspend fun insertEntry(entry: TimetableEntryEntity): Long {
                val id = if (entry.id > 0) entry.id else nextEntryId++
                entriesFlow.value = entriesFlow.value.filterNot { it.id == id } + entry.copy(id = id)
                return id
            }
            override suspend fun insertEntries(entries: List<TimetableEntryEntity>): List<Long> = entries.map { insertEntry(it) }
            override suspend fun updateEntry(entry: TimetableEntryEntity) {
                entriesFlow.value = entriesFlow.value.map { if (it.id == entry.id) entry else it }
            }
            override suspend fun updateEntries(entries: List<TimetableEntryEntity>) = entries.forEach { updateEntry(it) }
            override suspend fun deleteEntry(entry: TimetableEntryEntity) = deleteEntryById(entry.id)
            override suspend fun deleteEntryById(id: Long) {
                entriesFlow.value = entriesFlow.value.filterNot { it.id == id }
            }
            override suspend fun endActiveTimetableEntries(endDate: String, updatedAt: Long) {}
            override suspend fun setEntryEndDate(id: Long, endDate: String, updatedAt: Long) {}
            override suspend fun deleteAllEntries() { entriesFlow.value = emptyList() }
        }

        val attendanceDao = object : AttendanceDao {
            override fun getSessionsForDate(date: String): Flow<List<AttendanceSessionEntity>> =
                sessions.map { it.filter { s -> s.sessionDate == date } }
            override suspend fun getSessionForSubjectAndDate(subjectId: Long, date: String): AttendanceSessionEntity? =
                sessions.value.firstOrNull { it.subjectId == subjectId && it.sessionDate == date }
            override suspend fun getSessionForSubjectDateAndTime(subjectId: Long, date: String, startTime: String): AttendanceSessionEntity? =
                sessions.value.firstOrNull { it.subjectId == subjectId && it.sessionDate == date && it.startTime == startTime }
            override suspend fun getSessionForTimetableAndDate(timetableEntryId: Long, date: String): AttendanceSessionEntity? =
                sessions.value.firstOrNull { it.timetableEntryId == timetableEntryId && it.sessionDate == date }
            override fun getSessionsForSubject(subjectId: Long): Flow<List<AttendanceSessionEntity>> =
                sessions.map { it.filter { s -> s.subjectId == subjectId } }
            override fun getAllSessions(): Flow<List<AttendanceSessionEntity>> = sessions
            override suspend fun getSessionById(sessionId: Long): AttendanceSessionEntity? = sessions.value.find { it.id == sessionId }
            override suspend fun insertSession(session: AttendanceSessionEntity): Long {
                val id = if (session.id > 0) session.id else nextSessionId++
                sessions.value = sessions.value.filterNot { it.id == id } + session.copy(id = id)
                return id
            }
            override suspend fun updateSession(session: AttendanceSessionEntity) {
                sessions.value = sessions.value.map { if (it.id == session.id) session else it }
            }
            override suspend fun deleteSession(session: AttendanceSessionEntity) = deleteSessionById(session.id)
            override suspend fun deleteSessionById(sessionId: Long) {
                sessions.value = sessions.value.filterNot { it.id == sessionId }
                deleteUnitsForSession(sessionId)
            }
            override suspend fun getSessionsForTimetableEntry(timetableEntryId: Long): List<AttendanceSessionEntity> =
                sessions.value.filter { it.timetableEntryId == timetableEntryId }
            override suspend fun getSessionsForTimetableEntryFromDate(timetableEntryId: Long, fromDate: String): List<AttendanceSessionEntity> =
                sessions.value.filter { it.timetableEntryId == timetableEntryId && it.sessionDate >= fromDate }
            override fun getUnitsForSessionFlow(sessionId: Long): Flow<List<AttendanceUnitEntity>> =
                unitsFlow.map { it.filter { u -> u.sessionId == sessionId }.sortedBy { u -> u.unitIndex } }
            override suspend fun getUnitsForSession(sessionId: Long): List<AttendanceUnitEntity> =
                unitsFlow.value.filter { it.sessionId == sessionId }.sortedBy { it.unitIndex }
            override fun getAllUnitsForSubject(subjectId: Long): Flow<List<AttendanceUnitEntity>> = unitsFlow
            override fun getAllUnits(): Flow<List<AttendanceUnitEntity>> = unitsFlow
            override suspend fun getUnitById(unitId: Long): AttendanceUnitEntity? = unitsFlow.value.find { it.id == unitId }
            override suspend fun insertUnit(unit: AttendanceUnitEntity): Long {
                val id = if (unit.id > 0) unit.id else nextUnitId++
                unitsFlow.value = unitsFlow.value.filterNot { it.id == id } + unit.copy(id = id)
                return id
            }
            override suspend fun insertUnits(units: List<AttendanceUnitEntity>): List<Long> = units.map { insertUnit(it) }
            override suspend fun updateUnit(unit: AttendanceUnitEntity) {
                unitsFlow.value = unitsFlow.value.map { if (it.id == unit.id) unit else it }
            }
            override suspend fun updateUnits(units: List<AttendanceUnitEntity>) = units.forEach { updateUnit(it) }
            override suspend fun deleteUnit(unit: AttendanceUnitEntity) {
                unitsFlow.value = unitsFlow.value.filterNot { it.id == unit.id }
            }
            override suspend fun deleteUnitsForSession(sessionId: Long) {
                unitsFlow.value = unitsFlow.value.filterNot { it.sessionId == sessionId }
            }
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
            override suspend fun updateHoliday(holiday: HolidayEntity) {
                holidays.value = holidays.value.map { if (it.id == holiday.id) holiday else it }
            }
            override suspend fun deleteHoliday(holiday: HolidayEntity) = deleteHolidayById(holiday.id)
            override suspend fun deleteHolidayById(id: Long) { holidays.value = holidays.value.filterNot { it.id == id } }
        }

        val eventDao = object : EventDao {
            override fun getAllEvents(): Flow<List<EventEntity>> = events
            override fun getEventsForDate(date: String): Flow<List<EventEntity>> =
                events.map { it.filter { ev -> ev.date == date } }
            override suspend fun getEventsForDateSync(date: String): List<EventEntity> =
                events.value.filter { it.date == date }
            override suspend fun getEventById(id: Long): EventEntity? =
                events.value.firstOrNull { it.id == id }
            override suspend fun insertEvent(event: EventEntity): Long {
                val id = if (event.id > 0) event.id else nextEventId++
                events.value = events.value.filterNot { it.id == id } + event.copy(id = id)
                return id
            }
            override suspend fun updateEvent(event: EventEntity) {
                events.value = events.value.map { if (it.id == event.id) event else it }
            }
            override suspend fun deleteEvent(event: EventEntity) = deleteEventById(event.id)
            override suspend fun deleteEventById(id: Long) { events.value = events.value.filterNot { it.id == id } }
            override suspend fun deleteAllEvents() { events.value = emptyList() }
        }

        return AttendSmartlyRepository(subjectDao, timetableDao, attendanceDao, holidayDao, eventDao)
    }
}
