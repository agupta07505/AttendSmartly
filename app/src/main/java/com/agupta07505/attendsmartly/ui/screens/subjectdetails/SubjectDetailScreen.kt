/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.subjectdetails

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.domain.model.SessionWithUnits
import com.agupta07505.attendsmartly.ui.components.AttendanceDonutChart
import com.agupta07505.attendsmartly.ui.components.EditUnitBottomSheet
import com.agupta07505.attendsmartly.ui.components.UnitBadgeChip
import com.agupta07505.attendsmartly.ui.theme.StatusAbsent
import com.agupta07505.attendsmartly.ui.theme.StatusCancelled
import com.agupta07505.attendsmartly.ui.theme.StatusEventAttended
import com.agupta07505.attendsmartly.ui.theme.StatusPresent
import com.agupta07505.attendsmartly.ui.theme.StatusUnmarked
import com.agupta07505.attendsmartly.util.DateUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectDetailScreen(
    viewModel: SubjectDetailViewModel,
    onNavigateBack: () -> Unit
) {
    val subject by viewModel.subject.collectAsState()
    val summary by viewModel.summary.collectAsState()
    val filteredRows by viewModel.filteredDetailedRows.collectAsState()
    val statusFilter by viewModel.statusFilter.collectAsState()

    val context = LocalContext.current
    var activeEditingSession by remember { mutableStateOf<SessionWithUnits?>(null) }
    var showMarkPastDialog by remember { mutableStateOf(false) }
    var pastClassesInput by remember { mutableStateOf("") }
    var isProcessingPast by remember { mutableStateOf(false) }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        uri?.let {
            viewModel.exportSubjectReportCsv(context, it) { success ->
                val msg = if (success) "Subject CSV report saved" else "Failed to export subject CSV"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun launchSubjectCsvExport() {
        val safeName = (subject?.name ?: "Subject")
            .replace(Regex("[^A-Za-z0-9_-]+"), "_")
            .trim('_')
            .ifBlank { "Subject" }
        exportCsvLauncher.launch("AttendSmartly_${safeName}_${DateUtils.todayIso()}.csv")
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        topBar = {
            TopAppBar(
                title = { Text(subject?.name ?: "Subject Details", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { launchSubjectCsvExport() }) {
                        Icon(
                            imageVector = Icons.Default.FileDownload,
                            contentDescription = "Export Subject CSV",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { showMarkPastDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.EventAvailable,
                            contentDescription = "Mark Past Attendance",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        if (subject == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            val sub = subject!!
            val subjectColor = Color(sub.colorValue.toInt())

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = navBarBottom + 16.dp)
            ) {
                // Header Stats Card with Donut Chart
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("subject_detail_stats_card"),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AttendanceDonutChart(
                                    presentUnits = summary.presentUnits,
                                    absentUnits = summary.absentUnits,
                                    cancelledUnits = summary.cancelledUnits,
                                    bunkedUnits = summary.bunkedUnits,
                                    eventAttendedUnits = summary.eventAttendedUnits
                                )

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${sub.code} • ${sub.type}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "Target: ${sub.targetPercentage.toInt()}%",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Conducted: ${summary.totalConductedUnits} Units",
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = "Present: ${summary.presentUnits} Units",
                                        fontSize = 13.sp,
                                        color = com.agupta07505.attendsmartly.ui.theme.StatusPresent
                                    )
                                    Text(
                                        text = "Absent: ${summary.absentUnits} Units",
                                        fontSize = 13.sp,
                                        color = com.agupta07505.attendsmartly.ui.theme.StatusAbsent
                                    )
                                    if (summary.eventAttendedUnits > 0) {
                                        Text(
                                            text = "Event Attended: ${summary.eventAttendedUnits} Units (uncounted)",
                                            fontSize = 12.sp,
                                            color = com.agupta07505.attendsmartly.ui.theme.StatusEventAttended
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (summary.percentage >= sub.targetPercentage) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = summary.statusMessage,
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (summary.percentage >= sub.targetPercentage) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                // Info Section
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Subject Configuration",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(text = "Teacher: ${sub.teacherName.ifBlank { "Not set" }}", fontSize = 13.sp)
                            Text(text = "Classroom: ${sub.room.ifBlank { "Not set" }}", fontSize = 13.sp)
                            Text(text = "Class Duration: ${sub.defaultSessionDurationMinutes} mins", fontSize = 13.sp)
                            Text(text = "Attendance Unit Rule: ${sub.attendanceUnitMinutes} mins = 1 Unit", fontSize = 13.sp)
                        }
                    }
                }

                // Quick Action: Mark Past Attendance
                item {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Mark Past Attendance",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Auto-fill attended classes for past dates (Excludes today)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { showMarkPastDialog = true },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.EventAvailable, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Mark")
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Date-Wise Attendance Log",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = { launchSubjectCsvExport() }) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export CSV", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = statusFilter == null,
                                onClick = { viewModel.selectStatusFilter(null) },
                                label = { Text("All") }
                            )
                        }
                        items(AttendanceStatus.entries) { status ->
                            FilterChip(
                                selected = statusFilter == status,
                                onClick = {
                                    viewModel.selectStatusFilter(if (statusFilter == status) null else status)
                                },
                                label = { Text(status.displayLabel) }
                            )
                        }
                    }
                }

                if (filteredRows.isEmpty()) {
                    item {
                        Text(
                            text = if (statusFilter != null) {
                                "No dates found with status '${statusFilter!!.displayLabel}'."
                            } else {
                                "No attendance sessions recorded yet."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                } else {
                    itemsIndexed(
                        items = filteredRows,
                        key = { index, row -> "${row.session.id}_$index" }
                    ) { _, row ->
                        val sess = row.session
                        val units = row.units
                        val sessionWithUnits = SessionWithUnits(session = sess, units = units)
                        val rowStatusColor = when {
                            row.isHoliday -> MaterialTheme.colorScheme.secondary
                            row.primaryStatus == AttendanceStatus.PRESENT -> StatusPresent
                            row.primaryStatus == AttendanceStatus.ABSENT || row.primaryStatus == AttendanceStatus.BUNKED -> StatusAbsent
                            row.primaryStatus == AttendanceStatus.CANCELLED -> StatusCancelled
                            row.primaryStatus == AttendanceStatus.EVENT_ATTENDED -> StatusEventAttended
                            else -> StatusUnmarked
                        }

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = DateUtils.formatDateToHuman(sess.sessionDate),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = rowStatusColor.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = row.statusLabel,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                color = rowStatusColor
                                            )
                                        }
                                        if (sess.isRescheduled) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.tertiaryContainer
                                            ) {
                                                Text(
                                                    text = "RESCHEDULED",
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 9.sp,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${DateUtils.formatTime(sess.startTime)} - ${DateUtils.formatTime(sess.endTime)}",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    row.matchedEvent?.let { ev ->
                                        Text(
                                            text = "Event: ${ev.title}${if (ev.location.isNotBlank()) " • ${ev.location}" else ""}",
                                            fontSize = 11.sp,
                                            color = StatusEventAttended,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (sess.notes.isNotBlank() && row.matchedEvent?.let { sess.notes == "Event: ${it.title}" } != true) {
                                        Text(
                                            text = sess.notes,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (sess.isRescheduled && sess.originalDate != null) {
                                        Text(
                                            text = "Moved from ${DateUtils.formatDateToHuman(sess.originalDate)} (${DateUtils.formatTime(sess.originalTime ?: "")})${if (sess.rescheduledReason.isNotBlank()) " • ${sess.rescheduledReason}" else ""}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    } else if (sess.rescheduledToDate != null) {
                                        Text(
                                            text = "Moved to ${DateUtils.formatDateToHuman(sess.rescheduledToDate)} (${DateUtils.formatTime(sess.rescheduledToTime ?: "")})${if (sess.rescheduledReason.isNotBlank()) " • ${sess.rescheduledReason}" else ""}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        units.forEachIndexed { idx, u ->
                                            val st = try {
                                                AttendanceStatus.valueOf(u.status)
                                            } catch (e: Exception) {
                                                AttendanceStatus.UNMARKED
                                            }
                                            UnitBadgeChip(
                                                unitIndex = idx,
                                                status = st,
                                                onClick = { activeEditingSession = sessionWithUnits }
                                            )
                                        }
                                    }
                                }

                                Row {
                                    IconButton(onClick = { activeEditingSession = sessionWithUnits }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit Session")
                                    }
                                    IconButton(onClick = { viewModel.deleteSession(sess.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    activeEditingSession?.let { item ->
        EditUnitBottomSheet(
            subjectName = subject?.name ?: "Subject",
            units = item.units,
            onUnitStatusChange = { unitId, newStatus ->
                viewModel.updateUnitStatus(unitId, newStatus)
            },
            onMarkAllStatus = { status ->
                viewModel.markAllSessionStatus(item.session.id, status)
            },
            onResetSession = {
                viewModel.resetSession(item.session.id)
            },
            onDismiss = { activeEditingSession = null }
        )
    }

    if (showMarkPastDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isProcessingPast) {
                    showMarkPastDialog = false
                    pastClassesInput = ""
                }
            },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.EventAvailable,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text("Mark Past Attendance", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Enter how many past classes you attended for ${subject?.name}. This will fill previous non-holiday schedule dates automatically.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = pastClassesInput,
                        onValueChange = { pastClassesInput = it },
                        label = { Text("Attended Classes Count") },
                        placeholder = { Text("e.g. 10") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Today's classes are excluded from auto-fill.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (isProcessingPast) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val count = pastClassesInput.toIntOrNull() ?: 0
                        if (count > 0) {
                            isProcessingPast = true
                            viewModel.markPastAttendance(count) { success, message ->
                                isProcessingPast = false
                                showMarkPastDialog = false
                                pastClassesInput = ""
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            Toast.makeText(context, "Please enter a valid count", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !isProcessingPast && (pastClassesInput.toIntOrNull() ?: 0) > 0
                ) {
                    Text("Apply Past Attendance")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showMarkPastDialog = false
                        pastClassesInput = ""
                    },
                    enabled = !isProcessingPast
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
