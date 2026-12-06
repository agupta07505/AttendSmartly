/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

val CLASSROOM_RADIUS_PRESETS = listOf(5, 10, 20, 25, 50, 100, 150)
const val MIN_CLASSROOM_RADIUS_METERS = 1
const val MAX_CLASSROOM_RADIUS_METERS = 5000

/**
 * Reusable classroom geofence radius selector supporting tight classroom presets
 * (5m, 10m, 20m, 25m, 50m, 100m, 150m) plus a validated custom radius input (1–5000m).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassroomRadiusSelector(
    selectedRadiusMeters: Int,
    onRadiusSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Classroom Radius",
    compact: Boolean = false
) {
    val focusManager = LocalFocusManager.current
    val isPreset = selectedRadiusMeters in CLASSROOM_RADIUS_PRESETS
    var customMode by remember { mutableStateOf(!isPreset) }
    var customInput by remember {
        mutableStateOf(
            selectedRadiusMeters
                .coerceIn(MIN_CLASSROOM_RADIUS_METERS, MAX_CLASSROOM_RADIUS_METERS)
                .toString()
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedRadiusMeters) {
        if (!isPreset) {
            customMode = true
        }
        val currentParsed = customInput.toIntOrNull()
        if (currentParsed != selectedRadiusMeters) {
            customInput = selectedRadiusMeters
                .coerceIn(MIN_CLASSROOM_RADIUS_METERS, MAX_CLASSROOM_RADIUS_METERS)
                .toString()
            validationError = null
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        Text(
            text = title,
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CLASSROOM_RADIUS_PRESETS.forEach { radius ->
                val selected = !customMode && selectedRadiusMeters == radius
                FilterChip(
                    selected = selected,
                    onClick = {
                        customMode = false
                        validationError = null
                        focusManager.clearFocus()
                        onRadiusSelected(radius)
                    },
                    label = {
                        Text(
                            text = "${radius}m",
                            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }

            FilterChip(
                selected = customMode,
                onClick = {
                    customMode = true
                    customInput = selectedRadiusMeters
                        .coerceIn(MIN_CLASSROOM_RADIUS_METERS, MAX_CLASSROOM_RADIUS_METERS)
                        .toString()
                    validationError = null
                },
                label = {
                    Text(
                        text = if (!isPreset) "Custom (${selectedRadiusMeters}m)" else "Custom",
                        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }

        if (customMode) {
            OutlinedTextField(
                value = customInput,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(4)
                    customInput = digits
                    val parsed = digits.toIntOrNull()
                    when {
                        digits.isEmpty() -> {
                            validationError = "Enter $MIN_CLASSROOM_RADIUS_METERS–${MAX_CLASSROOM_RADIUS_METERS}m"
                        }
                        parsed == null || parsed !in MIN_CLASSROOM_RADIUS_METERS..MAX_CLASSROOM_RADIUS_METERS -> {
                            validationError = "Must be between $MIN_CLASSROOM_RADIUS_METERS and ${MAX_CLASSROOM_RADIUS_METERS}m"
                        }
                        else -> {
                            validationError = null
                            if (parsed != selectedRadiusMeters) {
                                onRadiusSelected(parsed)
                            }
                        }
                    }
                },
                label = { Text("Custom radius (meters)") },
                placeholder = { Text("e.g. 15") },
                suffix = { Text("m") },
                trailingIcon = {
                    if (validationError == null && customInput.isNotEmpty()) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Valid",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                isError = validationError != null,
                supportingText = {
                    Text(
                        text = validationError ?: "Allowed range: $MIN_CLASSROOM_RADIUS_METERS–${MAX_CLASSROOM_RADIUS_METERS}m (applies live)"
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { focusManager.clearFocus() }
                ),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
