/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agupta07505.attendsmartly.data.local.entity.HolidayEntity
import com.agupta07505.attendsmartly.data.preferences.UserPreferences
import com.agupta07505.attendsmartly.data.preferences.UserPreferencesRepository
import com.agupta07505.attendsmartly.data.repository.AttendSmartlyRepository
import com.agupta07505.attendsmartly.util.DemoDataGenerator
import com.agupta07505.attendsmartly.util.ExportImportUtils
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repository: AttendSmartlyRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val userPreferences: StateFlow<UserPreferences> = preferencesRepository.userPreferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val allHolidays: StateFlow<List<HolidayEntity>> = repository.allHolidays
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun updateNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateNotificationsEnabled(enabled)
        }
    }

    fun updateNotificationSound(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateNotificationSound(enabled)
        }
    }

    fun updateNotificationVibrate(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateNotificationVibrate(enabled)
        }
    }

    fun updateDefaultTargetAttendance(target: Double) {
        viewModelScope.launch {
            preferencesRepository.updateDefaultTargetAttendance(target)
        }
    }

    fun updateDefaultReminderMinutes(minutes: Int) {
        viewModelScope.launch {
            preferencesRepository.updateDefaultReminderMinutes(minutes)
        }
    }

    fun updateAutoAttendanceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAutoAttendanceEnabled(enabled)
        }
    }

    fun updateAutoAttendanceDwellMinutes(minutes: Int) {
        viewModelScope.launch {
            preferencesRepository.updateAutoAttendanceDwellMinutes(minutes)
        }
    }

    fun updateAutoAttendanceRadiusMeters(radius: Int) {
        viewModelScope.launch {
            preferencesRepository.updateAutoAttendanceRadiusMeters(radius)
        }
    }

    fun updateAutoAttendanceCheckTiming(timing: String) {
        viewModelScope.launch {
            preferencesRepository.updateAutoAttendanceCheckTiming(timing)
        }
    }

    fun updateAutoAttendanceBatteryMode(mode: String) {
        viewModelScope.launch {
            preferencesRepository.updateAutoAttendanceBatteryMode(mode)
        }
    }

    fun updateTrackBySemester(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateTrackBySemester(enabled)
        }
    }

    fun updateSemesterDates(startDate: String, endDate: String) {
        viewModelScope.launch {
            preferencesRepository.updateSemesterDates(startDate, endDate)
        }
    }

    fun updateThemeMode(mode: String) {
        viewModelScope.launch {
            preferencesRepository.updateThemeMode(mode)
        }
    }

    fun updateDynamicColors(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateDynamicColors(enabled)
        }
    }

    fun updateThemeColorStyle(style: String) {
        viewModelScope.launch {
            preferencesRepository.updateThemeColorStyle(style)
        }
    }

    fun updateCustomThemeColor(hex: String) {
        viewModelScope.launch {
            preferencesRepository.updateCustomThemeColor(hex)
        }
    }

    fun updateGeminiApiKey(apiKey: String) {
        viewModelScope.launch {
            preferencesRepository.updateGeminiApiKey(apiKey)
        }
    }

    private val _isBackupBusy = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isBackupBusy: StateFlow<Boolean> = _isBackupBusy.asStateFlow()

    fun exportBackup(context: Context, uri: Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            _isBackupBusy.value = true
            try {
                val success = ExportImportUtils.exportDataToJson(context, repository, uri)
                onResult(success)
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun importBackup(context: Context, uri: Uri, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isBackupBusy.value = true
            try {
                val (success, message) = ExportImportUtils.importDataFromJson(context, repository, uri)
                onResult(success, message)
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun exportCsv(context: Context, uri: Uri, onResult: (Boolean) -> Unit) {
        val prefs = userPreferences.value
        viewModelScope.launch {
            _isBackupBusy.value = true
            try {
                val success = ExportImportUtils.exportDetailedAttendanceCsv(
                    context = context,
                    repository = repository,
                    uri = uri,
                    trackBySemester = prefs.trackBySemester,
                    semesterStartDate = prefs.semesterStartDate,
                    semesterEndDate = prefs.semesterEndDate
                )
                onResult(success)
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun loadDemoData(onComplete: () -> Unit) {
        viewModelScope.launch {
            DemoDataGenerator.generateDemoData(repository)
            onComplete()
        }
    }

    fun clearAllData(onComplete: () -> Unit) {
        viewModelScope.launch {
            repository.clearAllData()
            onComplete()
        }
    }

    fun saveHoliday(holiday: HolidayEntity, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveHoliday(holiday)
            onComplete()
        }
    }

    fun deleteHoliday(id: Long, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteHoliday(id)
            onComplete()
        }
    }

    private val _isCheckingUpdate = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    fun checkForUpdates(currentVersion: String, onResult: (Result<com.agupta07505.attendsmartly.util.GitHubReleaseInfo?>) -> Unit) {
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            try {
                val result = com.agupta07505.attendsmartly.util.GitHubUpdateChecker.checkForUpdates(currentVersion)
                onResult(result)
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }
}

