/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agupta07505.attendsmartly.data.local.entity.AttendanceSessionEntity
import com.agupta07505.attendsmartly.data.local.entity.AttendanceUnitEntity
import com.agupta07505.attendsmartly.data.local.entity.EventEntity
import com.agupta07505.attendsmartly.data.local.entity.HolidayEntity
import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.data.local.entity.TimetableEntryEntity
import com.agupta07505.attendsmartly.data.preferences.UserPreferences
import com.agupta07505.attendsmartly.data.preferences.UserPreferencesRepository
import com.agupta07505.attendsmartly.data.repository.AttendSmartlyRepository
import com.agupta07505.attendsmartly.domain.calculator.AttendanceCalculator
import com.agupta07505.attendsmartly.domain.calculator.AttendanceSummary
import com.agupta07505.attendsmartly.domain.calculator.EventOverlapHelper
import com.agupta07505.attendsmartly.domain.calculator.SubjectReportHelper
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.domain.model.ClassScheduleItem
import com.agupta07505.attendsmartly.util.DateUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val repository: AttendSmartlyRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val _selectedDateIso = MutableStateFlow(DateUtils.todayIso())
    val selectedDateIso: StateFlow<String> = _selectedDateIso.asStateFlow()

    val userPreferences: StateFlow<UserPreferences> = preferencesRepository.userPreferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val allActiveSubjects: StateFlow<List<SubjectEntity>> = repository.activeSubjects
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selectedDateEvents: StateFlow<List<EventEntity>> = _selectedDateIso
        .flatMapLatest { dateIso -> repository.getEventsForDate(dateIso) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selectedDateHoliday: StateFlow<HolidayEntity?> = combine(
        _selectedDateIso,
        repository.allHolidays
    ) { dateIso, holidays ->
        holidays.find { it.coversDate(dateIso) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // Last action for Undo
    private var lastSessionIdForUndo: Long? = null
    private var lastUnitsStateForUndo: List<AttendanceUnitEntity>? = null

    val todaySchedules: StateFlow<List<ClassScheduleItem>> = _selectedDateIso
        .flatMapLatest { dateIso ->
            val dayOfWeek = DateUtils.getDayOfWeekInt(dateIso)
            val coreFlow = combine(
                repository.getTimetableForDayAndDate(dayOfWeek, dateIso),
                repository.allSubjects,
                repository.getSessionsForDate(dateIso),
                repository.allUnits,
                repository.allHolidays
            ) { timetable, subjects, sessions, allUnits, holidays ->
                ScheduleInputs(timetable, subjects, sessions, allUnits, holidays)
            }
            combine(coreFlow, repository.getEventsForDate(dateIso)) { inputs, events ->
                buildScheduleItemsForDate(
                    dateIso = dateIso,
                    timetable = inputs.timetable,
                    subjects = inputs.subjects,
                    sessions = inputs.sessions,
                    allUnits = inputs.allUnits,
                    holidays = inputs.holidays,
                    events = events
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private data class ScheduleInputs(
        val timetable: List<TimetableEntryEntity>,
        val subjects: List<SubjectEntity>,
        val sessions: List<AttendanceSessionEntity>,
        val allUnits: List<AttendanceUnitEntity>,
        val holidays: List<HolidayEntity>
    )

    private fun buildScheduleItemsForDate(
        dateIso: String,
        timetable: List<TimetableEntryEntity>,
        subjects: List<SubjectEntity>,
        sessions: List<AttendanceSessionEntity>,
        allUnits: List<AttendanceUnitEntity>,
        holidays: List<HolidayEntity>,
        events: List<EventEntity>
    ): List<ClassScheduleItem> {
        val dayOfWeek = DateUtils.getDayOfWeekInt(dateIso)
        val holiday = holidays.find { it.coversDate(dateIso) }
        val isHoliday = holiday != null

        // 1. Regular timetable items
        val scheduledItems = timetable.mapNotNull { entry ->
            val subject = subjects.find { it.id == entry.subjectId } ?: return@mapNotNull null
            val session = sessions.find {
                (it.timetableEntryId != null && it.timetableEntryId == entry.id) ||
                    (it.subjectId == entry.subjectId && it.startTime == entry.startTime)
            }
            val units = if (session != null) {
                allUnits.filter { it.sessionId == session.id }
            } else {
                emptyList()
            }
            val matchedEvent = EventOverlapHelper.findOverlappingEvent(
                classStart = entry.startTime,
                classEnd = entry.endTime,
                eventsOnDate = events
            )

            ClassScheduleItem(
                session = session,
                timetableEntry = entry,
                subject = subject,
                units = units,
                isHoliday = isHoliday,
                holidayTitle = holiday?.title,
                matchedEvent = matchedEvent
            )
        }

        // 2. Extra / Rescheduled sessions that are NOT already in scheduledItems
        val matchedSessionIds = scheduledItems.mapNotNull { it.session?.id }.toSet()
        val standaloneSessions = sessions.filter { session ->
            !matchedSessionIds.contains(session.id) &&
                (session.timetableEntryId == null || session.isRescheduled || allUnits.any { it.sessionId == session.id && it.status != AttendanceStatus.UNMARKED.name })
        }.mapNotNull { session ->
            val subject = subjects.find { it.id == session.subjectId } ?: return@mapNotNull null
            val units = allUnits.filter { it.sessionId == session.id }
            val syntheticTimetableEntry = TimetableEntryEntity(
                id = -session.id,
                subjectId = session.subjectId,
                dayOfWeek = dayOfWeek,
                startTime = session.startTime,
                endTime = session.endTime,
                roomOverride = subject.room,
                teacherOverride = subject.teacherName,
                attendanceUnitCount = session.expectedUnitCount
            )
            val matchedEvent = EventOverlapHelper.findOverlappingEvent(
                classStart = session.startTime,
                classEnd = session.endTime,
                eventsOnDate = events
            )

            ClassScheduleItem(
                session = session,
                timetableEntry = syntheticTimetableEntry,
                subject = subject,
                units = units,
                isHoliday = isHoliday,
                holidayTitle = holiday?.title,
                matchedEvent = matchedEvent
            )
        }

        return (scheduledItems + standaloneSessions).sortedBy { it.timetableEntry.startTime }
    }

    suspend fun getClassesForDatePreview(dateIso: String): List<ClassScheduleItem> {
        val dayOfWeek = DateUtils.getDayOfWeekInt(dateIso)
        return buildScheduleItemsForDate(
            dateIso = dateIso,
            timetable = repository.getTimetableForDayAndDate(dayOfWeek, dateIso).first(),
            subjects = repository.allSubjects.first(),
            sessions = repository.getSessionsForDate(dateIso).first(),
            allUnits = repository.allUnits.first(),
            holidays = repository.allHolidays.first(),
            events = repository.getEventsForDate(dateIso).first()
        )
    }

    val isSelectedDateInSemester: StateFlow<Boolean> = combine(
        _selectedDateIso,
        userPreferences
    ) { dateIso, prefs ->
        isDateInSemester(dateIso, prefs)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val overallSummary: StateFlow<AttendanceSummary> = combine(
        repository.allUnits,
        repository.allSessions,
        repository.allHolidays,
        userPreferences
    ) { units, sessions, holidays, prefs ->
        val validSessions = SubjectReportHelper.filterActiveNonHolidaySessions(
            sessions = sessions,
            holidays = holidays,
            trackBySemester = prefs.trackBySemester,
            semesterStartDate = prefs.semesterStartDate,
            semesterEndDate = prefs.semesterEndDate
        )
        val validSessionIds = validSessions.map { it.id }.toSet()
        val validUnits = units.filter { validSessionIds.contains(it.sessionId) }
        val statuses = validUnits.mapNotNull {
            try { AttendanceStatus.valueOf(it.status) } catch (e: Exception) { null }
        }
        AttendanceCalculator.calculate(statuses, prefs.defaultTargetAttendance)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AttendanceCalculator.calculate(emptyList()))

    fun isDateInSemester(dateIso: String, prefs: UserPreferences = userPreferences.value): Boolean {
        if (!prefs.trackBySemester) return true
        if (prefs.semesterStartDate.isNotBlank() && dateIso < prefs.semesterStartDate) return false
        if (prefs.semesterEndDate.isNotBlank() && dateIso > prefs.semesterEndDate) return false
        return true
    }

    fun selectDate(dateIso: String) {
        _selectedDateIso.value = dateIso
    }

    private suspend fun getOrCreateSession(item: ClassScheduleItem): Long {
        if (item.session != null) return item.session.id

        val newSession = AttendanceSessionEntity(
            subjectId = item.subject.id,
            timetableEntryId = if (item.timetableEntry.id > 0) item.timetableEntry.id else null,
            sessionDate = _selectedDateIso.value,
            startTime = item.timetableEntry.startTime,
            endTime = item.timetableEntry.endTime,
            expectedUnitCount = item.timetableEntry.attendanceUnitCount
        )

        val units = (0 until item.timetableEntry.attendanceUnitCount).map { index ->
            AttendanceUnitEntity(
                sessionId = 0,
                unitIndex = index,
                status = AttendanceStatus.UNMARKED.name
            )
        }

        return repository.createOrUpdateSessionWithUnits(newSession, units)
    }

    fun markPresent(item: ClassScheduleItem) {
        viewModelScope.launch {
            val sessionId = getOrCreateSession(item)
            saveUndoState(sessionId)
            repository.markOneUnitStatus(sessionId, AttendanceStatus.PRESENT)
        }
    }

    fun markAbsent(item: ClassScheduleItem) {
        viewModelScope.launch {
            val sessionId = getOrCreateSession(item)
            saveUndoState(sessionId)
            repository.markOneUnitStatus(sessionId, AttendanceStatus.ABSENT)
        }
    }

    fun markBunked(item: ClassScheduleItem) {
        viewModelScope.launch {
            val sessionId = getOrCreateSession(item)
            saveUndoState(sessionId)
            repository.markOneUnitStatus(sessionId, AttendanceStatus.BUNKED)
        }
    }

    fun markCancelled(item: ClassScheduleItem) {
        viewModelScope.launch {
            val sessionId = getOrCreateSession(item)
            saveUndoState(sessionId)
            repository.markOneUnitStatus(sessionId, AttendanceStatus.CANCELLED)
        }
    }

    fun updateUnitStatus(sessionId: Long, unitId: Long, newStatus: AttendanceStatus) {
        viewModelScope.launch {
            saveUndoState(sessionId)
            repository.updateUnitStatus(unitId, newStatus)
        }
    }

    fun markAllSessionStatus(item: ClassScheduleItem, status: AttendanceStatus) {
        viewModelScope.launch {
            val sessionId = getOrCreateSession(item)
            saveUndoState(sessionId)
            repository.markCompleteSessionStatus(sessionId, status)
        }
    }

    fun resetSession(item: ClassScheduleItem) {
        viewModelScope.launch {
            val sessionId = getOrCreateSession(item)
            saveUndoState(sessionId)
            repository.resetSessionAttendance(sessionId)
        }
    }

    fun rescheduleClass(
        item: ClassScheduleItem,
        newDate: String,
        newStartTime: String,
        newEndTime: String,
        unitCount: Int,
        reason: String = ""
    ) {
        viewModelScope.launch {
            repository.rescheduleClassSession(
                originalDate = _selectedDateIso.value,
                timetableEntryId = if (item.timetableEntry.id > 0) item.timetableEntry.id else null,
                subjectId = item.subject.id,
                originalTime = item.timetableEntry.startTime,
                newDate = newDate,
                newStartTime = newStartTime,
                newEndTime = newEndTime,
                unitCount = unitCount,
                reason = reason
            )
        }
    }

    fun rescheduleSubjectClass(
        subjectId: Long,
        originalDate: String,
        originalTime: String,
        newDate: String,
        newStartTime: String,
        newEndTime: String,
        unitCount: Int,
        reason: String = ""
    ) {
        viewModelScope.launch {
            repository.rescheduleClassSession(
                originalDate = originalDate,
                timetableEntryId = null,
                subjectId = subjectId,
                originalTime = originalTime,
                newDate = newDate,
                newStartTime = newStartTime,
                newEndTime = newEndTime,
                unitCount = unitCount,
                reason = reason
            )
        }
    }

    fun addExtraClass(
        subjectId: Long,
        dateIso: String,
        startTime: String,
        endTime: String,
        unitCount: Int,
        notes: String = ""
    ) {
        viewModelScope.launch {
            repository.addExtraClassSession(
                subjectId = subjectId,
                dateIso = dateIso,
                startTime = startTime,
                endTime = endTime,
                unitCount = unitCount,
                notes = notes
            )
        }
    }

    fun cancelReschedule(item: ClassScheduleItem) {
        viewModelScope.launch {
            val session = item.session ?: if (item.timetableEntry.id > 0) {
                repository.getSessionsForDate(_selectedDateIso.value).first().find { it.timetableEntryId == item.timetableEntry.id }
            } else null

            if (session != null) {
                repository.cancelReschedule(session)
            }
        }
    }

    private suspend fun saveUndoState(sessionId: Long) {
        lastSessionIdForUndo = sessionId
        lastUnitsStateForUndo = repository.getUnitsForSession(sessionId).first()
    }

    fun undoLastAction() {
        val sessionId = lastSessionIdForUndo ?: return
        val previousUnits = lastUnitsStateForUndo ?: return
        viewModelScope.launch {
            val session = repository.getSessionById(sessionId) ?: return@launch
            repository.createOrUpdateSessionWithUnits(session, previousUnits)
            lastSessionIdForUndo = null
            lastUnitsStateForUndo = null
        }
    }

    fun saveEvent(
        event: EventEntity,
        overrideExistingMarks: Boolean,
        onComplete: (markedClassCount: Int) -> Unit = {}
    ) {
        viewModelScope.launch {
            val (_, markedCount) = repository.recordEventAndMarkClasses(event, overrideExistingMarks)
            _selectedDateIso.value = DateUtils.normalizeDateIso(event.date, _selectedDateIso.value)
            onComplete(markedCount)
        }
    }

    fun deleteEvent(eventId: Long) {
        viewModelScope.launch {
            repository.deleteEvent(eventId)
        }
    }

    fun saveHoliday(holiday: HolidayEntity, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveHoliday(holiday)
            onComplete()
        }
    }

    fun deleteHoliday(holidayId: Long, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteHoliday(holidayId)
            onComplete()
        }
    }
}
