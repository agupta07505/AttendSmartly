/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.screens.subjects

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.domain.calculator.AttendanceCalculator
import com.agupta07505.attendsmartly.domain.model.SubjectType
import com.agupta07505.attendsmartly.ui.theme.SubjectPalette
import com.agupta07505.attendsmartly.util.LocationHelper
import kotlinx.coroutines.launch

private fun formatColorToHex(colorVal: Long): String {
    val argb = colorVal.toInt()
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return String.format("#%02X%02X%02X", r, g, b)
}

private fun parseHexToColor(hex: String): Long? {
    val cleaned = hex.trim().removePrefix("#")
    return try {
        when (cleaned.length) {
            6 -> {
                val rgb = cleaned.toLong(16)
                0xFF000000L or rgb
            }
            8 -> {
                cleaned.toLong(16)
            }
            else -> null
        }
    } catch (e: Exception) {
        null
    }
}

private fun colorFromHue(hue: Float): Color {
    val hsv = floatArrayOf(hue.coerceIn(0f, 360f), 0.85f, 0.90f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditSubjectDialog(
    initialSubject: SubjectEntity? = null,
    onSave: (SubjectEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialSubject?.name ?: "") }
    var code by remember { mutableStateOf(initialSubject?.code ?: "") }
    var type by remember { mutableStateOf(initialSubject?.type ?: SubjectType.LECTURE.displayName) }
    var teacherName by remember { mutableStateOf(initialSubject?.teacherName ?: "") }
    var room by remember { mutableStateOf(initialSubject?.room ?: "") }
    var selectedColor by remember { mutableStateOf(initialSubject?.colorValue ?: SubjectPalette.first().toArgb().toLong()) }

    var hexInputText by remember { mutableStateOf(formatColorToHex(selectedColor)) }
    var currentHue by remember {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(selectedColor.toInt(), hsv)
        mutableFloatStateOf(hsv[0])
    }

    var durationMinutesText by remember { mutableStateOf((initialSubject?.defaultSessionDurationMinutes ?: 120).toString()) }
    var unitMinutesText by remember { mutableStateOf((initialSubject?.attendanceUnitMinutes ?: 60).toString()) }
    var targetText by remember { mutableStateOf((initialSubject?.targetPercentage ?: 75.0).toString()) }

    var showTypeDropdown by remember { mutableStateOf(false) }

    var latitude by remember { mutableStateOf(initialSubject?.latitude) }
    var longitude by remember { mutableStateOf(initialSubject?.longitude) }
    var radiusMeters by remember { mutableIntStateOf(initialSubject?.locationRadiusMeters ?: 50) }
    var isFetchingLocation by remember { mutableStateOf(false) }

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
                    latitude = loc.latitude
                    longitude = loc.longitude
                }
                isFetchingLocation = false
            }
        }
    }

    val typesList = SubjectType.values().map { it.displayName }

    val computedUnits = remember(durationMinutesText, unitMinutesText) {
        val dur = durationMinutesText.toIntOrNull() ?: 60
        val unitMins = unitMinutesText.toIntOrNull() ?: 60
        AttendanceCalculator.calculateAttendanceUnits(dur, unitMins)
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
                            color = Color(selectedColor.toInt()).copy(alpha = 0.2f)
                        ) {
                            Icon(
                                Icons.Default.Book,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(24.dp),
                                tint = Color(selectedColor.toInt())
                            )
                        }
                        Column {
                            Text(
                                text = if (initialSubject == null) "Add New Subject" else "Edit Subject",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Subject details, color, and attendance unit rules",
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
                    // Name Input
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Subject Name*") },
                        placeholder = { Text("Database Management Systems") },
                        leadingIcon = { Icon(Icons.Default.Book, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("subject_name_input")
                    )

                    // Code Input
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("Subject Code") },
                        placeholder = { Text("CS301") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Subject Type Dropdown
                    ExposedDropdownMenuBox(
                        expanded = showTypeDropdown,
                        onExpandedChange = { showTypeDropdown = it }
                    ) {
                        OutlinedTextField(
                            value = type,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Subject Type") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showTypeDropdown) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                                .fillMaxWidth()
                        )

                        ExposedDropdownMenu(
                            expanded = showTypeDropdown,
                            onDismissRequest = { showTypeDropdown = false }
                        ) {
                            typesList.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t) },
                                    onClick = {
                                        type = t
                                        showTypeDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    // Color Selection Section
                    Text(
                        text = "Subject Color Theme",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SubjectPalette.forEach { color ->
                            val colorVal = color.toArgb().toLong()
                            val isSelected = selectedColor == colorVal
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        selectedColor = colorVal
                                        hexInputText = formatColorToHex(colorVal)
                                        val hsv = FloatArray(3)
                                        android.graphics.Color.colorToHSV(colorVal.toInt(), hsv)
                                        currentHue = hsv[0]
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Custom Color Selector Bar & Hex Input
                    Text(
                        text = "Custom Color Selector Bar",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val rainbowGradient = remember {
                        Brush.horizontalGradient(
                            listOf(
                                Color.Red,
                                Color.Yellow,
                                Color.Green,
                                Color.Cyan,
                                Color.Blue,
                                Color.Magenta,
                                Color.Red
                            )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(rainbowGradient)
                    )

                    Slider(
                        value = currentHue,
                        onValueChange = { newHue ->
                            currentHue = newHue
                            val newColor = colorFromHue(newHue)
                            val colorVal = newColor.toArgb().toLong()
                            selectedColor = colorVal
                            hexInputText = formatColorToHex(colorVal)
                        },
                        valueRange = 0f..360f,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color(selectedColor.toInt()))
                                .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        )

                        OutlinedTextField(
                            value = hexInputText,
                            onValueChange = { newText ->
                                hexInputText = newText
                                val parsed = parseHexToColor(newText)
                                if (parsed != null) {
                                    selectedColor = parsed
                                    val hsv = FloatArray(3)
                                    android.graphics.Color.colorToHSV(parsed.toInt(), hsv)
                                    currentHue = hsv[0]
                                }
                            },
                            label = { Text("Custom Color (HEX Code)") },
                            placeholder = { Text("#1E88E5") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Teacher & Room
                    OutlinedTextField(
                        value = teacherName,
                        onValueChange = { teacherName = it },
                        label = { Text("Teacher Name (Optional)") },
                        leadingIcon = { Icon(Icons.Default.Person, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = room,
                        onValueChange = { room = it },
                        label = { Text("Default Classroom / Room (Optional)") },
                        leadingIcon = { Icon(Icons.Default.LocationOn, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Classroom GPS Location & Range (Auto-Attendance)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Classroom GPS Location (Auto-Attendance)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Auto-mark attendance as Present when you stay in the classroom during your configured check-in window.",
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
                                            imageVector = if (latitude != null && longitude != null) Icons.Default.LocationOn else Icons.Default.LocationOff,
                                            contentDescription = null,
                                            tint = if (latitude != null && longitude != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Column {
                                            Text(
                                                text = if (latitude != null && longitude != null) {
                                                    LocationHelper.formatCoordinates(latitude!!, longitude!!)
                                                } else {
                                                    "No classroom location set"
                                                },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (latitude != null && longitude != null) {
                                                Text(
                                                    text = "Detection range: $radiusMeters meters radius",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }

                                    if (latitude != null && longitude != null) {
                                        IconButton(
                                            onClick = {
                                                latitude = null
                                                longitude = null
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Clear Location",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            if (LocationHelper.hasLocationPermission(context)) {
                                                isFetchingLocation = true
                                                coroutineScope.launch {
                                                    val loc = LocationHelper.getCurrentLocation(context)
                                                    if (loc != null) {
                                                        latitude = loc.latitude
                                                        longitude = loc.longitude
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
                                            Text("Getting Current Location...")
                                        } else {
                                            Icon(Icons.Default.MyLocation, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (latitude == null) "Use Current GPS Location" else "Update to Current Location")
                                        }
                                    }
                                }

                                // Range radius selector
                                if (latitude != null && longitude != null) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "Classroom Range Radius:",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            listOf(25, 50, 100, 150).forEach { r ->
                                                val selected = radiusMeters == r
                                                FilterChip(
                                                    selected = selected,
                                                    onClick = { radiusMeters = r },
                                                    label = { Text("${r}m") },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    Text(
                        text = "Attendance Counting Rule",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = durationMinutesText,
                            onValueChange = { durationMinutesText = it },
                            label = { Text("Class Duration (mins)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )

                        OutlinedTextField(
                            value = unitMinutesText,
                            onValueChange = { unitMinutesText = it },
                            label = { Text("1 Unit = (mins)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    ) {
                        Text(
                            text = "Calculated Attendance Units: $computedUnits per class session",
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedTextField(
                        value = targetText,
                        onValueChange = { targetText = it },
                        label = { Text("Target Attendance Percentage (%)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                            val durationMins = durationMinutesText.toIntOrNull() ?: 60
                            val unitMins = unitMinutesText.toIntOrNull() ?: 60
                            val target = targetText.toDoubleOrNull() ?: 75.0

                            val updated = (initialSubject ?: SubjectEntity(name = name.trim())).copy(
                                name = name.trim(),
                                code = code.trim(),
                                type = type,
                                teacherName = teacherName.trim(),
                                room = room.trim(),
                                colorValue = selectedColor,
                                defaultSessionDurationMinutes = durationMins,
                                attendanceUnitMinutes = unitMins,
                                defaultAttendanceUnits = computedUnits,
                                targetPercentage = target,
                                latitude = latitude,
                                longitude = longitude,
                                locationRadiusMeters = radiusMeters,
                                updatedAt = System.currentTimeMillis()
                            )
                            onSave(updated)
                        },
                        enabled = name.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_subject_btn")
                    ) {
                        Text("Save Subject")
                    }
                }
            }
        }
    }
}
