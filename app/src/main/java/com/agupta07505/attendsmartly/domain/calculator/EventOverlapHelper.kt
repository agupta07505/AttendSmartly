/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.domain.calculator

import com.agupta07505.attendsmartly.data.local.entity.EventEntity
import com.agupta07505.attendsmartly.util.DateUtils

/**
 * Pure time-interval helper used by both UI previews, HomeViewModel, and repository event persistence
 * to determine which classes fall within an attended event window.
 */
object EventOverlapHelper {

    fun isValidEventWindow(startTime: String, endTime: String): Boolean {
        val eStart = DateUtils.toMinutesOfDay(startTime) ?: return false
        val eEnd = DateUtils.toMinutesOfDay(endTime) ?: return false
        return eEnd > eStart
    }

    fun doIntervalsOverlap(
        classStart: String,
        classEnd: String,
        eventStart: String,
        eventEnd: String
    ): Boolean {
        val cStart = DateUtils.toMinutesOfDay(classStart) ?: return false
        val cEndRaw = DateUtils.toMinutesOfDay(classEnd) ?: return false
        val cEnd = if (cEndRaw > cStart) cEndRaw else cStart + 1

        val eStart = DateUtils.toMinutesOfDay(eventStart) ?: return false
        val eEnd = DateUtils.toMinutesOfDay(eventEnd) ?: return false
        if (eEnd <= eStart) return false

        return cStart < eEnd && eStart < cEnd
    }

    fun findOverlappingEvent(
        classStart: String,
        classEnd: String,
        eventsOnDate: List<EventEntity>
    ): EventEntity? {
        return eventsOnDate.firstOrNull { event ->
            doIntervalsOverlap(classStart, classEnd, event.startTime, event.endTime)
        }
    }
}
