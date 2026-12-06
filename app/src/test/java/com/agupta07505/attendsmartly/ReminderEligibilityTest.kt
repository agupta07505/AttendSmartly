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
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderEligibilityTest {

    @Test
    fun testReminderOnlyEligibleWhenClassIsCompletelyUnmarked() = runBlocking {
        val repo = createInMemoryRepository()
        val mondayIso = "2026-12-07"
        val subId = repo.insertSubject(SubjectEntity(name = "Databases"))
        val entryId = repo.insertTimetableEntry(
            TimetableEntryEntity(
                subjectId = subId,
                dayOfWeek = 1,
                startTime = "09:00",
                endTime = "10:00",
                attendanceUnitCount = 1
            )
        )

        // Fresh unmarked timetable slot -> eligible for reminder
        assertTrue(repo.isClassUnmarkedForReminder(entryId, mondayIso))

        // Session created with UNMARKED unit -> still eligible
        val sessionId = repo.createOrUpdateSessionWithUnits(
            AttendanceSessionEntity(
                subjectId = subId,
                timetableEntryId = entryId,
                sessionDate = mondayIso,
                startTime = "09:00",
                endTime = "10:00",
                expectedUnitCount = 1
            ),
            listOf(AttendanceUnitEntity(sessionId = 0, unitIndex = 0, status = AttendanceStatus.UNMARKED.name))
        )
        assertTrue(repo.isClassUnmarkedForReminder(entryId, mondayIso))

        // Any marked status (Present, Absent, Bunked, Cancelled, Event Attended) -> NOT eligible
        listOf(
            AttendanceStatus.PRESENT,
            AttendanceStatus.ABSENT,
            AttendanceStatus.BUNKED,
            AttendanceStatus.CANCELLED,
            AttendanceStatus.EVENT_ATTENDED
        ).forEach { status ->
            repo.markCompleteSessionStatus(sessionId, status)
            assertFalse(
                "Reminder must NOT show when class is already marked $status",
                repo.isClassUnmarkedForReminder(entryId, mondayIso)
            )
        }

        // Clearing back to UNMARKED -> eligible again
        repo.resetSessionAttendance(sessionId)
        assertTrue(repo.isClassUnmarkedForReminder(entryId, mondayIso))
    }

    @Test
    fun testReminderSkippedOnHolidayEventOrRescheduledAway() = runBlocking {
        val repo = createInMemoryRepository()
        val mondayIso = "2026-12-07"
        val subId = repo.insertSubject(SubjectEntity(name = "Algorithms"))
        val entryId = repo.insertTimetableEntry(
            TimetableEntryEntity(
                subjectId = subId,
                dayOfWeek = 1,
                startTime = "10:00",
                endTime = "11:00",
                attendanceUnitCount = 1
            )
        )

        // Overlapping Event -> skipped
        val eventId = repo.insertEventRaw(
            EventEntity(
                date = mondayIso,
                title = "Tech Fest",
                startTime = "09:00",
                endTime = "13:00"
            )
        )
        assertFalse(repo.isClassUnmarkedForReminder(entryId, mondayIso))
        repo.deleteEvent(eventId)
        assertTrue(repo.isClassUnmarkedForReminder(entryId, mondayIso))

        // Holiday -> skipped
        val holidayId = repo.insertHoliday(HolidayEntity(date = mondayIso, title = "Public Holiday"))
        assertFalse(repo.isClassUnmarkedForReminder(entryId, mondayIso))
        repo.deleteHoliday(holidayId)
        assertTrue(repo.isClassUnmarkedForReminder(entryId, mondayIso))

        // Rescheduled away -> skipped
        repo.rescheduleClassSession(
            originalDate = mondayIso,
            timetableEntryId = entryId,
            subjectId = subId,
            originalTime = "10:00",
            newDate = "2026-12-08",
            newStartTime = "14:00",
            newEndTime = "15:00",
            unitCount = 1
        )
        assertFalse(repo.isClassUnmarkedForReminder(entryId, mondayIso))
    }

    @Test
    fun testHolidayRangeSuppressesReminderOnStartMiddleAndEndDates() = runBlocking {
        val repo = createInMemoryRepository()
        val subId = repo.insertSubject(SubjectEntity(name = "Software Engineering"))
        val entryId = repo.insertTimetableEntry(
            TimetableEntryEntity(
                subjectId = subId,
                dayOfWeek = 1,
                startTime = "10:00",
                endTime = "11:00",
                attendanceUnitCount = 1
            )
        )

        val holidayId = repo.saveHoliday(
            HolidayEntity(
                date = "2026-12-20",
                endDate = "2026-12-22",
                title = "Winter Break"
            )
        )

        assertTrue(repo.isClassUnmarkedForReminder(entryId, "2026-12-19"))
        assertFalse(repo.isClassUnmarkedForReminder(entryId, "2026-12-20")) // start inclusive
        assertFalse(repo.isClassUnmarkedForReminder(entryId, "2026-12-21")) // middle date
        assertFalse(repo.isClassUnmarkedForReminder(entryId, "2026-12-22")) // end inclusive
        assertTrue(repo.isClassUnmarkedForReminder(entryId, "2026-12-23"))

        repo.deleteHoliday(holidayId)
        assertTrue(repo.isClassUnmarkedForReminder(entryId, "2026-12-21"))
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
            override suspend fun deleteSubjectById(id: Long) { subjects.value = subjects.value.filterNot { it.id == id } }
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
            override suspend fun deleteEntryById(id: Long) { entriesFlow.value = entriesFlow.value.filterNot { it.id == id } }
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
