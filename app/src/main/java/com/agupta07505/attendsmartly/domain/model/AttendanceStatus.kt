/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.domain.model

enum class AttendanceStatus {
    UNMARKED,
    PRESENT,
    ABSENT,
    CANCELLED,
    BUNKED,
    EVENT_ATTENDED;

    val displayLabel: String
        get() = when (this) {
            UNMARKED -> "Unmarked"
            PRESENT -> "Present"
            ABSENT -> "Absent"
            CANCELLED -> "Cancelled"
            BUNKED -> "Bunked"
            EVENT_ATTENDED -> "Event Attended"
        }
}
