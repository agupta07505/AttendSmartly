/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.subjectdetails

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.data.preferences.UserPreferences
import com.agupta07505.attendsmartly.data.preferences.UserPreferencesRepository
import com.agupta07505.attendsmartly.data.repository.AttendSmartlyRepository
import com.agupta07505.attendsmartly.domain.calculator.AttendanceCalculator
import com.agupta07505.attendsmartly.domain.calculator.AttendanceSummary
import com.agupta07505.attendsmartly.domain.calculator.DetailedSessionReportRow
import com.agupta07505.attendsmartly.domain.calculator.SubjectReportHelper
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.domain.model.SessionWithUnits
import com.agupta07505.attendsmartly.util.ExportImportUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class SubjectDetailViewModel(
    private val repository: AttendSmartlyRepository,
    private val subjectId: Long,
    private val preferencesRepository: UserPreferencesRepository? = null
) : ViewModel() {

    val userPreferences: StateFlow<UserPreferences> = (preferencesRepository?.userPreferencesFlow ?: flowOf(UserPreferences()))
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    private val _statusFilter = MutableStateFlow<AttendanceStatus?>(null)
    val statusFilter: StateFlow<AttendanceStatus?> = _statusFilter.asStateFlow()

    val subject: StateFlow<SubjectEntity?> = repository.getSubjectByIdFlow(subjectId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val detailedRows: StateFlow<List<DetailedSessionReportRow>> = combine(
        subject,
        repository.getSessionsForSubject(subjectId),
        repository.getAllUnitsForSubject(subjectId),
        combine(repository.allEvents, repository.allHolidays) { events, holidays -> events to holidays },
        userPreferences
    ) { sub, sessions, units, eventsAndHolidays, prefs ->
        val (events, holidays) = eventsAndHolidays
        val dummySub = sub ?: SubjectEntity(id = subjectId, name = "")
        SubjectReportHelper.buildSubjectReports(
            subjects = listOf(dummySub),
            sessions = sessions,
            units = units,
            events = events,
            holidays = holidays,
            trackBySemester = prefs.trackBySemester,
            semesterStartDate = prefs.semesterStartDate,
            semesterEndDate = prefs.semesterEndDate,
            subjectIdFilter = subjectId,
            includeArchivedSubjects = true,
            sortDescending = true
        ).firstOrNull()?.rows ?: emptyList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val filteredDetailedRows: StateFlow<List<DetailedSessionReportRow>> = combine(
        detailedRows,
        _statusFilter
    ) { rows, filter ->
        if (filter == null) rows
        else rows.filter { row -> row.unitStatuses.any { it == filter } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val subjectSessions: StateFlow<List<SessionWithUnits>> = combine(
        repository.getSessionsForSubject(subjectId),
        repository.getAllUnitsForSubject(subjectId),
        userPreferences
    ) { sessions, units, prefs ->
        val validSessions = if (prefs.trackBySemester && (prefs.semesterStartDate.isNotBlank() || prefs.semesterEndDate.isNotBlank())) {
            sessions.filter { session ->
                val afterStart = prefs.semesterStartDate.isBlank() || session.sessionDate >= prefs.semesterStartDate
                val beforeEnd = prefs.semesterEndDate.isBlank() || session.sessionDate <= prefs.semesterEndDate
                afterStart && beforeEnd
            }
        } else {
            sessions
        }
        validSessions.map { session ->
            val sessionUnits = units.filter { it.sessionId == session.id }
            SessionWithUnits(session = session, units = sessionUnits)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val summary: StateFlow<AttendanceSummary> = combine(
        subject,
        repository.getSessionsForSubject(subjectId),
        repository.getAllUnitsForSubject(subjectId),
        repository.allHolidays,
        userPreferences
    ) { sub, sessions, units, holidays, prefs ->
        val target = sub?.targetPercentage ?: 75.0
        val validSessionIds = SubjectReportHelper.filterActiveNonHolidaySessions(
            sessions = sessions,
            holidays = holidays,
            trackBySemester = prefs.trackBySemester,
            semesterStartDate = prefs.semesterStartDate,
            semesterEndDate = prefs.semesterEndDate
        ).map { it.id }.toSet()
        val validUnits = units.filter { validSessionIds.contains(it.sessionId) }
        val statuses = validUnits.mapNotNull {
            try { AttendanceStatus.valueOf(it.status) } catch (e: Exception) { null }
        }
        AttendanceCalculator.calculate(statuses, target)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AttendanceCalculator.calculate(emptyList()))

    fun updateUnitStatus(unitId: Long, newStatus: AttendanceStatus) {
        viewModelScope.launch {
            repository.updateUnitStatus(unitId, newStatus)
        }
    }

    fun markAllSessionStatus(sessionId: Long, status: AttendanceStatus) {
        viewModelScope.launch {
            repository.markCompleteSessionStatus(sessionId, status)
        }
    }

    fun resetSession(sessionId: Long) {
        viewModelScope.launch {
            repository.resetSessionAttendance(sessionId)
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
        }
    }

    fun markPastAttendance(count: Int, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val (success, message) = repository.markPastAttendanceForSubject(subjectId, count)
            onResult(success, message)
        }
    }

    fun selectStatusFilter(status: AttendanceStatus?) {
        _statusFilter.value = status
    }

    fun exportSubjectReportCsv(context: Context, uri: Uri, onResult: (Boolean) -> Unit) {
        val prefs = userPreferences.value
        viewModelScope.launch {
            val success = ExportImportUtils.exportDetailedAttendanceCsv(
                context = context,
                repository = repository,
                uri = uri,
                subjectId = subjectId,
                trackBySemester = prefs.trackBySemester,
                semesterStartDate = prefs.semesterStartDate,
                semesterEndDate = prefs.semesterEndDate
            )
            onResult(success)
        }
    }
}
