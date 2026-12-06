/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.agupta07505.attendsmartly.location.AutoAttendanceScheduler
import com.agupta07505.attendsmartly.util.LocationHelper
import kotlinx.coroutines.launch
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agupta07505.attendsmartly.BuildConfig
import com.agupta07505.attendsmartly.R
import com.agupta07505.attendsmartly.util.DateUtils
import com.agupta07505.attendsmartly.util.GitHubReleaseInfo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.agupta07505.attendsmartly.data.local.entity.HolidayEntity
import com.agupta07505.attendsmartly.ui.components.AddEditHolidayDialog
import com.agupta07505.attendsmartly.ui.components.CircleInfoButton
import com.agupta07505.attendsmartly.ui.components.ClassroomRadiusSelector
import com.agupta07505.attendsmartly.ui.components.ExpandableInfoCallout
import com.agupta07505.attendsmartly.ui.theme.PresetThemeColors
import com.agupta07505.attendsmartly.ui.theme.parseColorHex

enum class SettingsSection(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badge: String? = null
) {
    ATTENDANCE(
        title = "Attendance Rules & Goals",
        subtitle = "Target percentage, reminder lead time & semester calendar",
        icon = Icons.Default.TrackChanges
    ),
    NOTIFICATIONS(
        title = "Notifications & Alerts",
        subtitle = "Class reminders, alert sound & vibration toggles",
        icon = Icons.Default.NotificationsActive
    ),
    APPEARANCE(
        title = "Appearance & Theme",
        subtitle = "System, light or dark mode, dynamic colors & custom theme palette",
        icon = Icons.Default.Palette
    ),
    AI_OCR(
        title = "AI & Timetable Scanner",
        subtitle = "Personal Gemini API key & image OCR timetable extractor",
        icon = Icons.Default.AutoAwesome
    ),
    DATA_BACKUP(
        title = "Data Management & Backup",
        subtitle = "Export/Restore JSON backup, CSV reports & data reset",
        icon = Icons.Default.Storage
    ),
    ABOUT(
        title = "About & Updates",
        subtitle = "App version v${BuildConfig.VERSION_NAME}, check updates, developer & legal",
        icon = Icons.Default.School,
        badge = "v${BuildConfig.VERSION_NAME}"
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit = {}
) {
    val prefs by viewModel.userPreferences.collectAsState()
    val context = LocalContext.current

    var currentSection by remember { mutableStateOf<SettingsSection?>(null) }

    var targetText by remember(prefs.defaultTargetAttendance) {
        mutableStateOf(prefs.defaultTargetAttendance.toInt().toString())
    }
    var reminderText by remember(prefs.defaultReminderMinutes) {
        mutableStateOf(prefs.defaultReminderMinutes.toString())
    }
    var startDateText by remember(prefs.semesterStartDate) {
        mutableStateOf(prefs.semesterStartDate)
    }
    var endDateText by remember(prefs.semesterEndDate) {
        mutableStateOf(prefs.semesterEndDate)
    }
    var apiKeyText by remember(prefs.geminiApiKey) {
        mutableStateOf(prefs.geminiApiKey)
    }
    var apiKeyVisible by remember { mutableStateOf(false) }

    var showClearDataConfirm by remember { mutableStateOf(false) }
    var showCustomColorDialog by remember { mutableStateOf(false) }
    var activeDatePickerTarget by remember { mutableStateOf<String?>(null) } // "START" or "END"
    val holidays by viewModel.allHolidays.collectAsState()
    var showHolidayDialog by remember { mutableStateOf(false) }
    var holidayDialogInitialHoliday by remember { mutableStateOf<HolidayEntity?>(null) }
    var holidayToDelete by remember { mutableStateOf<HolidayEntity?>(null) }
    var showHolidayCardInfo by remember { mutableStateOf(false) }

    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsState()
    val isBackupBusy by viewModel.isBackupBusy.collectAsState()
    var updateReleaseInfo by remember { mutableStateOf<GitHubReleaseInfo?>(null) }
    val coroutineScope = rememberCoroutineScope()

    // Intercept system back press when in a sub-section
    BackHandler(enabled = currentSection != null) {
        currentSection = null
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.updateNotificationsEnabled(true)
        }
    }

    var locationPermissionRefreshTrigger by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                locationPermissionRefreshTrigger++
                coroutineScope.launch { AutoAttendanceScheduler.scheduleForToday(context) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        locationPermissionRefreshTrigger++
        coroutineScope.launch { AutoAttendanceScheduler.scheduleForToday(context) }
    }

    // SAF Activity Launchers
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let {
            viewModel.exportBackup(context, it) { success ->
                val msg = if (success) "Backup exported successfully" else "Failed to export backup"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            viewModel.importBackup(context, it) { success, message ->
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        uri?.let {
            viewModel.exportCsv(context, it) { success ->
                val msg = if (success) "CSV exported successfully" else "Failed to export CSV"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = currentSection?.title ?: "Settings",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (currentSection != null) {
                                currentSection = null
                            } else {
                                onNavigateBack()
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = currentSection,
            transitionSpec = {
                if (targetState != null) {
                    (slideInHorizontally { width -> width } + fadeIn()).togetherWith(
                        slideOutHorizontally { width -> -width } + fadeOut()
                    )
                } else {
                    (slideInHorizontally { width -> -width } + fadeIn()).togetherWith(
                        slideOutHorizontally { width -> width } + fadeOut()
                    )
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            label = "settings_navigation"
        ) { section ->
            if (section == null) {
                // ==========================================
                // MAIN SETTINGS OVERVIEW MENU (Responsive)
                // ==========================================
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Header App Card
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.School,
                                            contentDescription = "AttendSmartly",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    FlowRow(
                                        verticalArrangement = Arrangement.Center,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "AttendSmartly",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primary
                                        ) {
                                            Text(
                                                text = "v${BuildConfig.VERSION_NAME}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Smart attendance tracking & safe bunks",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Text(
                            text = "Preferences & Sections",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                        )

                        // 6 Interactive Section Items
                        SettingsSection.values().forEach { sec ->
                            SettingsSectionCard(
                                section = sec,
                                onClick = { currentSection = sec }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Footer branding
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Made with ❤️ by Animesh Gupta • GNU GPL-3.0",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(
                            modifier = Modifier
                                .navigationBarsPadding()
                                .height(12.dp)
                        )
                    }
                }
            } else {
                // ==========================================
                // DEDICATED SUB-WINDOW FOR EACH SECTION (Responsive)
                // ==========================================
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        when (section) {
                            SettingsSection.ATTENDANCE -> {
                                // 1. ATTENDANCE & ACADEMIC GOALS
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Default.TrackChanges,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text("Target Attendance Goal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "Target % used for safe bunks and catch-up alerts",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        OutlinedTextField(
                                            value = targetText,
                                            onValueChange = {
                                                targetText = it
                                                it.toDoubleOrNull()?.let { t -> viewModel.updateDefaultTargetAttendance(t) }
                                            },
                                            label = { Text("Target Attendance Percentage") },
                                            leadingIcon = { Icon(Icons.Default.Percent, null) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth().testTag("settings_target_input")
                                        )

                                        // Quick Preset Chips for Target %
                                        Text("Quick Presets", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf("70", "75", "80", "85", "90").forEach { preset ->
                                                val isSelected = targetText == preset
                                                FilterChip(
                                                    selected = isSelected,
                                                    onClick = {
                                                        targetText = preset
                                                        preset.toDoubleOrNull()?.let { t -> viewModel.updateDefaultTargetAttendance(t) }
                                                    },
                                                    label = { Text("$preset%") },
                                                    leadingIcon = if (isSelected) {
                                                        { Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) }
                                                    } else null
                                                )
                                            }
                                        }
                                    }
                                }

                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Default.Notifications,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text("Class Reminder Lead Time", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "Minutes before class to trigger reminders",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        OutlinedTextField(
                                            value = reminderText,
                                            onValueChange = {
                                                reminderText = it
                                                it.toIntOrNull()?.let { r -> viewModel.updateDefaultReminderMinutes(r) }
                                            },
                                            label = { Text("Reminder Lead Time (Minutes)") },
                                            leadingIcon = { Icon(Icons.Default.AccessTime, null) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth().testTag("settings_reminder_input")
                                        )

                                        // Quick Preset Chips for Reminder Minutes
                                        Text("Quick Presets", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf("5", "10", "15", "30").forEach { preset ->
                                                val isSelected = reminderText == preset
                                                FilterChip(
                                                    selected = isSelected,
                                                    onClick = {
                                                        reminderText = preset
                                                        preset.toIntOrNull()?.let { r -> viewModel.updateDefaultReminderMinutes(r) }
                                                    },
                                                    label = { Text("$preset min") },
                                                    leadingIcon = if (isSelected) {
                                                        { Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) }
                                                    } else null
                                                )
                                            }
                                        }
                                    }
                                }

                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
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
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    modifier = Modifier.size(38.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Default.CalendarMonth,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                                    Text("Track by Semester", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                    Text(
                                                        if (prefs.trackBySemester) "Only track & mark attendance within semester"
                                                        else "Off — Track year-round without restrictions",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            Switch(
                                                checked = prefs.trackBySemester,
                                                onCheckedChange = { enabled ->
                                                    viewModel.updateTrackBySemester(enabled)
                                                    if (enabled && (startDateText.isBlank() || endDateText.isBlank())) {
                                                        val start = if (startDateText.isNotBlank()) startDateText else LocalDate.now().format(DateUtils.isoDateFormatter)
                                                        val end = if (endDateText.isNotBlank()) endDateText else LocalDate.now().plusMonths(4).format(DateUtils.isoDateFormatter)
                                                        startDateText = start
                                                        endDateText = end
                                                        viewModel.updateSemesterDates(start, end)
                                                    }
                                                },
                                                modifier = Modifier.testTag("settings_track_by_semester_switch")
                                            )
                                        }

                                        if (prefs.trackBySemester) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                                            // Quick Presets with FlowRow for complete responsiveness
                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    "Presets:",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                FilterChip(
                                                    selected = false,
                                                    onClick = {
                                                        val start = LocalDate.now().format(DateUtils.isoDateFormatter)
                                                        val end = LocalDate.now().plusMonths(4).format(DateUtils.isoDateFormatter)
                                                        startDateText = start
                                                        endDateText = end
                                                        viewModel.updateSemesterDates(start, end)
                                                    },
                                                    label = { Text("4 Months") }
                                                )
                                                FilterChip(
                                                    selected = false,
                                                    onClick = {
                                                        val start = LocalDate.now().format(DateUtils.isoDateFormatter)
                                                        val end = LocalDate.now().plusMonths(6).format(DateUtils.isoDateFormatter)
                                                        startDateText = start
                                                        endDateText = end
                                                        viewModel.updateSemesterDates(start, end)
                                                    },
                                                    label = { Text("6 Months") }
                                                )
                                                FilterChip(
                                                    selected = false,
                                                    onClick = {
                                                        val now = LocalDate.now()
                                                        val start = LocalDate.of(now.year, 1, 1).format(DateUtils.isoDateFormatter)
                                                        val end = LocalDate.of(now.year, 12, 31).format(DateUtils.isoDateFormatter)
                                                        startDateText = start
                                                        endDateText = end
                                                        viewModel.updateSemesterDates(start, end)
                                                    },
                                                    label = { Text("Full Year") }
                                                )
                                            }

                                            OutlinedTextField(
                                                value = startDateText,
                                                onValueChange = {
                                                    startDateText = it
                                                    viewModel.updateSemesterDates(it, endDateText)
                                                },
                                                label = { Text("Semester Start Date") },
                                                placeholder = { Text("YYYY-MM-DD") },
                                                leadingIcon = { Icon(Icons.Default.CalendarToday, null) },
                                                trailingIcon = {
                                                    IconButton(onClick = { activeDatePickerTarget = "START" }) {
                                                        Icon(Icons.Default.EditCalendar, contentDescription = "Pick start date")
                                                    }
                                                },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth().testTag("settings_semester_start_input")
                                            )

                                            OutlinedTextField(
                                                value = endDateText,
                                                onValueChange = {
                                                    endDateText = it
                                                    viewModel.updateSemesterDates(startDateText, it)
                                                },
                                                label = { Text("Semester End Date") },
                                                placeholder = { Text("YYYY-MM-DD") },
                                                leadingIcon = { Icon(Icons.Default.Event, null) },
                                                trailingIcon = {
                                                    IconButton(onClick = { activeDatePickerTarget = "END" }) {
                                                        Icon(Icons.Default.EditCalendar, contentDescription = "Pick end date")
                                                    }
                                                },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth().testTag("settings_semester_end_input")
                                            )

                                            // Status summary badge
                                            val startParsed = try { LocalDate.parse(startDateText, DateUtils.isoDateFormatter) } catch (e: Exception) { null }
                                            val endParsed = try { LocalDate.parse(endDateText, DateUtils.isoDateFormatter) } catch (e: Exception) { null }
                                            if (startParsed != null && endParsed != null && !endParsed.isBefore(startParsed)) {
                                                val totalDays = java.time.temporal.ChronoUnit.DAYS.between(startParsed, endParsed) + 1
                                                val today = LocalDate.now()
                                                val statusText = when {
                                                    today.isBefore(startParsed) -> "Semester starts in ${java.time.temporal.ChronoUnit.DAYS.between(today, startParsed)} days"
                                                    today.isAfter(endParsed) -> "Semester ended ${java.time.temporal.ChronoUnit.DAYS.between(endParsed, today)} days ago"
                                                    else -> "Semester is active (Day ${java.time.temporal.ChronoUnit.DAYS.between(startParsed, today) + 1} of $totalDays)"
                                                }

                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Info,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Text(
                                                            text = "$statusText • $totalDays days total",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            fontWeight = FontWeight.Medium,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Holidays & Breaks Card
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                                    modifier = Modifier.size(38.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Default.BeachAccess,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                                    Text(
                                                        "Holidays & Breaks",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        "Single days or date ranges",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                FilledTonalButton(
                                                    onClick = {
                                                        holidayDialogInitialHoliday = null
                                                        showHolidayDialog = true
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                    modifier = Modifier.testTag("settings_add_holiday_btn")
                                                ) {
                                                    Icon(
                                                        Icons.Default.Add,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Add", fontWeight = FontWeight.SemiBold)
                                                }
                                                CircleInfoButton(
                                                    expanded = showHolidayCardInfo,
                                                    onClick = { showHolidayCardInfo = !showHolidayCardInfo },
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    contentDescriptionText = "Holiday info"
                                                )
                                            }
                                        }

                                        ExpandableInfoCallout(
                                            visible = showHolidayCardInfo,
                                            text = "During holidays (including start date, end date, and dates between), class notifications & auto check-in pause and classes are not counted as Present or Absent.",
                                            accentColor = MaterialTheme.colorScheme.secondary
                                        )

                                        if (holidays.isEmpty()) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "No holidays added yet.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(12.dp)
                                                )
                                            }
                                        } else {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                holidays.sortedBy { it.date }.forEach { holiday ->
                                                    val effectiveEnd = holiday.effectiveEndDate()
                                                    val rangeLabel = if (holiday.date == effectiveEnd) {
                                                        DateUtils.formatDateToHuman(holiday.date)
                                                    } else {
                                                        "${DateUtils.formatDateToHuman(holiday.date)} – ${DateUtils.formatDateToHuman(effectiveEnd)}"
                                                    }
                                                    val startLocal = DateUtils.parseDateOrNull(holiday.date)
                                                    val endLocal = DateUtils.parseDateOrNull(effectiveEnd)
                                                    val daysCount = if (startLocal != null && endLocal != null && !endLocal.isBefore(startLocal)) {
                                                        java.time.temporal.ChronoUnit.DAYS.between(startLocal, endLocal) + 1
                                                    } else 1L

                                                    Surface(
                                                        shape = RoundedCornerShape(14.dp),
                                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                                                        border = BorderStroke(
                                                            1.dp,
                                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)
                                                        ),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Column(
                                                                modifier = Modifier.weight(1f),
                                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                                            ) {
                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                                ) {
                                                                    Text(
                                                                        text = holiday.title,
                                                                        style = MaterialTheme.typography.titleSmall,
                                                                        fontWeight = FontWeight.Bold,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis,
                                                                        modifier = Modifier.weight(1f, fill = false)
                                                                    )
                                                                    Surface(
                                                                        shape = RoundedCornerShape(6.dp),
                                                                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                                                                    ) {
                                                                        Text(
                                                                            text = "${daysCount}d",
                                                                            fontSize = 10.sp,
                                                                            fontWeight = FontWeight.Bold,
                                                                            color = MaterialTheme.colorScheme.secondary,
                                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                        )
                                                                    }
                                                                }
                                                                Text(
                                                                    text = rangeLabel,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.secondary,
                                                                    fontWeight = FontWeight.Medium
                                                                )
                                                                if (holiday.notes.isNotBlank()) {
                                                                    Text(
                                                                        text = holiday.notes,
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                        maxLines = 2,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            }
                                                            IconButton(
                                                                onClick = {
                                                                    holidayDialogInitialHoliday = holiday
                                                                    showHolidayDialog = true
                                                                },
                                                                modifier = Modifier.size(34.dp)
                                                            ) {
                                                                Icon(
                                                                    Icons.Default.Edit,
                                                                    contentDescription = "Edit Holiday",
                                                                    tint = MaterialTheme.colorScheme.secondary,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                            IconButton(
                                                                onClick = { holidayToDelete = holiday },
                                                                modifier = Modifier.size(34.dp)
                                                            ) {
                                                                Icon(
                                                                    Icons.Default.Delete,
                                                                    contentDescription = "Delete Holiday",
                                                                    tint = MaterialTheme.colorScheme.error,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Location-Based Auto-Attendance Card
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    modifier = Modifier.size(38.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Default.LocationOn,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                                    Text("Location Auto-Attendance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                    val batteryLabel = when (prefs.autoAttendanceBatteryMode) {
                                                        "POWER_SAVER" -> "Battery Saver"
                                                        "HIGH_ACCURACY" -> "High Accuracy"
                                                        else -> "Smart Adaptive"
                                                    }
                                                    val timingLabel = when (prefs.autoAttendanceCheckTiming) {
                                                        "START_OF_CLASS" -> "Start"
                                                        "MID_CLASS" -> "Mid"
                                                        "END_OF_CLASS" -> "End"
                                                        else -> "Full Class"
                                                    }
                                                    Text(
                                                        if (prefs.autoAttendanceEnabled) "Marks after ${prefs.autoAttendanceDwellMinutes}m ($timingLabel) • $batteryLabel"
                                                        else "Off — Manual attendance marking only",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            Switch(
                                                checked = prefs.autoAttendanceEnabled,
                                                onCheckedChange = { enabled ->
                                                    viewModel.updateAutoAttendanceEnabled(enabled)
                                                    coroutineScope.launch { AutoAttendanceScheduler.scheduleForToday(context) }
                                                    if (enabled && !LocationHelper.hasLocationPermission(context)) {
                                                        locationPermissionLauncher.launch(
                                                            arrayOf(
                                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                                            )
                                                        )
                                                    }
                                                }
                                            )
                                        }

                                        if (prefs.autoAttendanceEnabled) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                                            // Permission & Battery Status Info (refreshes automatically on ON_RESUME)
                                            val hasPermission = remember(locationPermissionRefreshTrigger, currentSection) {
                                                LocationHelper.hasLocationPermission(context)
                                            }
                                            val hasBgPermission = remember(locationPermissionRefreshTrigger, currentSection) {
                                                LocationHelper.hasBackgroundLocationPermission(context)
                                            }
                                            val isBatteryUnrestricted = remember(locationPermissionRefreshTrigger, currentSection) {
                                                LocationHelper.isIgnoringBatteryOptimizations(context)
                                            }

                                            val openAppDetailsSettings: () -> Unit = {
                                                val intent = Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.fromParts("package", context.packageName, null)
                                                )
                                                try { context.startActivity(intent) } catch (_: Exception) {}
                                            }

                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (hasPermission) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                                            else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (hasPermission) Icons.Default.GpsFixed else Icons.Default.GpsOff,
                                                            contentDescription = null,
                                                            tint = if (hasPermission) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = if (hasPermission) {
                                                                    if (hasBgPermission) "Location Permission: All the time"
                                                                    else "Location Permission: While in Use"
                                                                } else {
                                                                    "Location Permission Required"
                                                                },
                                                                fontWeight = FontWeight.Bold,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = if (hasPermission) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                                                            )
                                                            Text(
                                                                text = if (hasPermission) {
                                                                    if (hasBgPermission) "Checks only inside scheduled class windows for minimal battery drain."
                                                                    else "Works while app is open; allow 'All the time' in App Info for closed-app checks."
                                                                } else {
                                                                    "Grant permission so AttendSmartly can verify classroom arrival."
                                                                },
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        if (!hasPermission) {
                                                            TextButton(
                                                                onClick = {
                                                                    locationPermissionLauncher.launch(
                                                                        arrayOf(
                                                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                                                        )
                                                                    )
                                                                }
                                                            ) {
                                                                Text("Grant")
                                                            }
                                                        } else if (!hasBgPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                                            TextButton(
                                                                onClick = {
                                                                    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                                                                        locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                                                                    } else {
                                                                        openAppDetailsSettings()
                                                                    }
                                                                }
                                                            ) {
                                                                Text("Allow")
                                                            }
                                                        }
                                                    }
                                                }

                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (isBatteryUnrestricted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isBatteryUnrestricted) Icons.Default.BatteryChargingFull else Icons.Default.BatteryAlert,
                                                            contentDescription = null,
                                                            tint = if (isBatteryUnrestricted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = if (isBatteryUnrestricted) "Battery: Unrestricted" else "Battery: Optimized / Restricted",
                                                                fontWeight = FontWeight.Bold,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Text(
                                                                text = if (isBatteryUnrestricted) {
                                                                    "Exact class-window alarms can wake reliably even when the app is closed."
                                                                } else {
                                                                    "Set App Battery usage to Unrestricted in Settings so scheduled checks aren't delayed."
                                                                },
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        if (!isBatteryUnrestricted) {
                                                            TextButton(onClick = openAppDetailsSettings) {
                                                                Text("Settings")
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            // Default Check-In Timing (Start / Mid / End / Full Class)
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = "Default Check-In Timing:",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                FlowRow(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    listOf(
                                                        "FULL_CLASS" to "Full Class",
                                                        "START_OF_CLASS" to "Start",
                                                        "MID_CLASS" to "Mid Class",
                                                        "END_OF_CLASS" to "End"
                                                    ).forEach { (timing, label) ->
                                                        val selected = prefs.autoAttendanceCheckTiming == timing
                                                        FilterChip(
                                                            selected = selected,
                                                            onClick = {
                                                                viewModel.updateAutoAttendanceCheckTiming(timing)
                                                                coroutineScope.launch { AutoAttendanceScheduler.scheduleForToday(context) }
                                                            },
                                                            label = { Text(label) },
                                                            leadingIcon = if (selected) {
                                                                { Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) }
                                                            } else null
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = when (prefs.autoAttendanceCheckTiming) {
                                                        "START_OF_CLASS" -> "Checks the first ${prefs.autoAttendanceDwellMinutes}m of class (bounded by class start & end)."
                                                        "MID_CLASS" -> "Checks a ${prefs.autoAttendanceDwellMinutes}m window centered at mid-class (bounded by class hours)."
                                                        "END_OF_CLASS" -> "Checks the final ${prefs.autoAttendanceDwellMinutes}m before class ends (bounded by class hours)."
                                                        else -> "Allows auto check-in anytime during scheduled class hours (slots can override with a custom window)."
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            // Default Dwell Duration Requirement
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = "Default Required Stay Duration:",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = "Individual classes can also set a specific time window (e.g. 10:00–10:10) in Timetable.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                FlowRow(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    listOf(3, 5, 10, 15, 20).forEach { mins ->
                                                        val selected = prefs.autoAttendanceDwellMinutes == mins
                                                        FilterChip(
                                                            selected = selected,
                                                            onClick = {
                                                                viewModel.updateAutoAttendanceDwellMinutes(mins)
                                                                coroutineScope.launch { AutoAttendanceScheduler.scheduleForToday(context) }
                                                            },
                                                            label = { Text("${mins}m") },
                                                            leadingIcon = if (selected) {
                                                                { Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) }
                                                            } else null
                                                        )
                                                    }
                                                }
                                            }

                                            // Battery Optimization Mode
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = "Location Battery Optimization:",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                FlowRow(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    listOf(
                                                        "ADAPTIVE" to "Smart Adaptive",
                                                        "POWER_SAVER" to "Battery Saver",
                                                        "HIGH_ACCURACY" to "High Accuracy"
                                                    ).forEach { (mode, label) ->
                                                        val selected = prefs.autoAttendanceBatteryMode == mode
                                                        FilterChip(
                                                            selected = selected,
                                                            onClick = {
                                                                viewModel.updateAutoAttendanceBatteryMode(mode)
                                                                coroutineScope.launch { AutoAttendanceScheduler.scheduleForToday(context) }
                                                            },
                                                            label = { Text(label) },
                                                            leadingIcon = if (selected) {
                                                                { Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) }
                                                            } else null
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = when (prefs.autoAttendanceBatteryMode) {
                                                        "POWER_SAVER" -> "Uses Wi-Fi & cell towers only during class check windows — never wakes GPS."
                                                        "HIGH_ACCURACY" -> "Uses GPS during class check windows for strictest room precision."
                                                        else -> "Checks only during scheduled windows; uses Wi-Fi/cell first and wakes GPS only near campus."
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            // Default range radius selector
                                            ClassroomRadiusSelector(
                                                selectedRadiusMeters = prefs.autoAttendanceRadiusMeters,
                                                onRadiusSelected = { viewModel.updateAutoAttendanceRadiusMeters(it) },
                                                title = "Default Classroom Range Radius:"
                                            )
                                        }
                                    }
                                }
                            }

                            SettingsSection.NOTIFICATIONS -> {
                                // 2. NOTIFICATIONS & ALERTS
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    modifier = Modifier.size(38.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Default.NotificationsActive,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                                    Text("Class Reminders", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                                    Text(
                                                        "Receive alerts before upcoming classes",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            Switch(
                                                checked = prefs.notificationsEnabled,
                                                onCheckedChange = { enabled ->
                                                    if (enabled && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                                        if (androidx.core.content.ContextCompat.checkSelfPermission(
                                                                context,
                                                                android.Manifest.permission.POST_NOTIFICATIONS
                                                            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                                        ) {
                                                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                                        } else {
                                                            viewModel.updateNotificationsEnabled(true)
                                                        }
                                                    } else {
                                                        viewModel.updateNotificationsEnabled(enabled)
                                                    }
                                                },
                                                modifier = Modifier.testTag("settings_notifications_switch")
                                            )
                                        }

                                        AnimatedVisibility(visible = prefs.notificationsEnabled) {
                                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        modifier = Modifier.weight(1f),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(10.dp),
                                                            color = if (prefs.notificationSound) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                            modifier = Modifier.size(38.dp)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    if (prefs.notificationSound) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeMute,
                                                                    contentDescription = null,
                                                                    tint = if (prefs.notificationSound) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    modifier = Modifier.size(20.dp)
                                                                )
                                                            }
                                                        }
                                                        Column(modifier = Modifier.weight(1f, fill = false)) {
                                                            Text("Alert Sound", fontWeight = FontWeight.SemiBold)
                                                            Text("Play notification audio chime", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Switch(
                                                        checked = prefs.notificationSound,
                                                        onCheckedChange = { viewModel.updateNotificationSound(it) }
                                                    )
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        modifier = Modifier.weight(1f),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(10.dp),
                                                            color = if (prefs.notificationVibrate) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                            modifier = Modifier.size(38.dp)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    Icons.Default.Vibration,
                                                                    contentDescription = null,
                                                                    tint = if (prefs.notificationVibrate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    modifier = Modifier.size(20.dp)
                                                                )
                                                            }
                                                        }
                                                        Column(modifier = Modifier.weight(1f, fill = false)) {
                                                            Text("Alert Vibration", fontWeight = FontWeight.SemiBold)
                                                            Text("Vibrate on reminder alert", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Switch(
                                                        checked = prefs.notificationVibrate,
                                                        onCheckedChange = { viewModel.updateNotificationVibrate(it) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            SettingsSection.APPEARANCE -> {
                                // 3. APPEARANCE & THEME
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Default.Palette,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text("Theme Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "Choose your preferred visual appearance",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        // Responsive 3-option Theme Cards
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            listOf(
                                                Triple("SYSTEM", "System", Icons.Default.BrightnessAuto),
                                                Triple("LIGHT", "Light", Icons.Default.LightMode),
                                                Triple("DARK", "Dark", Icons.Default.DarkMode)
                                            ).forEach { (mode, label, icon) ->
                                                val isSelected = (prefs.themeMode == mode)
                                                Card(
                                                    onClick = { viewModel.updateThemeMode(mode) },
                                                    colors = CardDefaults.cardColors(
                                                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                                    ),
                                                    border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 12.dp, horizontal = 4.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Icon(
                                                            icon,
                                                            contentDescription = null,
                                                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(22.dp)
                                                        )
                                                        Text(
                                                            label,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                                        // Theme Color Style
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Default.ColorLens,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text("Theme Color Scheme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "Select how the app color palette is generated",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        // 3-Option Color Style Selector (Dynamic / Default / Custom)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            val styles = listOf(
                                                Triple("DYNAMIC", "Dynamic", Icons.Default.Wallpaper),
                                                Triple("DEFAULT", "Default", Icons.Default.InvertColors),
                                                Triple("CUSTOM", "Custom", Icons.Default.Palette)
                                            )
                                            styles.forEach { (style, label, icon) ->
                                                val isSelected = (prefs.themeColorStyle == style)
                                                Card(
                                                    onClick = { viewModel.updateThemeColorStyle(style) },
                                                    colors = CardDefaults.cardColors(
                                                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                                    ),
                                                    border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 10.dp, horizontal = 4.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            icon,
                                                            contentDescription = null,
                                                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                        Text(
                                                            label,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Custom Color Palette Controls
                                        AnimatedVisibility(visible = prefs.themeColorStyle == "CUSTOM") {
                                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        "Curated Seed Palettes",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    TextButton(
                                                        onClick = { showCustomColorDialog = true },
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                    ) {
                                                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("Custom Hex", fontSize = 12.sp)
                                                    }
                                                }

                                                // 12 Curated Preset Swatches
                                                FlowRow(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    PresetThemeColors.forEach { preset ->
                                                        val isSelected = prefs.customThemeColor.equals(preset.hex, ignoreCase = true)
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = preset.color,
                                                            modifier = Modifier
                                                                .size(40.dp)
                                                                .clip(CircleShape)
                                                                .clickable { viewModel.updateCustomThemeColor(preset.hex) },
                                                            border = if (isSelected) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null
                                                        ) {
                                                            if (isSelected) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Icon(
                                                                        Icons.Default.Check,
                                                                        contentDescription = preset.name,
                                                                        tint = Color.White,
                                                                        modifier = Modifier.size(20.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }

                                                    // Custom Picker Trigger Swatch
                                                    val isNonPreset = PresetThemeColors.none { it.hex.equals(prefs.customThemeColor, ignoreCase = true) }
                                                    val customColorObj = parseColorHex(prefs.customThemeColor) ?: MaterialTheme.colorScheme.primary
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = if (isNonPreset) customColorObj else MaterialTheme.colorScheme.surfaceVariant,
                                                        modifier = Modifier
                                                            .size(40.dp)
                                                            .clip(CircleShape)
                                                            .clickable { showCustomColorDialog = true },
                                                        border = if (isNonPreset) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                if (isNonPreset) Icons.Default.Check else Icons.Default.Colorize,
                                                                contentDescription = "Pick custom color",
                                                                tint = if (isNonPreset) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }
                                                    }
                                                }

                                                // Live Theme Palette Preview Bar
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(
                                                            "Seed: ${prefs.customThemeColor.uppercase()}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        ) {}
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MaterialTheme.colorScheme.primaryContainer,
                                                            modifier = Modifier.size(20.dp)
                                                        ) {}
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MaterialTheme.colorScheme.secondary,
                                                            modifier = Modifier.size(20.dp)
                                                        ) {}
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MaterialTheme.colorScheme.tertiary,
                                                            modifier = Modifier.size(20.dp)
                                                        ) {}
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            SettingsSection.AI_OCR -> {
                                // 4. AI & TIMETABLE OCR
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Default.AutoAwesome,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text("Gemini AI OCR Scanner", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "Extracts schedule data from timetable photos",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        Text(
                                            text = "AttendSmartly uses Google Gemini to read college timetable charts from your gallery or camera. Provide your free Gemini API key below.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        OutlinedTextField(
                                            value = apiKeyText,
                                            onValueChange = {
                                                apiKeyText = it
                                                viewModel.updateGeminiApiKey(it)
                                            },
                                            label = { Text("Gemini API Key") },
                                            placeholder = { Text("AIzaSy...") },
                                            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                                            trailingIcon = {
                                                IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                                                    Icon(
                                                        imageVector = if (apiKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                        contentDescription = if (apiKeyVisible) "Hide API key" else "Show API key"
                                                    )
                                                }
                                            },
                                            visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth().testTag("settings_gemini_api_key_input")
                                        )

                                        Button(
                                            onClick = {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey"))
                                                try { context.startActivity(intent) } catch (_: Exception) {}
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Get Free API Key (Google AI Studio)", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }

                            SettingsSection.DATA_BACKUP -> {
                                // 5. DATA MANAGEMENT & BACKUPS
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Default.Storage,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text("Backup & Export", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "Manage local data files, snapshots and reports",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        if (isBackupBusy) {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        }

                                        Button(
                                            onClick = { exportBackupLauncher.launch("AttendSmartly_backup.json") },
                                            enabled = !isBackupBusy,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.Upload, null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Export JSON Backup", fontWeight = FontWeight.SemiBold)
                                        }

                                        OutlinedButton(
                                            onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) },
                                            enabled = !isBackupBusy,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Restore JSON Backup", fontWeight = FontWeight.SemiBold)
                                        }

                                        OutlinedButton(
                                            onClick = { exportCsvLauncher.launch("AttendSmartly_detailed_report_${DateUtils.todayIso()}.csv") },
                                            enabled = !isBackupBusy,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.TableChart, null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Export Detailed Report (CSV)", fontWeight = FontWeight.SemiBold)
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                                        // Reset Data options
                                        Text("Reset Data", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                                        Button(
                                            onClick = { showClearDataConfirm = true },
                                            enabled = !isBackupBusy,
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.DeleteForever, null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Clear All App Data", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }

                            SettingsSection.ABOUT -> {
                                // 6. ABOUT & UPDATES
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        // App Header & Version Banner (Responsive)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(52.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Default.School,
                                                        contentDescription = "AttendSmartly",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(28.dp)
                                                    )
                                                }
                                            }

                                            Column(modifier = Modifier.weight(1f)) {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "AttendSmartly",
                                                        style = MaterialTheme.typography.titleLarge,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = MaterialTheme.colorScheme.secondaryContainer
                                                    ) {
                                                        Text(
                                                            text = "Open Source",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = "Licensed under GNU GPL-3.0",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        Text(
                                            text = "Track classes, calculate safe bunks, and manage college timetables with 100% offline privacy.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                                        // Update Checker & Releases Section
                                        Text("App Updates & Releases", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Button(
                                                onClick = {
                                                    viewModel.checkForUpdates(BuildConfig.VERSION_NAME) { result ->
                                                        result.onSuccess { info ->
                                                            if (info != null && info.isUpdateAvailable) {
                                                                updateReleaseInfo = info
                                                            } else {
                                                                Toast.makeText(context, "You are using the latest version (v${BuildConfig.VERSION_NAME})! ✨", Toast.LENGTH_SHORT).show()
                                                            }
                                                        }.onFailure { err ->
                                                            Toast.makeText(context, "Failed to check for updates: ${err.message}", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                },
                                                enabled = !isCheckingUpdate,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("settings_check_update_btn"),
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(vertical = 12.dp, horizontal = 16.dp)
                                            ) {
                                                if (isCheckingUpdate) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(18.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.onPrimary
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Text("Checking for Updates...")
                                                } else {
                                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text("Check for Updates", fontWeight = FontWeight.SemiBold)
                                                }
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/agupta07505/AttendSmartly/releases"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(vertical = 12.dp, horizontal = 16.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text("Releases & Changelog", fontWeight = FontWeight.SemiBold)
                                            }
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                                        // Contact Developer Section (Responsive 2x2 Grid)
                                        Text("Developer & Connect", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FilledTonalButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/agupta07505"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                modifier = Modifier.weight(1f).testTag("settings_github_btn"),
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp)
                                            ) {
                                                Icon(painter = painterResource(R.drawable.ic_github), contentDescription = "GitHub", modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("GitHub", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }

                                            FilledTonalButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.linkedin.com/in/agupta07505"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                modifier = Modifier.weight(1f).testTag("settings_linkedin_btn"),
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp)
                                            ) {
                                                Icon(painter = painterResource(R.drawable.ic_linkedin), contentDescription = "LinkedIn", modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("LinkedIn", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FilledTonalButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/agupta07505"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                modifier = Modifier.weight(1f).testTag("settings_instagram_btn"),
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp)
                                            ) {
                                                Icon(painter = painterResource(R.drawable.ic_instagram), contentDescription = "Instagram", modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Instagram", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }

                                            FilledTonalButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:agupta.07505@gmail.com"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                modifier = Modifier.weight(1f).testTag("settings_email_btn"),
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp)
                                            ) {
                                                Icon(imageVector = Icons.Default.Email, contentDescription = "Email", modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Email", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                                        // Community & Legal (Responsive 2-column FlowRow)
                                        Text("Community & Legal", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            maxItemsInEachRow = 3
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/agupta07505/AttendSmartly/issues/new?template=app_review.md"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)
                                            ) {
                                                Icon(Icons.Default.Star, contentDescription = "Review", modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Review", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/agupta07505/AttendSmartly/issues/new?template=bug_report.md"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)
                                            ) {
                                                Icon(Icons.Default.BugReport, contentDescription = "Report", modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Bug Report", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/agupta07505/AttendSmartly/issues/new?template=feature_request.md"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)
                                            ) {
                                                Icon(Icons.Default.Lightbulb, contentDescription = "Feature", modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Feature Request", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/agupta07505/AttendSmartly/blob/main/LICENSE"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)
                                            ) {
                                                Icon(Icons.Default.Info, contentDescription = "License", modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("GPL-3.0 License", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/agupta07505/AttendSmartly/blob/main/PRIVACY.md"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)
                                            ) {
                                                Icon(Icons.Default.Security, contentDescription = "Privacy", modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Privacy Policy", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/agupta07505/AttendSmartly/blob/main/TERMS.md"))
                                                    try { context.startActivity(intent) } catch (_: Exception) {}
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp)
                                            ) {
                                                Icon(Icons.Default.Description, contentDescription = "Terms", modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Terms of Service", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(
                            modifier = Modifier
                                .navigationBarsPadding()
                                .height(12.dp)
                        )
                    }
                }
            }
        }
    }


    if (showClearDataConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDataConfirm = false },
            title = { Text("Clear All App Data?") },
            text = { Text("Are you sure? This will delete all subjects, timetables, and attendance records permanently.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllData {
                            Toast.makeText(context, "All data cleared", Toast.LENGTH_SHORT).show()
                        }
                        showClearDataConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Clear Everything") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataConfirm = false }) { Text("Cancel") }
            }
        )
    }

    // Native DatePicker Modal for Semester Start & End Dates
    activeDatePickerTarget?.let { target ->
        val currentStr = if (target == "START") startDateText else endDateText
        val initialLocalDate = try {
            LocalDate.parse(currentStr, DateUtils.isoDateFormatter)
        } catch (e: Exception) {
            LocalDate.now()
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialLocalDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { activeDatePickerTarget = null },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        val formatted = picked.format(DateUtils.isoDateFormatter)
                        if (target == "START") {
                            startDateText = formatted
                            viewModel.updateSemesterDates(formatted, endDateText)
                        } else {
                            endDateText = formatted
                            viewModel.updateSemesterDates(startDateText, formatted)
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

    updateReleaseInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { updateReleaseInfo = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.NewReleases, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("New Version Available!", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "Latest: ${info.tagName} • Installed: v${BuildConfig.VERSION_NAME}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    if (info.body.isNotBlank()) {
                        Text("Release Notes & Changelog:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = info.body,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(10.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val downloadTarget = info.apkAsset?.downloadUrl?.ifBlank { null } ?: info.htmlUrl
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadTarget))
                        try { context.startActivity(intent) } catch (_: Exception) {}
                        updateReleaseInfo = null
                    }
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (info.apkAsset != null) "Download APK" else "View Release")
                }
            },
            dismissButton = {
                TextButton(onClick = { updateReleaseInfo = null }) {
                    Text("Later")
                }
            }
        )
    }

    if (showCustomColorDialog) {
        var hexInput by remember { mutableStateOf(prefs.customThemeColor.ifBlank { "#6750A4" }) }
        val parsedColor = remember(hexInput) { parseColorHex(hexInput) }
        val isValidHex = parsedColor != null

        AlertDialog(
            onDismissRequest = { showCustomColorDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.ColorLens, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Custom Theme Color", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        "Enter any HEX color code or tap a swatch to generate a dynamic Material 3 color scheme:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { input ->
                            hexInput = if (!input.startsWith("#") && input.isNotBlank()) "#$input" else input
                        },
                        label = { Text("Color HEX Code") },
                        placeholder = { Text("#6750A4") },
                        leadingIcon = {
                            Surface(
                                shape = CircleShape,
                                color = parsedColor ?: MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .size(24.dp)
                                    .padding(2.dp)
                            ) {}
                        },
                        isError = !isValidHex && hexInput.isNotBlank(),
                        supportingText = {
                            if (!isValidHex && hexInput.isNotBlank()) {
                                Text("Please enter a valid HEX code (e.g. #00639B or #E91E63)", color = MaterialTheme.colorScheme.error)
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Quick Swatches
                    Text("Quick Accent Swatches", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "#E91E63", "#9C27B0", "#673AB7", "#3F51B5",
                            "#2196F3", "#00BCD4", "#009688", "#4CAF50",
                            "#8BC34A", "#FF9800", "#FF5722", "#795548"
                        ).forEach { swatchHex ->
                            val swatchColor = parseColorHex(swatchHex) ?: Color.Gray
                            Surface(
                                shape = CircleShape,
                                color = swatchColor,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .clickable { hexInput = swatchHex },
                                border = if (hexInput.equals(swatchHex, ignoreCase = true)) BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface) else null
                            ) {
                                if (hexInput.equals(swatchHex, ignoreCase = true)) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isValidHex) {
                            viewModel.updateCustomThemeColor(hexInput)
                            showCustomColorDialog = false
                        }
                    },
                    enabled = isValidHex
                ) {
                    Text("Apply Theme")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomColorDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showHolidayDialog) {
        AddEditHolidayDialog(
            initialHoliday = holidayDialogInitialHoliday,
            onConfirm = { holiday ->
                val isUpdate = holidayDialogInitialHoliday != null
                val previouslyCoveredToday = holidayDialogInitialHoliday?.coversDate(DateUtils.todayIso()) == true
                viewModel.saveHoliday(holiday) {
                    val coversTodayNow = holiday.coversDate(DateUtils.todayIso())
                    if (coversTodayNow || previouslyCoveredToday) {
                        coroutineScope.launch {
                            AutoAttendanceScheduler.scheduleForToday(context)
                        }
                    }
                    Toast.makeText(
                        context,
                        if (isUpdate) "Holiday updated" else "Holiday saved",
                        Toast.LENGTH_SHORT
                    ).show()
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
                Text("Remove '${hol.title}' ($dateSummary)? Notifications and regular class attendance tracking will resume.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val coveredToday = hol.coversDate(DateUtils.todayIso())
                        viewModel.deleteHoliday(hol.id) {
                            if (coveredToday) {
                                coroutineScope.launch {
                                    AutoAttendanceScheduler.scheduleForToday(context)
                                }
                            }
                        }
                        holidayToDelete = null
                        Toast.makeText(context, "Holiday removed", Toast.LENGTH_SHORT).show()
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
private fun SettingsSectionCard(
    section: SettingsSection,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("settings_section_${section.name.lowercase()}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = section.icon,
                        contentDescription = section.title,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (section.badge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = section.badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = section.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Open",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
