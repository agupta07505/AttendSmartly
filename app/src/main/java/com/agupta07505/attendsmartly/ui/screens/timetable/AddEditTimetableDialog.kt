/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.timetable

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.data.local.entity.TimetableEntryEntity
import com.agupta07505.attendsmartly.domain.calculator.AttendanceCalculator
import com.agupta07505.attendsmartly.domain.calculator.AutoAttendanceWindowHelper
import com.agupta07505.attendsmartly.domain.calculator.AutoAttendanceWindowMode
import com.agupta07505.attendsmartly.util.DateUtils
import com.agupta07505.attendsmartly.util.LocationHelper
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditTimetableDialog(
    initialEntry: TimetableEntryEntity? = null,
    subjects: List<SubjectEntity>,
    defaultDayOfWeek: Int = 1,
    onSave: (entry: TimetableEntryEntity, preservePastHistory: Boolean, effectiveDate: String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedSubject by remember {
        mutableStateOf(subjects.find { it.id == initialEntry?.subjectId } ?: subjects.firstOrNull())
    }
    var dayOfWeek by remember { mutableIntStateOf(initialEntry?.dayOfWeek ?: defaultDayOfWeek) }
    var startTime by remember { mutableStateOf(initialEntry?.startTime ?: "10:00") }
    var endTime by remember { mutableStateOf(initialEntry?.endTime ?: "12:00") }
    var roomOverride by remember { mutableStateOf(initialEntry?.roomOverride ?: "") }
    var teacherOverride by remember { mutableStateOf(initialEntry?.teacherOverride ?: "") }

    var latitudeOverride by remember { mutableStateOf(initialEntry?.latitude) }
    var longitudeOverride by remember { mutableStateOf(initialEntry?.longitude) }
    var radiusOverride by remember { mutableIntStateOf(initialEntry?.locationRadiusMeters ?: 50) }
    var isFetchingLocation by remember { mutableStateOf(false) }

    var autoMarkWindowStart by remember { mutableStateOf(initialEntry?.autoMarkWindowStart ?: "") }
    var autoMarkWindowEnd by remember { mutableStateOf(initialEntry?.autoMarkWindowEnd ?: "") }
    var autoMarkRequiredMins by remember { mutableStateOf(initialEntry?.autoMarkRequiredMinutes) }
    var windowMode by remember {
        mutableStateOf(
            AutoAttendanceWindowHelper.detectPresetMode(
                classStart = initialEntry?.startTime ?: "10:00",
                classEnd = initialEntry?.endTime ?: "12:00",
                windowStart = initialEntry?.autoMarkWindowStart,
                windowEnd = initialEntry?.autoMarkWindowEnd,
                requiredMinutes = initialEntry?.autoMarkRequiredMinutes ?: 5
            )
        )
    }
    var activeTimePickerTarget by remember { mutableStateOf<String?>(null) } // "WIN_START" or "WIN_END"

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val fineGranted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fineGranted || coarseGranted) {
            isFetchingLocation = true
            coroutineScope.launch {
                val loc = LocationHelper.getCurrentLocation(context)
                if (loc != null) {
                    latitudeOverride = loc.latitude
                    longitudeOverride = loc.longitude
                }
                isFetchingLocation = false
            }
        }
    }

    var effectiveStartDate by remember { mutableStateOf(DateUtils.todayIso()) }
    var preservePastHistory by remember { mutableStateOf(true) }
    var showDatePicker by remember { mutableStateOf(false) }

    var unitCount by remember(startTime, endTime, selectedSubject) {
        val calculatedDuration = DateUtils.calculateDurationMinutes(startTime, endTime)
        val unitMins = selectedSubject?.attendanceUnitMinutes ?: 60
        mutableIntStateOf(
            initialEntry?.attendanceUnitCount ?: AttendanceCalculator.calculateAttendanceUnits(calculatedDuration, unitMins)
        )
    }

    var reminderMinutes by remember {
        mutableIntStateOf(initialEntry?.reminderMinutes ?: selectedSubject?.defaultReminderMinutes ?: 10)
    }

    var showSubjectDropdown by remember { mutableStateOf(false) }

    val daysList = listOf(
        1 to "Monday",
        2 to "Tuesday",
        3 to "Wednesday",
        4 to "Thursday",
        5 to "Friday",
        6 to "Saturday",
        7 to "Sunday"
    )

    val subjectColor = selectedSubject?.let { Color(it.colorValue.toInt()) } ?: MaterialTheme.colorScheme.primary

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
                .padding(vertical = 12.dp)
                .systemBarsPadding(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Icon(
                                Icons.Default.CalendarToday,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(24.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Column {
                            Text(
                                text = if (initialEntry == null) "Add Class to Timetable" else "Edit Timetable Entry",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Configure subject, day, time, and units",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                // Scrollable Form Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Subject Dropdown
                    ExposedDropdownMenuBox(
                        expanded = showSubjectDropdown,
                        onExpandedChange = { showSubjectDropdown = it }
                    ) {
                        OutlinedTextField(
                            value = selectedSubject?.name ?: "Select Subject",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Subject*") },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(subjectColor)
                                )
                            },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showSubjectDropdown) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                                .fillMaxWidth()
                                .testTag("timetable_subject_dropdown")
                        )

                        ExposedDropdownMenu(
                            expanded = showSubjectDropdown,
                            onDismissRequest = { showSubjectDropdown = false }
                        ) {
                            subjects.forEach { subject ->
                                DropdownMenuItem(
                                    text = { Text("${subject.name} (${subject.type})") },
                                    onClick = {
                                        selectedSubject = subject
                                        showSubjectDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    // Day of Week
                    Text(
                        text = "Day of Week",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        daysList.forEach { (dInt, dName) ->
                            FilterChip(
                                selected = dayOfWeek == dInt,
                                onClick = { dayOfWeek = dInt },
                                label = {
                                    Text(
                                        text = dName.take(3),
                                        maxLines = 1,
                                        softWrap = false,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                    }

                    // Start & End Time
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = startTime,
                            onValueChange = { startTime = it },
                            label = { Text("Start Time (HH:mm)") },
                            leadingIcon = { Icon(Icons.Default.Schedule, null) },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("input_start_time")
                        )

                        OutlinedTextField(
                            value = endTime,
                            onValueChange = { endTime = it },
                            label = { Text("End Time (HH:mm)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("input_end_time")
                        )
                    }

                    // Effective Start Date
                    OutlinedTextField(
                        value = DateUtils.formatDateToHuman(effectiveStartDate),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Effective From Date") },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, null) },
                        trailingIcon = {
                            IconButton(onClick = { showDatePicker = true }) {
                                Icon(Icons.Default.CalendarMonth, contentDescription = "Pick Date")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDatePicker = true }
                            .testTag("input_effective_date")
                    )

                    // Preservation of Past History Notice (When editing an existing timetable entry)
                    if (initialEntry != null) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Keep past schedule history intact",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = preservePastHistory,
                                        onCheckedChange = { preservePastHistory = it }
                                    )
                                }
                                Text(
                                    text = if (preservePastHistory)
                                        "Past attendance records remain on their original dates & times. Changes apply from ${DateUtils.formatDateToHuman(effectiveStartDate)}."
                                    else
                                        "Overrides timetable directly across all dates.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }

                    // Attendance Units count override
                    OutlinedTextField(
                        value = unitCount.toString(),
                        onValueChange = { unitCount = it.toIntOrNull() ?: 1 },
                        label = { Text("Attendance Units Count") },
                        supportingText = {
                            val duration = DateUtils.calculateDurationMinutes(startTime, endTime)
                            val ruleMins = selectedSubject?.attendanceUnitMinutes ?: 60
                            Text("Class duration: ${duration}m • Rule: ${ruleMins}m = 1 unit")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Room Override
                    OutlinedTextField(
                        value = roomOverride,
                        onValueChange = { roomOverride = it },
                        label = { Text("Room / Location (Optional)") },
                        placeholder = { Text(selectedSubject?.room ?: "LH-101") },
                        leadingIcon = { Icon(Icons.Default.LocationOn, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Teacher Override
                    OutlinedTextField(
                        value = teacherOverride,
                        onValueChange = { teacherOverride = it },
                        label = { Text("Teacher Name (Optional)") },
                        placeholder = { Text(selectedSubject?.teacherName ?: "") },
                        leadingIcon = { Icon(Icons.Default.Person, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Classroom GPS Location Override
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Classroom Location Override (Optional)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (latitudeOverride != null && longitudeOverride != null) {
                                "Using custom location for this specific timetable slot."
                            } else if (selectedSubject?.latitude != null && selectedSubject?.longitude != null) {
                                "Inheriting subject location: ${LocationHelper.formatCoordinates(selectedSubject!!.latitude!!, selectedSubject!!.longitude!!)} (${selectedSubject!!.locationRadiusMeters}m)"
                            } else {
                                "No classroom location set on subject or timetable entry."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = if (latitudeOverride != null && longitudeOverride != null) Icons.Default.LocationOn else Icons.Default.LocationOff,
                                            contentDescription = null,
                                            tint = if (latitudeOverride != null && longitudeOverride != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Column {
                                            Text(
                                                text = if (latitudeOverride != null && longitudeOverride != null) {
                                                    LocationHelper.formatCoordinates(latitudeOverride!!, longitudeOverride!!)
                                                } else {
                                                    "No override location"
                                                },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (latitudeOverride != null && longitudeOverride != null) {
                                                Text(
                                                    text = "Override range: $radiusOverride meters radius",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }

                                    if (latitudeOverride != null && longitudeOverride != null) {
                                        IconButton(
                                            onClick = {
                                                latitudeOverride = null
                                                longitudeOverride = null
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Clear Override",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        if (LocationHelper.hasLocationPermission(context)) {
                                            isFetchingLocation = true
                                            coroutineScope.launch {
                                                val loc = LocationHelper.getCurrentLocation(context)
                                                if (loc != null) {
                                                    latitudeOverride = loc.latitude
                                                    longitudeOverride = loc.longitude
                                                }
                                                isFetchingLocation = false
                                            }
                                        } else {
                                            locationPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                )
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (isFetchingLocation) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Detecting...")
                                    } else {
                                        Icon(Icons.Default.MyLocation, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (latitudeOverride == null) "Set Slot GPS Location" else "Update Location")
                                    }
                                }
                            }
                        }
                    }

                    // Auto-Attendance Check Window (Specific Mid-Class / Custom Time Window)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val hasAnyLocation = (latitudeOverride != null && longitudeOverride != null) ||
                            (selectedSubject?.latitude != null && selectedSubject?.longitude != null)

                        Text(
                            text = "Auto-Attendance Check Window",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (hasAnyLocation) {
                                "Choose when location is verified (e.g. 10 min mid-class). Location stays off outside this window to save battery."
                            } else {
                                "Optional timing rule used when classroom GPS is configured on this slot or subject."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AutoAttendanceWindowMode.entries.forEach { mode ->
                                        val isSelected = windowMode == mode
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                windowMode = mode
                                                when (mode) {
                                                    AutoAttendanceWindowMode.FULL_CLASS -> {
                                                        autoMarkWindowStart = ""
                                                        autoMarkWindowEnd = ""
                                                    }
                                                    AutoAttendanceWindowMode.CUSTOM -> {
                                                        if (autoMarkWindowStart.isBlank() || autoMarkWindowEnd.isBlank()) {
                                                            val preset = AutoAttendanceWindowHelper.computePresetWindow(
                                                                startTime,
                                                                endTime,
                                                                AutoAttendanceWindowMode.MID_CLASS,
                                                                autoMarkRequiredMins ?: 10
                                                            )
                                                            autoMarkWindowStart = preset.first ?: startTime
                                                            autoMarkWindowEnd = preset.second ?: endTime
                                                        }
                                                    }
                                                    else -> {
                                                        val dur = autoMarkRequiredMins ?: 10
                                                        if (autoMarkRequiredMins == null) autoMarkRequiredMins = dur
                                                        val preset = AutoAttendanceWindowHelper.computePresetWindow(startTime, endTime, mode, dur)
                                                        autoMarkWindowStart = preset.first ?: ""
                                                        autoMarkWindowEnd = preset.second ?: ""
                                                    }
                                                }
                                            },
                                            label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) }
                                        )
                                    }
                                }

                                if (windowMode != AutoAttendanceWindowMode.FULL_CLASS) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = autoMarkWindowStart,
                                            onValueChange = {
                                                autoMarkWindowStart = it
                                                windowMode = AutoAttendanceWindowMode.CUSTOM
                                            },
                                            label = { Text("Check From") },
                                            placeholder = { Text("10:00") },
                                            trailingIcon = {
                                                IconButton(onClick = { activeTimePickerTarget = "WIN_START" }) {
                                                    Icon(Icons.Default.Schedule, contentDescription = "Pick start time")
                                                }
                                            },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f).testTag("input_window_start")
                                        )
                                        OutlinedTextField(
                                            value = autoMarkWindowEnd,
                                            onValueChange = {
                                                autoMarkWindowEnd = it
                                                windowMode = AutoAttendanceWindowMode.CUSTOM
                                            },
                                            label = { Text("Check Until") },
                                            placeholder = { Text("10:10") },
                                            trailingIcon = {
                                                IconButton(onClick = { activeTimePickerTarget = "WIN_END" }) {
                                                    Icon(Icons.Default.Schedule, contentDescription = "Pick end time")
                                                }
                                            },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f).testTag("input_window_end")
                                        )
                                    }
                                }

                                Text(
                                    text = "Required Stay Duration:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = autoMarkRequiredMins == null,
                                        onClick = {
                                            autoMarkRequiredMins = null
                                            if (windowMode != AutoAttendanceWindowMode.FULL_CLASS && windowMode != AutoAttendanceWindowMode.CUSTOM) {
                                                val preset = AutoAttendanceWindowHelper.computePresetWindow(startTime, endTime, windowMode, 10)
                                                autoMarkWindowStart = preset.first ?: ""
                                                autoMarkWindowEnd = preset.second ?: ""
                                            }
                                        },
                                        label = { Text("Default") }
                                    )
                                    listOf(5, 10, 15, 20).forEach { mins ->
                                        val isSelected = autoMarkRequiredMins == mins
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                autoMarkRequiredMins = mins
                                                if (windowMode != AutoAttendanceWindowMode.FULL_CLASS && windowMode != AutoAttendanceWindowMode.CUSTOM) {
                                                    val preset = AutoAttendanceWindowHelper.computePresetWindow(startTime, endTime, windowMode, mins)
                                                    autoMarkWindowStart = preset.first ?: ""
                                                    autoMarkWindowEnd = preset.second ?: ""
                                                }
                                            },
                                            label = { Text("${mins}m") }
                                        )
                                    }
                                    if (windowMode == AutoAttendanceWindowMode.CUSTOM &&
                                        autoMarkWindowStart.isNotBlank() &&
                                        autoMarkWindowEnd.isNotBlank()
                                    ) {
                                        val customSpan = DateUtils.calculateDurationMinutes(autoMarkWindowStart, autoMarkWindowEnd)
                                        if (customSpan in 1..240) {
                                            FilterChip(
                                                selected = autoMarkRequiredMins == customSpan,
                                                onClick = { autoMarkRequiredMins = customSpan },
                                                label = { Text("Full (${customSpan}m)") }
                                            )
                                        }
                                    }
                                }

                                val previewEntry = TimetableEntryEntity(
                                    subjectId = selectedSubject?.id ?: 0L,
                                    dayOfWeek = dayOfWeek,
                                    startTime = DateUtils.normalizeTime24(startTime, "10:00"),
                                    endTime = DateUtils.normalizeTime24(endTime, "12:00"),
                                    autoMarkWindowStart = if (windowMode == AutoAttendanceWindowMode.FULL_CLASS) null else autoMarkWindowStart.ifBlank { null },
                                    autoMarkWindowEnd = if (windowMode == AutoAttendanceWindowMode.FULL_CLASS) null else autoMarkWindowEnd.ifBlank { null },
                                    autoMarkRequiredMinutes = autoMarkRequiredMins
                                )
                                val previewWindow = AutoAttendanceWindowHelper.resolveCheckWindow(previewEntry, 5)
                                val hasCustomError = windowMode != AutoAttendanceWindowMode.FULL_CLASS &&
                                    (previewWindow == null || !previewWindow.hasCustomWindow)

                                if (hasCustomError) {
                                    Text(
                                        text = "Window must be valid HH:mm and fall inside class hours ($startTime – $endTime).",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else if (previewWindow != null) {
                                    val stayLabel = autoMarkRequiredMins?.let { "${previewWindow.requiredMinutes} min" } ?: "global dwell setting"
                                    Text(
                                        text = "Checks ${DateUtils.formatTime(previewWindow.windowStart)} – ${DateUtils.formatTime(previewWindow.windowEnd)} • Required stay: $stayLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                // Bottom Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val sub = selectedSubject ?: return@Button
                            val cleanStart = DateUtils.normalizeTime24(startTime, startTime.trim())
                            val cleanEnd = DateUtils.normalizeTime24(endTime, endTime.trim())
                            val rawWinStart = if (windowMode == AutoAttendanceWindowMode.FULL_CLASS) null else DateUtils.normalizeTime24(autoMarkWindowStart, "").ifBlank { null }
                            val rawWinEnd = if (windowMode == AutoAttendanceWindowMode.FULL_CLASS) null else DateUtils.normalizeTime24(autoMarkWindowEnd, "").ifBlank { null }
                            val tempEntry = (initialEntry ?: TimetableEntryEntity(
                                subjectId = sub.id,
                                dayOfWeek = dayOfWeek,
                                startTime = cleanStart,
                                endTime = cleanEnd,
                                startDate = effectiveStartDate
                            )).copy(
                                subjectId = sub.id,
                                dayOfWeek = dayOfWeek,
                                startTime = cleanStart,
                                endTime = cleanEnd,
                                roomOverride = roomOverride.trim(),
                                teacherOverride = teacherOverride.trim(),
                                attendanceUnitCount = unitCount,
                                reminderMinutes = reminderMinutes,
                                startDate = effectiveStartDate,
                                latitude = latitudeOverride,
                                longitude = longitudeOverride,
                                locationRadiusMeters = radiusOverride,
                                autoMarkWindowStart = rawWinStart,
                                autoMarkWindowEnd = rawWinEnd,
                                autoMarkRequiredMinutes = autoMarkRequiredMins,
                                updatedAt = System.currentTimeMillis()
                            )
                            val resolved = AutoAttendanceWindowHelper.resolveCheckWindow(tempEntry, 5)
                            val entry = tempEntry.copy(
                                autoMarkWindowStart = if (resolved?.hasCustomWindow == true) resolved.windowStart else null,
                                autoMarkWindowEnd = if (resolved?.hasCustomWindow == true) resolved.windowEnd else null
                            )
                            onSave(entry, preservePastHistory, effectiveStartDate)
                        },
                        enabled = selectedSubject != null && startTime.isNotBlank() && endTime.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_timetable_btn")
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val initialLocalDate = try {
            LocalDate.parse(effectiveStartDate, DateUtils.isoDateFormatter)
        } catch (e: Exception) {
            LocalDate.now()
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialLocalDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        effectiveStartDate = picked.format(DateUtils.isoDateFormatter)
                    }
                    showDatePicker = false
                }) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    activeTimePickerTarget?.let { target ->
        val currentText = if (target == "WIN_START") autoMarkWindowStart else autoMarkWindowEnd
        val parsed = DateUtils.parseTimeOrNull(currentText)
            ?: DateUtils.parseTimeOrNull(startTime)
            ?: java.time.LocalTime.of(10, 0)
        val timePickerState = rememberTimePickerState(
            initialHour = parsed.hour,
            initialMinute = parsed.minute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { activeTimePickerTarget = null },
            title = {
                Text(
                    text = if (target == "WIN_START") "Check Window Start" else "Check Window End",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val formatted = String.format(
                            java.util.Locale.US,
                            "%02d:%02d",
                            timePickerState.hour,
                            timePickerState.minute
                        )
                        windowMode = AutoAttendanceWindowMode.CUSTOM
                        if (target == "WIN_START") {
                            autoMarkWindowStart = formatted
                        } else {
                            autoMarkWindowEnd = formatted
                        }
                        activeTimePickerTarget = null
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { activeTimePickerTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
