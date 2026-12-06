/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.analytics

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
import com.agupta07505.attendsmartly.domain.calculator.SubjectDetailedReport
import com.agupta07505.attendsmartly.domain.calculator.SubjectReportHelper
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.ui.screens.subjects.SubjectWithSummary
import com.agupta07505.attendsmartly.util.ExportImportUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class AnalyticsState(
    val overallSummary: AttendanceSummary,
    val subjectSummaries: List<SubjectWithSummary>,
    val subjectReports: List<SubjectDetailedReport>,
    val subjectsBelowTarget: List<SubjectWithSummary>,
    val subjectsNearTarget: List<SubjectWithSummary>,
    val totalSafeBunksAcrossAllSubjects: Int,
    val bestSubject: SubjectWithSummary?,
    val lowestSubject: SubjectWithSummary?
)

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsViewModel(
    private val repository: AttendSmartlyRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val userPreferences: StateFlow<UserPreferences> = preferencesRepository.userPreferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    private val _isExportingCsv = MutableStateFlow(false)
    val isExportingCsv: StateFlow<Boolean> = _isExportingCsv.asStateFlow()

    val analyticsState: StateFlow<AnalyticsState> = combine(
        repository.activeSubjects,
        repository.allSessions,
        repository.allUnits,
        repository.allEvents,
        userPreferences
    ) { subjects, sessions, units, events, prefs ->
        val validSessions = if (prefs.trackBySemester && (prefs.semesterStartDate.isNotBlank() || prefs.semesterEndDate.isNotBlank())) {
            sessions.filter { session ->
                val afterStart = prefs.semesterStartDate.isBlank() || session.sessionDate >= prefs.semesterStartDate
                val beforeEnd = prefs.semesterEndDate.isBlank() || session.sessionDate <= prefs.semesterEndDate
                afterStart && beforeEnd
            }
        } else {
            sessions
        }

        val validSessionIds = validSessions.map { it.id }.toSet()
        val validUnits = units.filter { validSessionIds.contains(it.sessionId) }

        val allStatuses = validUnits.mapNotNull {
            try { AttendanceStatus.valueOf(it.status) } catch (e: Exception) { null }
        }
        val overallSummary = AttendanceCalculator.calculate(allStatuses, prefs.defaultTargetAttendance)

        val subjectSummaries = subjects.map { subject ->
            val subSessions = validSessions.filter { it.subjectId == subject.id }
            val sessionIds = subSessions.map { it.id }.toSet()
            val subUnits = validUnits.filter { sessionIds.contains(it.sessionId) }
            val subStatuses = subUnits.mapNotNull {
                try { AttendanceStatus.valueOf(it.status) } catch (e: Exception) { null }
            }
            val summary = AttendanceCalculator.calculate(subStatuses, subject.targetPercentage)
            SubjectWithSummary(subject, summary)
        }

        val belowTarget = subjectSummaries.filter { it.summary.percentage < it.subject.targetPercentage && it.summary.totalConductedUnits > 0 }
        val nearTarget = subjectSummaries.filter {
            val diff = it.summary.percentage - it.subject.targetPercentage
            diff in 0.0..5.0 && it.summary.totalConductedUnits > 0
        }

        val totalBunks = subjectSummaries.sumOf { it.summary.safeBunks }
        val sortedByPct = subjectSummaries.filter { it.summary.totalConductedUnits > 0 }.sortedByDescending { it.summary.percentage }

        val subjectReports = SubjectReportHelper.buildSubjectReports(
            subjects = subjects,
            sessions = sessions,
            units = units,
            events = events,
            trackBySemester = prefs.trackBySemester,
            semesterStartDate = prefs.semesterStartDate,
            semesterEndDate = prefs.semesterEndDate,
            includeArchivedSubjects = true,
            sortDescending = true
        )

        AnalyticsState(
            overallSummary = overallSummary,
            subjectSummaries = subjectSummaries,
            subjectReports = subjectReports,
            subjectsBelowTarget = belowTarget,
            subjectsNearTarget = nearTarget,
            totalSafeBunksAcrossAllSubjects = totalBunks,
            bestSubject = sortedByPct.firstOrNull(),
            lowestSubject = sortedByPct.lastOrNull()
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AnalyticsState(
            overallSummary = AttendanceCalculator.calculate(emptyList()),
            subjectSummaries = emptyList(),
            subjectReports = emptyList(),
            subjectsBelowTarget = emptyList(),
            subjectsNearTarget = emptyList(),
            totalSafeBunksAcrossAllSubjects = 0,
            bestSubject = null,
            lowestSubject = null
        )
    )

    fun exportDetailedCsv(
        context: Context,
        uri: Uri,
        subjectId: Long? = null,
        onResult: (Boolean) -> Unit
    ) {
        val prefs = userPreferences.value
        viewModelScope.launch {
            _isExportingCsv.value = true
            try {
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
            } finally {
                _isExportingCsv.value = false
            }
        }
    }
}
