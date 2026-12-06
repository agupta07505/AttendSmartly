/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val date: String,           // YYYY-MM-DD
    val title: String,          // Event title / name
    val startTime: String,      // HH:mm (24h, e.g. "10:00")
    val endTime: String,        // HH:mm (24h, e.g. "14:00")
    val location: String = "",  // Optional venue / auditorium / room
    val organizer: String = "", // Optional club / department
    val notes: String = "",     // Optional event details / remarks
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
