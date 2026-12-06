/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agupta07505.attendsmartly.data.local.entity.EventEntity
import com.agupta07505.attendsmartly.domain.calculator.EventOverlapHelper
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.domain.model.ClassScheduleItem
import com.agupta07505.attendsmartly.ui.theme.StatusEventAttended
import com.agupta07505.attendsmartly.util.DateUtils
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditEventDialog(
    initialEvent: EventEntity? = null,
    currentDateIso: String = DateUtils.todayIso(),
    defaultStartTime: String = "09:00",
    defaultEndTime: String = "17:00",
    loadClassesForDate: suspend (String) -> List<ClassScheduleItem>,
    onConfirm: (event: EventEntity, overrideExistingMarks: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initialEvent?.title ?: "") }
    var dateIso by remember { mutableStateOf(initialEvent?.date ?: currentDateIso) }
    var startTime by remember { mutableStateOf(initialEvent?.startTime ?: defaultStartTime) }
    var endTime by remember { mutableStateOf(initialEvent?.endTime ?: defaultEndTime) }
    var location by remember { mutableStateOf(initialEvent?.location ?: "") }
    var organizer by remember { mutableStateOf(initialEvent?.organizer ?: "") }
    var notes by remember { mutableStateOf(initialEvent?.notes ?: "") }
    var overrideExistingMarks by remember { mutableStateOf(false) }

    var showDatePicker by remember { mutableStateOf(false) }
    var activeTimePickerTarget by remember { mutableStateOf<String?>(null) } // "START" or "END"
    var showEventInfo by remember { mutableStateOf(false) }

    var classesOnDate by remember { mutableStateOf<List<ClassScheduleItem>>(emptyList()) }
    LaunchedEffect(dateIso) {
        classesOnDate = try {
            loadClassesForDate(dateIso)
        } catch (_: Exception) {
            emptyList()
        }
    }

    val isTimeValid = remember(startTime, endTime) {
        EventOverlapHelper.isValidEventWindow(startTime, endTime)
    }

    val overlappingClasses = remember(classesOnDate, startTime, endTime, isTimeValid) {
        if (!isTimeValid) emptyList()
        else classesOnDate.filter { item ->
            item.session?.rescheduledToDate == null &&
                EventOverlapHelper.doIntervalsOverlap(
                    classStart = item.timetableEntry.startTime,
                    classEnd = item.timetableEntry.endTime,
                    eventStart = startTime,
                    eventEnd = endTime
                )
        }
    }

    val classesWithExistingUserMarks = remember(overlappingClasses) {
        overlappingClasses.filter { item ->
            item.units.any {
                it.status != AttendanceStatus.UNMARKED.name &&
                    it.status != AttendanceStatus.EVENT_ATTENDED.name
            }
        }
    }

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
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = StatusEventAttended.copy(alpha = 0.15f)
                        ) {
                            Icon(
                                Icons.Default.EmojiEvents,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(24.dp),
                                tint = StatusEventAttended
                            )
                        }
                        Column {
                            Text(
                                text = if (initialEvent == null) "Log Attended Event" else "Edit Event Details",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CircleInfoButton(
                            expanded = showEventInfo,
                            onClick = { showEventInfo = !showEventInfo },
                            tint = StatusEventAttended,
                            contentDescriptionText = "Event details info"
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                }

                ExpandableInfoCallout(
                    visible = showEventInfo,
                    text = "Classes overlapping this event window are marked Event Attended and excluded from Present or Absent counts unless you explicitly mark them Present or Absent.",
                    accentColor = StatusEventAttended
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Event Title
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Event Name / Title*") },
                        placeholder = { Text("e.g. Tech Fest, Hackathon, NSS Camp") },
                        leadingIcon = { Icon(Icons.Default.EmojiEvents, null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("event_title_input")
                    )

                    // Date Picker Field
                    OutlinedTextField(
                        value = DateUtils.formatDateToHuman(dateIso),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Event Date*") },
                        leadingIcon = { Icon(Icons.Default.Event, null) },
                        trailingIcon = {
                            IconButton(onClick = { showDatePicker = true }) {
                                Icon(Icons.Default.CalendarMonth, contentDescription = "Pick Event Date")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDatePicker = true }
                            .testTag("event_date_input")
                    )

                    // Time Presets
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Event Time Window",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                Triple("Full Day", "00:00", "23:59"),
                                Triple("Morning", "09:00", "13:00"),
                                Triple("Afternoon", "13:00", "17:00")
                            ).forEach { (label, s, e) ->
                                val selected = DateUtils.normalizeTime24(startTime, "") == s &&
                                    DateUtils.normalizeTime24(endTime, "") == e
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        startTime = s
                                        endTime = e
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = startTime,
                                onValueChange = { startTime = it },
                                label = { Text("Start (HH:mm)") },
                                trailingIcon = {
                                    IconButton(onClick = { activeTimePickerTarget = "START" }) {
                                        Icon(Icons.Default.Schedule, contentDescription = "Pick Start Time")
                                    }
                                },
                                isError = !isTimeValid,
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("event_start_time_input")
                            )

                            OutlinedTextField(
                                value = endTime,
                                onValueChange = { endTime = it },
                                label = { Text("End (HH:mm)") },
                                trailingIcon = {
                                    IconButton(onClick = { activeTimePickerTarget = "END" }) {
                                        Icon(Icons.Default.Schedule, contentDescription = "Pick End Time")
                                    }
                                },
                                isError = !isTimeValid,
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("event_end_time_input")
                            )
                        }

                        if (!isTimeValid) {
                            Text(
                                text = "Please enter valid HH:mm times with End Time after Start Time.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    // Event Details Section
                    Text(
                        text = "Event Details (Optional)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Venue / Location") },
                        placeholder = { Text("e.g. Main Auditorium, Block B") },
                        leadingIcon = { Icon(Icons.Default.LocationOn, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = organizer,
                        onValueChange = { organizer = it },
                        label = { Text("Organizer / Department") },
                        placeholder = { Text("e.g. CSE Dept, IEEE Student Branch") },
                        leadingIcon = { Icon(Icons.Default.Group, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Description / Notes") },
                        placeholder = { Text("Event role, OD approval notes, certificate details...") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, null) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Live Overlapping Classes Preview Card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StatusEventAttended.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, StatusEventAttended.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.EventAvailable,
                                    contentDescription = null,
                                    tint = StatusEventAttended,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (overlappingClasses.isEmpty()) {
                                        "No Overlapping Classes Found"
                                    } else {
                                        "${overlappingClasses.size} Class${if (overlappingClasses.size == 1) "" else "es"} Will Be Marked Event Attended"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (overlappingClasses.isEmpty()) {
                                Text(
                                    text = "No scheduled classes overlap this date & time window. Your event details will still be saved.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                overlappingClasses.forEach { item ->
                                    val markedStatuses = item.units
                                        .filter { it.status != AttendanceStatus.UNMARKED.name }
                                        .mapNotNull {
                                            try {
                                                AttendanceStatus.valueOf(it.status).displayLabel
                                            } catch (_: Exception) {
                                                null
                                            }
                                        }
                                        .distinct()

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "• ${item.subject.name}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = buildString {
                                                append("${DateUtils.formatTime(item.timetableEntry.startTime)}–${DateUtils.formatTime(item.timetableEntry.endTime)}")
                                                if (markedStatuses.isNotEmpty()) {
                                                    append(" (${markedStatuses.joinToString("/")})")
                                                }
                                            },
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (classesWithExistingUserMarks.isNotEmpty()) {
                                    HorizontalDivider(color = StatusEventAttended.copy(alpha = 0.2f))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = "Overwrite already-marked classes",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "${classesWithExistingUserMarks.size} class(es) already marked Present/Absent — enable to change them to Event Attended.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = overrideExistingMarks,
                                            onCheckedChange = { overrideExistingMarks = it }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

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
                            val cleanStart = DateUtils.normalizeTime24(startTime, "09:00")
                            val cleanEnd = DateUtils.normalizeTime24(endTime, "17:00")
                            val event = (initialEvent ?: EventEntity(
                                date = dateIso,
                                title = title.trim(),
                                startTime = cleanStart,
                                endTime = cleanEnd
                            )).copy(
                                date = dateIso,
                                title = title.trim(),
                                startTime = cleanStart,
                                endTime = cleanEnd,
                                location = location.trim(),
                                organizer = organizer.trim(),
                                notes = notes.trim()
                            )
                            onConfirm(event, overrideExistingMarks)
                        },
                        enabled = title.isNotBlank() && isTimeValid,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StatusEventAttended
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_event_btn")
                    ) {
                        Text(if (initialEvent == null) "Save & Mark Classes" else "Update Event")
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val initialLocalDate = remember(dateIso) {
            DateUtils.parseDateOrNull(dateIso) ?: LocalDate.now()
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
                        dateIso = picked.format(DateUtils.isoDateFormatter)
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
        val currentText = if (target == "START") startTime else endTime
        val parsed = DateUtils.parseTimeOrNull(currentText) ?: LocalTime.of(9, 0)
        val timePickerState = rememberTimePickerState(
            initialHour = parsed.hour,
            initialMinute = parsed.minute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { activeTimePickerTarget = null },
            title = {
                Text(
                    text = if (target == "START") "Event Start Time" else "Event End Time",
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
                            Locale.US,
                            "%02d:%02d",
                            timePickerState.hour,
                            timePickerState.minute
                        )
                        if (target == "START") {
                            startTime = formatted
                        } else {
                            endTime = formatted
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
