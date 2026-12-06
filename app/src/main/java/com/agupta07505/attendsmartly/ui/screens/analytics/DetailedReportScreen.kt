/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.analytics

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agupta07505.attendsmartly.domain.calculator.DetailedSessionReportRow
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.ui.theme.StatusAbsent
import com.agupta07505.attendsmartly.ui.theme.StatusCancelled
import com.agupta07505.attendsmartly.ui.theme.StatusEventAttended
import com.agupta07505.attendsmartly.ui.theme.StatusPresent
import com.agupta07505.attendsmartly.ui.theme.StatusUnmarked
import com.agupta07505.attendsmartly.util.DateUtils
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailedReportScreen(
    viewModel: AnalyticsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.analyticsState.collectAsState()
    val isExportingCsv by viewModel.isExportingCsv.collectAsState()
    val context = LocalContext.current

    var selectedStatusFilter by remember { mutableStateOf<AttendanceStatus?>(null) }
    var selectedSubjectId by remember { mutableStateOf<Long?>(null) }
    var pendingExportSubjectId by rememberSaveable { mutableStateOf<Long?>(null) }

    val expandedMap = remember { mutableStateMapOf<Long, Boolean>() }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        uri?.let {
            viewModel.exportDetailedCsv(context, it, subjectId = pendingExportSubjectId) { success ->
                val msg = if (success) "Detailed CSV report saved" else "Failed to export CSV report"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun launchCsvExport(subjectId: Long?, subjectName: String? = null) {
        pendingExportSubjectId = subjectId
        val safeSubject = subjectName
            ?.replace(Regex("[^A-Za-z0-9_-]+"), "_")
            ?.trim('_')
            ?.takeIf { it.isNotBlank() }
        val fileName = if (safeSubject != null) {
            "AttendSmartly_${safeSubject}_${DateUtils.todayIso()}.csv"
        } else {
            "AttendSmartly_Detailed_Report_${DateUtils.todayIso()}.csv"
        }
        exportCsvLauncher.launch(fileName)
    }

    val visibleReports = remember(state.subjectReports, selectedSubjectId, selectedStatusFilter) {
        state.subjectReports
            .filter { selectedSubjectId == null || it.subject.id == selectedSubjectId }
            .map { report ->
                val filteredRows = if (selectedStatusFilter == null) {
                    report.rows
                } else {
                    report.rows.filter { row -> row.unitStatuses.any { st -> st == selectedStatusFilter } }
                }
                report.copy(rows = filteredRows)
            }
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        topBar = {
            TopAppBar(
                title = { Text("Detailed Report", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val selectedSub = state.subjectReports.find { it.subject.id == selectedSubjectId }?.subject
                    FilledTonalButton(
                        onClick = { launchCsvExport(selectedSubjectId, selectedSub?.name) },
                        enabled = !isExportingCsv && state.subjectReports.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("detailed_report_export_csv_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export CSV", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isExportingCsv) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Status Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedStatusFilter == null,
                        onClick = { selectedStatusFilter = null },
                        label = { Text("All") }
                    )
                }
                items(AttendanceStatus.entries) { status ->
                    FilterChip(
                        selected = selectedStatusFilter == status,
                        onClick = { selectedStatusFilter = if (selectedStatusFilter == status) null else status },
                        label = { Text(status.displayLabel) }
                    )
                }
            }

            // Subject Filter Chips
            if (state.subjectReports.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedSubjectId == null,
                            onClick = { selectedSubjectId = null },
                            label = { Text("All Subjects") }
                        )
                    }
                    items(state.subjectReports, key = { it.subject.id }) { rep ->
                        FilterChip(
                            selected = selectedSubjectId == rep.subject.id,
                            onClick = {
                                selectedSubjectId = if (selectedSubjectId == rep.subject.id) null else rep.subject.id
                            },
                            label = { Text(rep.subject.name) }
                        )
                    }
                }
            }

            if (visibleReports.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No subjects found to generate a report.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = navBarBottom + 16.dp)
                ) {
                    itemsIndexed(
                        items = visibleReports,
                        key = { _, report -> report.subject.id }
                    ) { _, report ->
                        val sub = report.subject
                        val summary = report.summary
                        val subColor = Color(sub.colorValue.toInt())
                        val isExpanded = expandedMap[sub.id] ?: true

                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Subject Header Bar
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { expandedMap[sub.id] = !isExpanded },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(subColor)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sub.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = listOfNotNull(
                                            sub.code.takeIf { it.isNotBlank() },
                                            sub.type,
                                            "${String.format(Locale.US, "%.1f", summary.percentage)}% (${summary.presentUnits}/${summary.totalConductedUnits})"
                                        ).joinToString(" • ")
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    IconButton(
                                        onClick = { launchCsvExport(sub.id, sub.name) },
                                        enabled = !isExportingCsv,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.FileDownload,
                                            contentDescription = "Export ${sub.name} CSV",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                // Organized Subject Metric Pills
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ReportCountChip("Present: ${summary.presentUnits}", StatusPresent)
                                    ReportCountChip("Absent: ${summary.absentUnits}", StatusAbsent)
                                    if (summary.cancelledUnits > 0) {
                                        ReportCountChip("Cancelled: ${summary.cancelledUnits}", StatusCancelled)
                                    }
                                    if (summary.eventAttendedUnits > 0) {
                                        ReportCountChip("Event: ${summary.eventAttendedUnits}", StatusEventAttended)
                                    }
                                }

                                AnimatedVisibility(visible = isExpanded) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                                        if (report.rows.isEmpty()) {
                                            Text(
                                                text = if (selectedStatusFilter != null) {
                                                    "No sessions matching '${selectedStatusFilter!!.displayLabel}' for this subject."
                                                } else {
                                                    "No attendance sessions recorded yet for this subject."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(vertical = 4.dp)
                                            )
                                        } else {
                                            report.rows.forEach { row ->
                                                DetailedReportDateRow(row = row)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportCountChip(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.12f)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
private fun DetailedReportDateRow(row: DetailedSessionReportRow) {
    val sess = row.session
    val statusColor = when {
        row.isHoliday -> MaterialTheme.colorScheme.secondary
        sess.rescheduledToDate != null -> MaterialTheme.colorScheme.tertiary
        row.primaryStatus == AttendanceStatus.PRESENT -> StatusPresent
        row.primaryStatus == AttendanceStatus.ABSENT || row.primaryStatus == AttendanceStatus.BUNKED -> StatusAbsent
        row.primaryStatus == AttendanceStatus.CANCELLED -> StatusCancelled
        row.primaryStatus == AttendanceStatus.EVENT_ATTENDED -> StatusEventAttended
        else -> StatusUnmarked
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = DateUtils.formatDateToHuman(sess.sessionDate),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${DateUtils.formatTime(sess.startTime)} – ${DateUtils.formatTime(sess.endTime)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                row.matchedEvent?.let { ev ->
                    Text(
                        text = "Event: ${ev.title}${if (ev.location.isNotBlank()) " • ${ev.location}" else ""}",
                        fontSize = 11.sp,
                        color = StatusEventAttended,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (sess.notes.isNotBlank() && row.matchedEvent?.let { sess.notes == "Event: ${it.title}" } != true) {
                    Text(
                        text = sess.notes,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = statusColor.copy(alpha = 0.15f)
            ) {
                Text(
                    text = row.statusLabel,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }
        }
    }
}
