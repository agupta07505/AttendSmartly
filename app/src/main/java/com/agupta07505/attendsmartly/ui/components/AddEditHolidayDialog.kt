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
import com.agupta07505.attendsmartly.data.local.entity.HolidayEntity
import com.agupta07505.attendsmartly.util.DateUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditHolidayDialog(
    initialHoliday: HolidayEntity? = null,
    defaultStartDateIso: String = DateUtils.todayIso(),
    onConfirm: (HolidayEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val initialStart = remember(initialHoliday, defaultStartDateIso) {
        DateUtils.normalizeDateIso(initialHoliday?.date ?: defaultStartDateIso)
    }
    val initialEnd = remember(initialHoliday, initialStart) {
        initialHoliday?.effectiveEndDate()?.let { DateUtils.normalizeDateIsoOrBlank(it) }
            ?.takeIf { it.isNotBlank() && it >= initialStart }
            ?: initialStart
    }

    var title by remember { mutableStateOf(initialHoliday?.title ?: "") }
    var startDateIso by remember { mutableStateOf(initialStart) }
    var endDateIso by remember { mutableStateOf(initialEnd) }
    var notes by remember { mutableStateOf(initialHoliday?.notes ?: "") }
    var activeDatePickerTarget by remember { mutableStateOf<String?>(null) } // "START" or "END"
    var showHolidayInfo by remember { mutableStateOf(false) }

    val startLocal = remember(startDateIso) { DateUtils.parseDateOrNull(startDateIso) }
    val endLocal = remember(endDateIso) { DateUtils.parseDateOrNull(endDateIso) }
    val isRangeValid = remember(startLocal, endLocal) {
        startLocal != null && endLocal != null && !endLocal.isBefore(startLocal)
    }
    val inclusiveDayCount = remember(startLocal, endLocal, isRangeValid) {
        if (!isRangeValid || startLocal == null || endLocal == null) 0L
        else ChronoUnit.DAYS.between(startLocal, endLocal) + 1L
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 460.dp)
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.BeachAccess,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (initialHoliday == null) "Add Holiday / Break" else "Edit Holiday / Break",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    CircleInfoButton(
                        expanded = showHolidayInfo,
                        onClick = { showHolidayInfo = !showHolidayInfo },
                        tint = MaterialTheme.colorScheme.secondary,
                        contentDescriptionText = "Holiday info"
                    )
                }

                ExpandableInfoCallout(
                    visible = showHolidayInfo,
                    text = "Start date, end date, and all dates in between count as a holiday. Class reminders and auto check-in pause, and classes on these dates are not counted as Present or Absent.",
                    accentColor = MaterialTheme.colorScheme.secondary
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Holiday Title *") },
                    placeholder = { Text("e.g., Diwali Break, Mid-Sem Break, Gazetted Holiday") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Celebration, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("holiday_title_input")
                )

                // Start Date & End Date selectors
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedCard(
                        onClick = { activeDatePickerTarget = "START" },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("holiday_start_date_picker")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Start Date",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CalendarToday,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = DateUtils.formatDateToHuman(startDateIso),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    OutlinedCard(
                        onClick = { activeDatePickerTarget = "END" },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("holiday_end_date_picker")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "End Date (Inclusive)",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Event,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = DateUtils.formatDateToHuman(endDateIso),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Quick duration presets relative to startDate
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Quick Length",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            0L to "Single Day",
                            1L to "2 Days",
                            2L to "3 Days",
                            6L to "1 Week"
                        ).forEach { (offsetDays, label) ->
                            val targetEnd = startLocal?.plusDays(offsetDays)?.format(DateUtils.isoDateFormatter)
                            val selected = targetEnd != null && targetEnd == endDateIso
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (targetEnd != null) {
                                        endDateIso = targetEnd
                                    }
                                },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }

                if (!isRangeValid) {
                    Text(
                        text = "End date must be on or after the start date.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (inclusiveDayCount == 1L) {
                                    "Covers 1 day: ${DateUtils.formatDateToHuman(startDateIso)}"
                                } else {
                                    "Covers $inclusiveDayCount days (inclusive): ${DateUtils.formatDateToHuman(startDateIso)} → ${DateUtils.formatDateToHuman(endDateIso)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    placeholder = { Text("Reason, exam break note, etc.") },
                    minLines = 2,
                    maxLines = 3,
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null)
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val normalizedStart = DateUtils.normalizeDateIso(startDateIso)
                            val normalizedEnd = DateUtils.normalizeDateIso(endDateIso)
                            val holiday = HolidayEntity(
                                id = initialHoliday?.id ?: 0,
                                date = normalizedStart,
                                title = title.trim(),
                                notes = notes.trim(),
                                endDate = if (normalizedEnd == normalizedStart) "" else normalizedEnd
                            )
                            onConfirm(holiday)
                        },
                        enabled = title.isNotBlank() && isRangeValid,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_holiday_btn")
                    ) {
                        Text(if (initialHoliday == null) "Save Holiday" else "Update Holiday")
                    }
                }
            }
        }
    }

    activeDatePickerTarget?.let { target ->
        val currentIso = if (target == "START") startDateIso else endDateIso
        val initialLocalDate = remember(currentIso) {
            DateUtils.parseDateOrNull(currentIso) ?: LocalDate.now()
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialLocalDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { activeDatePickerTarget = null },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val pickedIso = Instant.ofEpochMilli(millis)
                            .atZone(ZoneId.of("UTC"))
                            .toLocalDate()
                            .format(DateUtils.isoDateFormatter)
                        if (target == "START") {
                            startDateIso = pickedIso
                            if (endDateIso < pickedIso) {
                                endDateIso = pickedIso
                            }
                        } else {
                            endDateIso = pickedIso
                        }
                    }
                    activeDatePickerTarget = null
                }) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { activeDatePickerTarget = null }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
