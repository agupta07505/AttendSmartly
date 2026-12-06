/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.theme

import androidx.compose.ui.graphics.Color

val PrimaryLight = Color(0xFF6750A4)
val OnPrimaryLight = Color(0xFFFFFFFF)
val PrimaryContainerLight = Color(0xFFEADDFF)
val OnPrimaryContainerLight = Color(0xFF21005D)

val SecondaryLight = Color(0xFF625B71)
val OnSecondaryLight = Color(0xFFFFFFFF)
val SecondaryContainerLight = Color(0xFFE8DEF8)
val OnSecondaryContainerLight = Color(0xFF21005D)

val TertiaryLight = Color(0xFF7D5260)
val OnTertiaryLight = Color(0xFFFFFFFF)
val TertiaryContainerLight = Color(0xFFFFD8E4)
val OnTertiaryContainerLight = Color(0xFF31111D)

val SurfaceLight = Color(0xFFF6F2F7)
val OnSurfaceLight = Color(0xFF1C1B1F)
val SurfaceVariantLight = Color(0xFFF3F0F5)
val OnSurfaceVariantLight = Color(0xFF49454F)

val OutlineLight = Color(0xFFCAC4D0)
val OutlineVariantLight = Color(0xFFE6E1E5)

// Dark Palette
val PrimaryDark = Color(0xFFD0BCFF)
val OnPrimaryDark = Color(0xFF381E72)
val PrimaryContainerDark = Color(0xFF4F378B)
val OnPrimaryContainerDark = Color(0xFFEADDFF)

val SecondaryDark = Color(0xFFCCC2DC)
val OnSecondaryDark = Color(0xFF332D41)
val SecondaryContainerDark = Color(0xFF4A4458)
val OnSecondaryContainerDark = Color(0xFFE8DEF8)

val TertiaryDark = Color(0xFFEFB8C8)
val OnTertiaryDark = Color(0xFF492532)
val TertiaryContainerDark = Color(0xFF633B48)
val OnTertiaryContainerDark = Color(0xFFFFD8E4)

val SurfaceDark = Color(0xFF141218)
val OnSurfaceDark = Color(0xFFE6E0E9)
val SurfaceVariantDark = Color(0xFF2B2930)
val OnSurfaceVariantDark = Color(0xFFCAC4D0)

val OutlineDark = Color(0xFF938F96)
val OutlineVariantDark = Color(0xFF49454F)

// Attendance Status Colors
val StatusPresent = Color(0xFF2E7D32) // Green
val StatusAbsent = Color(0xFFC62828)  // Red
val StatusCancelled = Color(0xFFED6C02) // Amber/Orange
val StatusEventAttended = Color(0xFF00897B) // Teal
val StatusUnmarked = Color(0xFF757575)  // Neutral Gray

// Preset Subject Palette Colors
val SubjectPalette = listOf(
    Color(0xFF1E88E5), // Blue
    Color(0xFF00897B), // Teal
    Color(0xFFD81B60), // Pink
    Color(0xFF8E24AA), // Purple
    Color(0xFFFB8C00), // Orange
    Color(0xFF43A047), // Green
    Color(0xFF3949AB), // Indigo
    Color(0xFF00ACC1)  // Cyan
)

data class PresetThemeColor(
    val hex: String,
    val name: String,
    val color: Color
)

val PresetThemeColors = listOf(
    PresetThemeColor("#6750A4", "Purple (Default)", Color(0xFF6750A4)),
    PresetThemeColor("#00639B", "Ocean Blue", Color(0xFF00639B)),
    PresetThemeColor("#006C51", "Emerald Green", Color(0xFF006C51)),
    PresetThemeColor("#984061", "Crimson Ruby", Color(0xFF984061)),
    PresetThemeColor("#825500", "Sunset Amber", Color(0xFF825500)),
    PresetThemeColor("#3F51B5", "Royal Indigo", Color(0xFF3F51B5)),
    PresetThemeColor("#006972", "Deep Teal", Color(0xFF006972)),
    PresetThemeColor("#B81B6C", "Vivid Rose", Color(0xFFB81B6C)),
    PresetThemeColor("#00838F", "Electric Cyan", Color(0xFF00838F)),
    PresetThemeColor("#D84315", "Flame Orange", Color(0xFFD84315)),
    PresetThemeColor("#2E7D32", "Forest Green", Color(0xFF2E7D32)),
    PresetThemeColor("#455A64", "Midnight Slate", Color(0xFF455A64))
)
