/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agupta07505.attendsmartly.data.local.entity.EventEntity
import com.agupta07505.attendsmartly.data.local.entity.HolidayEntity
import com.agupta07505.attendsmartly.domain.model.ClassScheduleItem
import com.agupta07505.attendsmartly.location.AutoAttendanceScheduler
import com.agupta07505.attendsmartly.location.LocationAttendanceManager
import com.agupta07505.attendsmartly.location.LocationCheckResult
import com.agupta07505.attendsmartly.notification.NotificationHelper
import com.agupta07505.attendsmartly.ui.components.AddEditEventDialog
import com.agupta07505.attendsmartly.ui.components.AddEditHolidayDialog
import com.agupta07505.attendsmartly.ui.components.AddExtraClassDialog
import com.agupta07505.attendsmartly.ui.components.AttendanceProgressCard
import com.agupta07505.attendsmartly.ui.components.CircleInfoButton
import com.agupta07505.attendsmartly.ui.components.ClassCard
import com.agupta07505.attendsmartly.ui.components.ExpandableInfoCallout
import com.agupta07505.attendsmartly.ui.components.FloatingNavMetrics
import com.agupta07505.attendsmartly.ui.components.RescheduleClassDialog
import com.agupta07505.attendsmartly.ui.theme.StatusEventAttended
import com.agupta07505.attendsmartly.util.DateUtils
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToAddSubject: () -> Unit,
    onNavigateToAddTimetable: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val selectedDateIso by viewModel.selectedDateIso.collectAsState()
    val todaySchedules by viewModel.todaySchedules.collectAsState()
    val overallSummary by viewModel.overallSummary.collectAsState()
    val allActiveSubjects by viewModel.allActiveSubjects.collectAsState()
    val selectedDateEvents by viewModel.selectedDateEvents.collectAsState()
    val selectedDateHoliday by viewModel.selectedDateHoliday.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var activeSheetItem by remember { mutableStateOf<ClassScheduleItem?>(null) }
    var reschedulingItem by remember { mutableStateOf<ClassScheduleItem?>(null) }
    var showGeneralRescheduleDialog by remember { mutableStateOf(false) }
    var showAddExtraClassDialog by remember { mutableStateOf(false) }
    var eventDialogInitialEvent by remember { mutableStateOf<EventEntity?>(null) }
    var eventDialogDefaultStart by remember { mutableStateOf("09:00") }
    var eventDialogDefaultEnd by remember { mutableStateOf("17:00") }
    var showEventDialog by remember { mutableStateOf(false) }
    var eventToDelete by remember { mutableStateOf<EventEntity?>(null) }
    var showHolidayDialog by remember { mutableStateOf(false) }
    var holidayDialogInitialHoliday by remember { mutableStateOf<HolidayEntity?>(null) }
    var holidayToDelete by remember { mutableStateOf<HolidayEntity?>(null) }
    var showHolidayBannerInfo by remember(selectedDateHoliday?.id) { mutableStateOf(false) }
    var expandedEventBannerIds by remember { mutableStateOf(emptySet<Long>()) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showDatePickerDialog by remember { mutableStateOf(false) }

    val userPreferences by viewModel.userPreferences.collectAsState()
    val isSelectedDateInSemester by viewModel.isSelectedDateInSemester.collectAsState()

    val greeting = remember {
        val hour = LocalTime.now().hour
        when (hour) {
            in 4..11 -> "Good Morning ☀️"
            in 12..16 -> "Good Afternoon 🌤️"
            in 17..22 -> "Good Evening 🌙"
            else -> "Night Owl 🦉"
        }
    }

    val selectedDate = remember(selectedDateIso) {
        try { LocalDate.parse(selectedDateIso, DateUtils.isoDateFormatter) } catch (e: Exception) { LocalDate.now() }
    }

    // Auto-adjust date if outside semester when trackBySemester is enabled
    LaunchedEffect(userPreferences.trackBySemester, userPreferences.semesterStartDate, userPreferences.semesterEndDate) {
        if (userPreferences.trackBySemester && userPreferences.semesterStartDate.isNotBlank() && userPreferences.semesterEndDate.isNotBlank()) {
            try {
                val start = LocalDate.parse(userPreferences.semesterStartDate, DateUtils.isoDateFormatter)
                val end = LocalDate.parse(userPreferences.semesterEndDate, DateUtils.isoDateFormatter)
                val current = LocalDate.parse(selectedDateIso, DateUtils.isoDateFormatter)
                val today = LocalDate.now()
                if (current.isBefore(start)) {
                    val target = if (!today.isBefore(start) && !today.isAfter(end)) today else start
                    viewModel.selectDate(target.format(DateUtils.isoDateFormatter))
                } else if (current.isAfter(end)) {
                    val target = if (!today.isBefore(start) && !today.isAfter(end)) today else end
                    viewModel.selectDate(target.format(DateUtils.isoDateFormatter))
                }
            } catch (_: Exception) {}
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    var liveLocationResult by remember { mutableStateOf<LocationCheckResult?>(null) }

    // Schedule today's window alarms & check presence ONLY when an unmarked class is inside its window
    LaunchedEffect(
        selectedDateIso,
        todaySchedules,
        userPreferences.autoAttendanceEnabled,
        userPreferences.autoAttendanceDwellMinutes,
        userPreferences.autoAttendanceCheckTiming,
        userPreferences.autoAttendanceBatteryMode
    ) {
        if (userPreferences.autoAttendanceEnabled) {
            try {
                AutoAttendanceScheduler.scheduleForToday(context)
            } catch (_: Exception) {}
        }

        if (userPreferences.autoAttendanceEnabled &&
            selectedDateIso == DateUtils.todayIso() &&
            LocationAttendanceManager.hasActiveCheckWindowInSchedule(
                context = context,
                schedules = todaySchedules,
                defaultDwellMinutes = userPreferences.autoAttendanceDwellMinutes,
                defaultTiming = userPreferences.autoAttendanceCheckTiming
            )
        ) {
            try {
                val result = LocationAttendanceManager.checkOngoingClassPresence(context)
                liveLocationResult = result
                if (result is LocationCheckResult.AutoMarked) {
                    snackbarHostState.showSnackbar("✅ Auto-marked Present for ${result.subjectName} (${result.dwellMinutes}m verified)")
                }
            } catch (_: Exception) {}
        } else {
            liveLocationResult = null
        }
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = DateUtils.formatDateToHuman(selectedDateIso),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showDatePickerDialog = true },
                        modifier = Modifier.testTag("date_picker_icon_btn")
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = "Pick Date")
                    }
                    IconButton(
                        onClick = onNavigateToSettings,
                        modifier = Modifier.testTag("settings_icon_btn")
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = FloatingNavMetrics.ContentBottomClearance)
            )
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = FloatingNavMetrics.FabBottomOffset)
            ) {
                if (showFabMenu) {
                    Column(
                        modifier = Modifier.padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        ExtendedFloatingActionButton(
                            onClick = {
                                showFabMenu = false
                                holidayDialogInitialHoliday = selectedDateHoliday
                                showHolidayDialog = true
                            },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            icon = { Icon(Icons.Default.BeachAccess, null) },
                            text = { Text(if (selectedDateHoliday == null) "Add Holiday" else "Edit Holiday") },
                            modifier = Modifier.testTag("home_fab_add_holiday")
                        )
                        ExtendedFloatingActionButton(
                            onClick = {
                                showFabMenu = false
                                eventDialogInitialEvent = null
                                eventDialogDefaultStart = "09:00"
                                eventDialogDefaultEnd = "17:00"
                                showEventDialog = true
                            },
                            containerColor = StatusEventAttended,
                            contentColor = Color.White,
                            icon = { Icon(Icons.Default.EmojiEvents, null) },
                            text = { Text("Log Attended Event") },
                            modifier = Modifier.testTag("home_fab_add_event")
                        )
                        ExtendedFloatingActionButton(
                            onClick = {
                                showFabMenu = false
                                showAddExtraClassDialog = true
                            },
                            icon = { Icon(Icons.Default.MoreTime, null) },
                            text = { Text("Add Extra Class") }
                        )
                        ExtendedFloatingActionButton(
                            onClick = {
                                showFabMenu = false
                                showGeneralRescheduleDialog = true
                            },
                            icon = { Icon(Icons.Default.EditCalendar, null) },
                            text = { Text("Reschedule Class") }
                        )
                        ExtendedFloatingActionButton(
                            onClick = {
                                showFabMenu = false
                                onNavigateToAddSubject()
                            },
                            icon = { Icon(Icons.Default.Book, null) },
                            text = { Text("Add Subject") }
                        )
                        ExtendedFloatingActionButton(
                            onClick = {
                                showFabMenu = false
                                onNavigateToAddTimetable()
                            },
                            icon = { Icon(Icons.Default.CalendarToday, null) },
                            text = { Text("Add Timetable Entry") }
                        )
                    }
                }

                FloatingActionButton(
                    onClick = { showFabMenu = !showFabMenu },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("home_fab_add")
                ) {
                    Icon(
                        imageVector = if (showFabMenu) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = "Quick Add"
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Horizontal Date Selector (Bounded by semester if enabled, otherwise relative wide range)
            val dates = remember(selectedDateIso, userPreferences.trackBySemester, userPreferences.semesterStartDate, userPreferences.semesterEndDate) {
                if (userPreferences.trackBySemester && userPreferences.semesterStartDate.isNotBlank() && userPreferences.semesterEndDate.isNotBlank()) {
                    try {
                        val start = LocalDate.parse(userPreferences.semesterStartDate, DateUtils.isoDateFormatter)
                        val end = LocalDate.parse(userPreferences.semesterEndDate, DateUtils.isoDateFormatter)
                        if (!end.isBefore(start)) {
                            val days = java.time.temporal.ChronoUnit.DAYS.between(start, end).toInt()
                            if (days in 0..365) {
                                (0..days).map { start.plusDays(it.toLong()) }
                            } else {
                                val base = selectedDate.minusDays(20)
                                (0..35).map { base.plusDays(it.toLong()) }
                            }
                        } else {
                            val base = selectedDate.minusDays(20)
                            (0..35).map { base.plusDays(it.toLong()) }
                        }
                    } catch (e: Exception) {
                        val base = selectedDate.minusDays(20)
                        (0..35).map { base.plusDays(it.toLong()) }
                    }
                } else {
                    val base = selectedDate.minusDays(20)
                    (0..35).map { base.plusDays(it.toLong()) }
                }
            }
            val dateRowState = rememberLazyListState()

            LaunchedEffect(selectedDateIso, dates) {
                val index = dates.indexOfFirst { it.format(DateUtils.isoDateFormatter) == selectedDateIso }
                if (index >= 0 && index < dates.size) {
                    try {
                        dateRowState.animateScrollToItem((index - 2).coerceAtLeast(0))
                    } catch (_: Exception) {}
                }
            }

            LazyRow(
                state = dateRowState,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(dates) { date ->
                    val dateIso = date.format(DateUtils.isoDateFormatter)
                    val isSelected = dateIso == selectedDateIso
                    val isToday = date == LocalDate.now()

                    val dayName = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    val dayNum = date.dayOfMonth

                    Card(
                        modifier = Modifier
                            .testTag("date_chip_$dateIso")
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { viewModel.selectDate(dateIso) },
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primary
                            else if (isToday) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = dayName,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = dayNum.toString(),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(bottom = navBarBottom + FloatingNavMetrics.ContentBottomClearance + 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Out of semester banner
                if (!isSelectedDateInSemester) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Default.EventBusy,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(24.dp)
                                )
                                Column {
                                    Text(
                                        "Outside Active Semester",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        "Semester range: ${userPreferences.semesterStartDate} to ${userPreferences.semesterEndDate}. Attendance marking is paused for this date.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }

                // Live Auto-Attendance Verification Banner (only when actively dwelling in class)
                val dwellingStatus = liveLocationResult as? LocationCheckResult.Dwelling
                if (dwellingStatus != null && isSelectedDateInSemester) {
                    item {
                        val elapsedMins = (dwellingStatus.elapsedSeconds / 60L).toInt()
                        val targetMins = ((dwellingStatus.targetSeconds + 59L) / 60L).toInt().coerceAtLeast(1)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Default.GpsFixed,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Verifying presence for ${dwellingStatus.subjectName}: ${elapsedMins}m / ${targetMins}m",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                // Holiday Banner for Selected Date (inclusive start/end range)
                selectedDateHoliday?.let { hol ->
                    item {
                        val effectiveEnd = hol.effectiveEndDate()
                        val rangeLabel = if (hol.date == effectiveEnd) {
                            DateUtils.formatDateToHuman(hol.date)
                        } else {
                            "${DateUtils.formatDateToHuman(hol.date)} – ${DateUtils.formatDateToHuman(effectiveEnd)}"
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_holiday_banner")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)
                                    ) {
                                        Icon(
                                            Icons.Default.BeachAccess,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier
                                                .padding(8.dp)
                                                .size(20.dp)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "Holiday: ${hol.title}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = rangeLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (hol.notes.isNotBlank()) {
                                            Text(
                                                text = hol.notes,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                holidayDialogInitialHoliday = hol
                                                showHolidayDialog = true
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = "Edit Holiday",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { holidayToDelete = hol },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Delete Holiday",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(2.dp))
                                        CircleInfoButton(
                                            expanded = showHolidayBannerInfo,
                                            onClick = { showHolidayBannerInfo = !showHolidayBannerInfo },
                                            tint = MaterialTheme.colorScheme.secondary,
                                            contentDescriptionText = "Holiday details"
                                        )
                                    }
                                }
                                ExpandableInfoCallout(
                                    visible = showHolidayBannerInfo,
                                    text = "Class reminder notifications and auto check-in pause during this holiday (inclusive of start & end dates), and classes are not counted as Present or Absent.",
                                    accentColor = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }

                // Attended Events Logged for Selected Date
                if (selectedDateEvents.isNotEmpty()) {
                    itemsIndexed(
                        items = selectedDateEvents,
                        key = { index, ev -> "event_${ev.id}_$index" }
                    ) { _, ev ->
                        val isEventInfoExpanded = ev.id in expandedEventBannerIds
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = StatusEventAttended.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, StatusEventAttended.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = StatusEventAttended.copy(alpha = 0.2f)
                                    ) {
                                        Icon(
                                            Icons.Default.EmojiEvents,
                                            contentDescription = null,
                                            tint = StatusEventAttended,
                                            modifier = Modifier
                                                .padding(8.dp)
                                                .size(20.dp)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = ev.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${DateUtils.formatTime(ev.startTime)} – ${DateUtils.formatTime(ev.endTime)}${if (ev.location.isNotBlank()) " • ${ev.location}" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StatusEventAttended,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val subInfo = listOfNotNull(
                                            ev.organizer.takeIf { it.isNotBlank() }?.let { "Organizer: $it" },
                                            ev.notes.takeIf { it.isNotBlank() }
                                        )
                                        if (subInfo.isNotEmpty()) {
                                            Text(
                                                text = subInfo.joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                eventDialogInitialEvent = ev
                                                eventDialogDefaultStart = ev.startTime
                                                eventDialogDefaultEnd = ev.endTime
                                                showEventDialog = true
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = "Edit Event",
                                                tint = StatusEventAttended,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { eventToDelete = ev },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Delete Event",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(2.dp))
                                        CircleInfoButton(
                                            expanded = isEventInfoExpanded,
                                            onClick = {
                                                expandedEventBannerIds = if (isEventInfoExpanded) {
                                                    expandedEventBannerIds - ev.id
                                                } else {
                                                    expandedEventBannerIds + ev.id
                                                }
                                            },
                                            tint = StatusEventAttended,
                                            contentDescriptionText = "Event details"
                                        )
                                    }
                                }
                                ExpandableInfoCallout(
                                    visible = isEventInfoExpanded,
                                    text = "Overlapping classes are marked Event Attended and excluded from Present or Absent counts unless you mark them Present or Absent.",
                                    accentColor = StatusEventAttended
                                )
                            }
                        }
                    }
                }

                // Overall Progress Summary Card
                item {
                    AttendanceProgressCard(
                        summary = overallSummary
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Classes",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (todaySchedules.isNotEmpty()) {
                            Text(
                                text = "${todaySchedules.size} scheduled",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (todaySchedules.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            ),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.EventAvailable,
                                    contentDescription = null,
                                    modifier = Modifier.size(56.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "No Classes Scheduled",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "No classes found for this date. Tap '+' to add entries to your timetable or select another date above.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = todaySchedules,
                        key = { index, item -> "${item.timetableEntry.id}_${item.session?.id ?: "none"}_${item.timetableEntry.startTime}_$index" }
                    ) { _, item ->
                        ClassCard(
                            timetableEntry = item.timetableEntry,
                            subject = item.subject,
                            session = item.session,
                            units = item.units,
                            onMarkPresent = {
                                if (isSelectedDateInSemester) {
                                    viewModel.markPresent(item)
                                    if (selectedDateIso == DateUtils.todayIso()) {
                                        NotificationHelper.cancelClassReminder(context, item.timetableEntry.id)
                                    }
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Cannot mark attendance outside semester range.")
                                    }
                                }
                            },
                            onMarkAbsent = {
                                if (isSelectedDateInSemester) {
                                    viewModel.markAbsent(item)
                                    if (selectedDateIso == DateUtils.todayIso()) {
                                        NotificationHelper.cancelClassReminder(context, item.timetableEntry.id)
                                    }
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Cannot mark attendance outside semester range.")
                                    }
                                }
                            },
                            onMarkBunked = {
                                if (isSelectedDateInSemester) {
                                    viewModel.markBunked(item)
                                    if (selectedDateIso == DateUtils.todayIso()) {
                                        NotificationHelper.cancelClassReminder(context, item.timetableEntry.id)
                                    }
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Cannot mark attendance outside semester range.")
                                    }
                                }
                            },
                            onMarkCancelled = {
                                if (isSelectedDateInSemester) {
                                    viewModel.markCancelled(item)
                                    if (selectedDateIso == DateUtils.todayIso()) {
                                        NotificationHelper.cancelClassReminder(context, item.timetableEntry.id)
                                    }
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Cannot mark attendance outside semester range.")
                                    }
                                }
                            },
                            onResetSession = {
                                if (isSelectedDateInSemester) {
                                    viewModel.resetSession(item)
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Cannot modify attendance outside semester range.")
                                    }
                                }
                            },
                            onMoreOptions = {
                                if (selectedDateHoliday != null) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Holiday active — remove holiday to mark classes.")
                                    }
                                } else {
                                    activeSheetItem = item
                                }
                            },
                            onCancelReschedule = {
                                viewModel.cancelReschedule(item)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Reschedule reverted.")
                                }
                            },
                            defaultDwellMinutes = userPreferences.autoAttendanceDwellMinutes,
                            defaultCheckTiming = userPreferences.autoAttendanceCheckTiming,
                            matchedEvent = item.matchedEvent,
                            isHoliday = selectedDateHoliday != null,
                            holidayTitle = selectedDateHoliday?.title
                        )
                    }
                }
            }
        }
    }

    // Material 3 Date Picker Dialog
    if (showDatePickerDialog) {
        val initialMillis = remember(selectedDate) {
            selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis
        )

        DatePickerDialog(
            onDismissRequest = { showDatePickerDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMillis = datePickerState.selectedDateMillis
                        if (selectedMillis != null) {
                            val pickedLocalDate = Instant.ofEpochMilli(selectedMillis)
                                .atZone(ZoneId.of("UTC"))
                                .toLocalDate()
                            viewModel.selectDate(pickedLocalDate.format(DateUtils.isoDateFormatter))
                        }
                        showDatePickerDialog = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePickerDialog = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    // Bottom Sheet on Tapping Class Card (Event Details & Reschedule only)
    activeSheetItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { activeSheetItem = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .testTag("class_options_bottom_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.subject.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${DateUtils.formatTime(item.timetableEntry.startTime)} – ${DateUtils.formatTime(item.timetableEntry.endTime)} • ${item.subject.type}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()

                // Add / Edit Event Details
                ClassActionOptionCard(
                    title = if (item.matchedEvent != null) "Edit Event Details" else "Add Event Details",
                    subtitle = if (item.matchedEvent != null) {
                        "${item.matchedEvent.title} (${DateUtils.formatTime(item.matchedEvent.startTime)}–${DateUtils.formatTime(item.matchedEvent.endTime)})"
                    } else {
                        "Log an attended event for this class time"
                    },
                    icon = Icons.Default.EmojiEvents,
                    iconTint = StatusEventAttended,
                    iconContainerColor = StatusEventAttended.copy(alpha = 0.15f),
                    testTagName = "sheet_action_event_details",
                    onClick = {
                        val target = item
                        activeSheetItem = null
                        if (target.matchedEvent != null) {
                            eventDialogInitialEvent = target.matchedEvent
                            eventDialogDefaultStart = target.matchedEvent.startTime
                            eventDialogDefaultEnd = target.matchedEvent.endTime
                        } else {
                            eventDialogInitialEvent = null
                            eventDialogDefaultStart = target.timetableEntry.startTime
                            eventDialogDefaultEnd = target.timetableEntry.endTime
                        }
                        showEventDialog = true
                    }
                )

                // Reschedule Class
                ClassActionOptionCard(
                    title = "Reschedule Class",
                    subtitle = "Move this class to another date or time",
                    icon = Icons.Default.EditCalendar,
                    iconTint = MaterialTheme.colorScheme.primary,
                    iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    testTagName = "sheet_action_reschedule",
                    onClick = {
                        val target = item
                        activeSheetItem = null
                        reschedulingItem = target
                    }
                )
            }
        }
    }

    // Reschedule Dialog for a specific item
    reschedulingItem?.let { item ->
        RescheduleClassDialog(
            item = item,
            currentDateIso = selectedDateIso,
            onConfirm = { classItem, newDate, newStartTime, newEndTime, unitCount, reason ->
                viewModel.rescheduleClass(
                    item = classItem,
                    newDate = newDate,
                    newStartTime = newStartTime,
                    newEndTime = newEndTime,
                    unitCount = unitCount,
                    reason = reason
                )
                if (selectedDateIso == DateUtils.todayIso()) {
                    NotificationHelper.cancelClassReminder(context, classItem.timetableEntry.id)
                }
                reschedulingItem = null
                scope.launch {
                    snackbarHostState.showSnackbar("Class rescheduled to ${DateUtils.formatDateToHuman(newDate)}")
                }
            },
            onDismiss = { reschedulingItem = null }
        )
    }

    // General Reschedule Dialog from FAB Quick Menu (only today's scheduled classes)
    if (showGeneralRescheduleDialog) {
        val todayReschedulableClasses = todaySchedules.filter { it.session?.rescheduledToDate == null }
        RescheduleClassDialog(
            item = null,
            availableClasses = todayReschedulableClasses,
            currentDateIso = selectedDateIso,
            onConfirm = { classItem, newDate, newStartTime, newEndTime, unitCount, reason ->
                viewModel.rescheduleClass(
                    item = classItem,
                    newDate = newDate,
                    newStartTime = newStartTime,
                    newEndTime = newEndTime,
                    unitCount = unitCount,
                    reason = reason
                )
                if (selectedDateIso == DateUtils.todayIso()) {
                    NotificationHelper.cancelClassReminder(context, classItem.timetableEntry.id)
                }
                showGeneralRescheduleDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar("Class rescheduled to ${DateUtils.formatDateToHuman(newDate)}")
                }
            },
            onDismiss = { showGeneralRescheduleDialog = false }
        )
    }

    // Add Extra Class Dialog from FAB Quick Menu
    if (showAddExtraClassDialog) {
        AddExtraClassDialog(
            availableSubjects = allActiveSubjects,
            currentDateIso = selectedDateIso,
            onConfirm = { subjectId, dateIso, startTime, endTime, unitCount, room, teacher, notes ->
                viewModel.addExtraClass(
                    subjectId = subjectId,
                    dateIso = dateIso,
                    startTime = startTime,
                    endTime = endTime,
                    unitCount = unitCount,
                    notes = notes
                )
                showAddExtraClassDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar("Extra class added for ${DateUtils.formatDateToHuman(dateIso)}")
                }
            },
            onDismiss = { showAddExtraClassDialog = false }
        )
    }

    // Add / Edit Attended Event Dialog
    if (showEventDialog) {
        AddEditEventDialog(
            initialEvent = eventDialogInitialEvent,
            currentDateIso = selectedDateIso,
            defaultStartTime = eventDialogDefaultStart,
            defaultEndTime = eventDialogDefaultEnd,
            loadClassesForDate = { date -> viewModel.getClassesForDatePreview(date) },
            onConfirm = { event, overrideExisting ->
                val isUpdate = eventDialogInitialEvent != null
                viewModel.saveEvent(event, overrideExisting) { markedCount ->
                    scope.launch {
                        val actionVerb = if (isUpdate) "Updated" else "Saved"
                        val classSummary = if (markedCount > 0) {
                            " • Marked $markedCount class${if (markedCount == 1) "" else "es"} as Event Attended"
                        } else {
                            ""
                        }
                        snackbarHostState.showSnackbar("$actionVerb '${event.title}'$classSummary")
                    }
                }
                showEventDialog = false
                eventDialogInitialEvent = null
            },
            onDismiss = {
                showEventDialog = false
                eventDialogInitialEvent = null
            }
        )
    }

    // Delete Event Confirmation Dialog
    eventToDelete?.let { ev ->
        AlertDialog(
            onDismissRequest = { eventToDelete = null },
            icon = {
                Icon(
                    Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Remove Event?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove '${ev.title}' (${DateUtils.formatTime(ev.startTime)}–${DateUtils.formatTime(ev.endTime)})? " +
                        "Any classes still marked Event Attended during this time will revert to Unmarked, while classes you marked Present or Absent remain untouched."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteEvent(ev.id)
                        eventToDelete = null
                        scope.launch {
                            snackbarHostState.showSnackbar("Event removed")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { eventToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Add / Edit Holiday Range Dialog
    if (showHolidayDialog) {
        AddEditHolidayDialog(
            initialHoliday = holidayDialogInitialHoliday,
            defaultStartDateIso = selectedDateIso,
            onConfirm = { holiday ->
                val isUpdate = holidayDialogInitialHoliday != null
                val previouslyCoveredToday = holidayDialogInitialHoliday?.coversDate(DateUtils.todayIso()) == true
                viewModel.saveHoliday(holiday) {
                    val todayIso = DateUtils.todayIso()
                    val coversTodayNow = holiday.coversDate(todayIso)
                    if (coversTodayNow && selectedDateIso == todayIso) {
                        todaySchedules.forEach {
                            NotificationHelper.cancelClassReminder(context, it.timetableEntry.id)
                        }
                    }
                    scope.launch {
                        if (coversTodayNow || previouslyCoveredToday) {
                            AutoAttendanceScheduler.scheduleForToday(context)
                        }
                        val verb = if (isUpdate) "Updated" else "Saved"
                        val effectiveEnd = holiday.effectiveEndDate()
                        val dateSummary = if (holiday.date == effectiveEnd) {
                            DateUtils.formatDateToHuman(holiday.date)
                        } else {
                            "${DateUtils.formatDateToHuman(holiday.date)} – ${DateUtils.formatDateToHuman(effectiveEnd)}"
                        }
                        snackbarHostState.showSnackbar("$verb holiday '${holiday.title}' ($dateSummary)")
                    }
                }
                showHolidayDialog = false
                holidayDialogInitialHoliday = null
            },
            onDismiss = {
                showHolidayDialog = false
                holidayDialogInitialHoliday = null
            }
        )
    }

    // Delete Holiday Confirmation Dialog
    holidayToDelete?.let { hol ->
        val effectiveEnd = hol.effectiveEndDate()
        val dateSummary = if (hol.date == effectiveEnd) {
            DateUtils.formatDateToHuman(hol.date)
        } else {
            "${DateUtils.formatDateToHuman(hol.date)} – ${DateUtils.formatDateToHuman(effectiveEnd)}"
        }
        AlertDialog(
            onDismissRequest = { holidayToDelete = null },
            icon = {
                Icon(
                    Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Remove Holiday?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove '${hol.title}' ($dateSummary)? Notifications and regular class attendance tracking will resume for these dates."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val coveredToday = hol.coversDate(DateUtils.todayIso())
                        viewModel.deleteHoliday(hol.id) {
                            scope.launch {
                                if (coveredToday) {
                                    AutoAttendanceScheduler.scheduleForToday(context)
                                }
                                snackbarHostState.showSnackbar("Holiday removed")
                            }
                        }
                        holidayToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { holidayToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ClassActionOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    iconContainerColor: Color,
    testTagName: String,
    onClick: () -> Unit
) {
    OutlinedCard(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTagName)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = iconContainerColor,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
