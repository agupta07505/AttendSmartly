/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "holidays")
data class HolidayEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val date: String,          // YYYY-MM-DD (inclusive start date)
    val title: String,
    val notes: String = "",
    val endDate: String = ""   // YYYY-MM-DD (inclusive end date; blank or <= date means single day)
) {
    /** Returns the normalized inclusive end date (equals [date] for single-day holidays). */
    fun effectiveEndDate(): String {
        val safeStart = (date as String?)?.trim().orEmpty()
        val safeEnd = (endDate as String?)?.trim().orEmpty()
        return if (safeEnd.isBlank() || safeEnd <= safeStart) safeStart else safeEnd
    }

    /** Returns true if [targetDateIso] falls on or between start [date] and [endDate] (inclusive). */
    fun coversDate(targetDateIso: String): Boolean {
        val safeStart = (date as String?)?.trim().orEmpty()
        if (safeStart.isBlank()) return false
        val safeEnd = effectiveEndDate()
        return targetDateIso >= safeStart && targetDateIso <= safeEnd
    }
}
