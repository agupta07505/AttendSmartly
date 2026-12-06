/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.util

import android.content.Context
import android.net.Uri
import com.agupta07505.attendsmartly.data.local.entity.*
import com.agupta07505.attendsmartly.data.repository.AttendSmartlyRepository
import com.agupta07505.attendsmartly.domain.calculator.AttendanceCalculator
import com.agupta07505.attendsmartly.domain.calculator.AutoAttendanceWindowHelper
import com.agupta07505.attendsmartly.domain.calculator.SubjectReportHelper
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.google.gson.*
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.Locale

data class AttendSmartlyBackup(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val subjects: List<SubjectEntity> = emptyList(),
    val timetableEntries: List<TimetableEntryEntity> = emptyList(),
    val sessions: List<AttendanceSessionEntity> = emptyList(),
    val units: List<AttendanceUnitEntity> = emptyList(),
    val holidays: List<HolidayEntity> = emptyList(),
    val events: List<EventEntity> = emptyList()
)

data class TimetableSharePackage(
    val format: String = "AttendSmartly_TIMETABLE_V1",
    val exportedAt: Long = System.currentTimeMillis(),
    val subjects: List<SubjectEntity> = emptyList(),
    val timetableEntries: List<TimetableEntryEntity> = emptyList()
)

object ExportImportUtils {

    private const val DEFAULT_SUBJECT_COLOR = 0xFF2196F3L
    private const val MAX_UNITS_PER_SESSION = 24

    private val gson: Gson = GsonBuilder()
        .setLenient()
        .setPrettyPrinting()
        .serializeNulls()
        .create()

    /**
     * Resilient Gson instance for imports so legacy, null, numeric-boolean,
     * stringified-number, or hex-color JSON fields never throw or drop rows.
     */
    private val importGson: Gson = buildResilientImportGson()

    private fun buildResilientImportGson(): Gson {
        val booleanPrimitiveAdapter = object : TypeAdapter<Boolean>() {
            override fun write(out: JsonWriter, value: Boolean?) {
                out.value(value ?: false)
            }

            override fun read(reader: JsonReader): Boolean {
                return readLenientBoolean(reader) ?: false
            }
        }
        val booleanBoxedAdapter = object : TypeAdapter<Boolean?>() {
            override fun write(out: JsonWriter, value: Boolean?) {
                if (value == null) out.nullValue() else out.value(value)
            }

            override fun read(reader: JsonReader): Boolean? = readLenientBoolean(reader)
        }
        val intPrimitiveAdapter = object : TypeAdapter<Int>() {
            override fun write(out: JsonWriter, value: Int?) {
                out.value(value ?: 0)
            }

            override fun read(reader: JsonReader): Int {
                return readLenientLong(reader)?.toInt() ?: 0
            }
        }
        val intBoxedAdapter = object : TypeAdapter<Int?>() {
            override fun write(out: JsonWriter, value: Int?) {
                if (value == null) out.nullValue() else out.value(value)
            }

            override fun read(reader: JsonReader): Int? {
                return readLenientLong(reader)?.toInt()
            }
        }
        val longPrimitiveAdapter = object : TypeAdapter<Long>() {
            override fun write(out: JsonWriter, value: Long?) {
                out.value(value ?: 0L)
            }

            override fun read(reader: JsonReader): Long {
                return readLenientLong(reader) ?: 0L
            }
        }
        val longBoxedAdapter = object : TypeAdapter<Long?>() {
            override fun write(out: JsonWriter, value: Long?) {
                if (value == null) out.nullValue() else out.value(value)
            }

            override fun read(reader: JsonReader): Long? = readLenientLong(reader)
        }
        val doublePrimitiveAdapter = object : TypeAdapter<Double>() {
            override fun write(out: JsonWriter, value: Double?) {
                out.value(value ?: 0.0)
            }

            override fun read(reader: JsonReader): Double {
                return readLenientDouble(reader) ?: 0.0
            }
        }
        val doubleBoxedAdapter = object : TypeAdapter<Double?>() {
            override fun write(out: JsonWriter, value: Double?) {
                if (value == null) out.nullValue() else out.value(value)
            }

            override fun read(reader: JsonReader): Double? = readLenientDouble(reader)
        }
        val stringAdapter = object : TypeAdapter<String?>() {
            override fun write(out: JsonWriter, value: String?) {
                if (value == null) out.nullValue() else out.value(value)
            }

            override fun read(reader: JsonReader): String? {
                return when (reader.peek()) {
                    JsonToken.NULL -> {
                        reader.nextNull()
                        null
                    }
                    JsonToken.STRING -> reader.nextString()
                    JsonToken.NUMBER -> reader.nextString()
                    JsonToken.BOOLEAN -> reader.nextBoolean().toString()
                    else -> {
                        reader.skipValue()
                        null
                    }
                }
            }
        }

        return GsonBuilder()
            .setLenient()
            .registerTypeAdapter(Boolean::class.javaPrimitiveType!!, booleanPrimitiveAdapter)
            .registerTypeAdapter(Boolean::class.javaObjectType, booleanBoxedAdapter)
            .registerTypeAdapter(Int::class.javaPrimitiveType!!, intPrimitiveAdapter)
            .registerTypeAdapter(Int::class.javaObjectType, intBoxedAdapter)
            .registerTypeAdapter(Long::class.javaPrimitiveType!!, longPrimitiveAdapter)
            .registerTypeAdapter(Long::class.javaObjectType, longBoxedAdapter)
            .registerTypeAdapter(Double::class.javaPrimitiveType!!, doublePrimitiveAdapter)
            .registerTypeAdapter(Double::class.javaObjectType, doubleBoxedAdapter)
            .registerTypeAdapter(String::class.java, stringAdapter)
            .create()
    }

    private fun readLenientBoolean(reader: JsonReader): Boolean? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.NUMBER -> reader.nextDouble() != 0.0
            JsonToken.STRING -> {
                when (reader.nextString().trim().lowercase(Locale.US)) {
                    "true", "1", "yes" -> true
                    "false", "0", "no" -> false
                    else -> null
                }
            }
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    private fun readLenientLong(reader: JsonReader): Long? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.NUMBER -> {
                val raw = reader.nextString().trim()
                raw.toLongOrNull() ?: raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong()
            }
            JsonToken.STRING -> {
                val raw = reader.nextString().trim()
                if (raw.startsWith("#")) {
                    val clean = raw.removePrefix("#")
                    when (clean.length) {
                        6 -> (0xFF000000L or (clean.toLongOrNull(16) ?: return null))
                        8 -> clean.toLongOrNull(16)
                        else -> null
                    }
                } else {
                    raw.toLongOrNull() ?: raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong()
                }
            }
            JsonToken.BOOLEAN -> if (reader.nextBoolean()) 1L else 0L
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    private fun readLenientDouble(reader: JsonReader): Double? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.NUMBER -> {
                reader.nextString().trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            }
            JsonToken.STRING -> {
                reader.nextString().trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            }
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    fun sanitizeSubject(sub: SubjectEntity): SubjectEntity {
        val rawName = (sub.name as String?)
        val rawCode = (sub.code as String?)
        val rawType = (sub.type as String?)
        val rawTeacher = (sub.teacherName as String?)
        val rawRoom = (sub.room as String?)
        val rawIcon = (sub.iconName as String?)
        val rawNotes = (sub.notes as String?)

        val name = if (!rawName.isNullOrBlank()) rawName.trim() else "Unnamed Subject"
        val code = rawCode?.trim() ?: ""
        val type = if (!rawType.isNullOrBlank()) rawType.trim() else "Lecture"
        val teacher = rawTeacher?.trim() ?: ""
        val room = rawRoom?.trim() ?: ""
        val color = if (sub.colorValue != 0L) sub.colorValue else DEFAULT_SUBJECT_COLOR
        val icon = if (!rawIcon.isNullOrBlank()) rawIcon.trim() else "Book"
        val dur = if (sub.defaultSessionDurationMinutes in 1..720) sub.defaultSessionDurationMinutes else 60
        val unitMins = if (sub.attendanceUnitMinutes in 1..720) sub.attendanceUnitMinutes else 60
        val defaultUnits = if (sub.defaultAttendanceUnits in 1..MAX_UNITS_PER_SESSION) sub.defaultAttendanceUnits else 1
        val target = if (sub.targetPercentage.isFinite() && sub.targetPercentage in 1.0..100.0) sub.targetPercentage else 75.0
        val reminder = if (sub.defaultReminderMinutes in 0..240) sub.defaultReminderMinutes else 10
        val notes = rawNotes?.trim() ?: ""
        val lat = if (sub.latitude != null && sub.latitude.isFinite() && sub.latitude in -90.0..90.0) sub.latitude else null
        val lng = if (sub.longitude != null && sub.longitude.isFinite() && sub.longitude in -180.0..180.0) sub.longitude else null
        val radius = if (sub.locationRadiusMeters in 1..5000) sub.locationRadiusMeters else 50

        return sub.copy(
            id = sub.id,
            name = name,
            code = code,
            type = type,
            teacherName = teacher,
            room = room,
            colorValue = color,
            iconName = icon,
            defaultSessionDurationMinutes = dur,
            attendanceUnitMinutes = unitMins,
            defaultAttendanceUnits = defaultUnits,
            targetPercentage = target,
            defaultReminderMinutes = reminder,
            notes = notes,
            isArchived = sub.isArchived,
            latitude = lat,
            longitude = lng,
            locationRadiusMeters = radius,
            createdAt = if (sub.createdAt > 0) sub.createdAt else System.currentTimeMillis(),
            updatedAt = if (sub.updatedAt > 0) sub.updatedAt else System.currentTimeMillis()
        )
    }

    fun sanitizeTimetableEntry(entry: TimetableEntryEntity, defaultStartDate: String = ""): TimetableEntryEntity {
        val rawStart = (entry.startTime as String?)
        val rawEnd = (entry.endTime as String?)
        val rawStartDate = (entry.startDate as String?)
        val rawEndDate = (entry.endDate as String?)
        val rawRepeat = (entry.repeatType as String?)
        val rawRoom = (entry.roomOverride as String?)
        val rawTeacher = (entry.teacherOverride as String?)
        val rawNotes = (entry.notes as String?)

        val startTime = DateUtils.normalizeTime24(rawStart, "09:00")
        val endTime = DateUtils.normalizeTime24(rawEnd, "10:00")
        val startDate = DateUtils.normalizeDateIsoOrBlank(rawStartDate).ifBlank { defaultStartDate }
        val endDate = DateUtils.normalizeDateIsoOrBlank(rawEndDate)
        val repeatType = if (!rawRepeat.isNullOrBlank()) rawRepeat.trim() else "WEEKLY"
        val roomOverride = rawRoom?.trim() ?: ""
        val teacherOverride = rawTeacher?.trim() ?: ""
        val notes = rawNotes?.trim() ?: ""
        val units = if (entry.attendanceUnitCount in 1..MAX_UNITS_PER_SESSION) entry.attendanceUnitCount else 1
        val reminder = if (entry.reminderMinutes in 0..240) entry.reminderMinutes else 10
        val day = if (entry.dayOfWeek in 1..7) entry.dayOfWeek else 1
        val isActive = entry.isActive || (endDate.isBlank() || endDate >= DateUtils.todayIso())
        val lat = if (entry.latitude != null && entry.latitude.isFinite() && entry.latitude in -90.0..90.0) entry.latitude else null
        val lng = if (entry.longitude != null && entry.longitude.isFinite() && entry.longitude in -180.0..180.0) entry.longitude else null
        val radius = if (entry.locationRadiusMeters in 1..5000) entry.locationRadiusMeters else 50

        val rawWinStart = entry.autoMarkWindowStart?.let { DateUtils.normalizeTime24(it, "") }?.ifBlank { null }
        val rawWinEnd = entry.autoMarkWindowEnd?.let { DateUtils.normalizeTime24(it, "") }?.ifBlank { null }
        val sanitizedRequiredMins = entry.autoMarkRequiredMinutes?.takeIf { it in 1..720 }

        val candidate = entry.copy(
            id = entry.id,
            subjectId = entry.subjectId,
            dayOfWeek = day,
            startTime = startTime,
            endTime = endTime,
            roomOverride = roomOverride,
            teacherOverride = teacherOverride,
            attendanceUnitCount = units,
            reminderMinutes = reminder,
            startDate = startDate,
            endDate = endDate,
            repeatType = repeatType,
            notes = notes,
            isActive = isActive,
            latitude = lat,
            longitude = lng,
            locationRadiusMeters = radius,
            autoMarkWindowStart = rawWinStart,
            autoMarkWindowEnd = rawWinEnd,
            autoMarkRequiredMinutes = sanitizedRequiredMins,
            createdAt = if (entry.createdAt > 0) entry.createdAt else System.currentTimeMillis(),
            updatedAt = if (entry.updatedAt > 0) entry.updatedAt else System.currentTimeMillis()
        )

        val resolvedWindow = AutoAttendanceWindowHelper.resolveCheckWindow(candidate, 5)
        return if (resolvedWindow?.hasCustomWindow == true) {
            candidate.copy(
                autoMarkWindowStart = resolvedWindow.windowStart,
                autoMarkWindowEnd = resolvedWindow.windowEnd
            )
        } else {
            candidate.copy(
                autoMarkWindowStart = null,
                autoMarkWindowEnd = null
            )
        }
    }

    fun sanitizeSession(session: AttendanceSessionEntity): AttendanceSessionEntity {
        val rawDate = (session.sessionDate as String?)
        val rawStart = (session.startTime as String?)
        val rawEnd = (session.endTime as String?)
        val rawNotes = (session.notes as String?)
        val rawReason = (session.rescheduledReason as String?)

        val sessionDate = DateUtils.normalizeDateIso(rawDate, DateUtils.todayIso())
        val startTime = DateUtils.normalizeTime24(rawStart, "09:00")
        val endTime = DateUtils.normalizeTime24(rawEnd, "10:00")
        val expectedUnits = session.expectedUnitCount.coerceIn(1, MAX_UNITS_PER_SESSION)
        val notes = rawNotes?.trim() ?: ""
        val rescheduledReason = rawReason?.trim() ?: ""
        val originalDate = DateUtils.normalizeDateIsoOrBlank(session.originalDate).ifBlank { null }
        val originalTime = session.originalTime?.trim()?.ifBlank { null }?.let { DateUtils.normalizeTime24(it, it) }
        val rescheduledToDate = DateUtils.normalizeDateIsoOrBlank(session.rescheduledToDate).ifBlank { null }
        val rescheduledToTime = session.rescheduledToTime?.trim()?.ifBlank { null }?.let { DateUtils.normalizeTime24(it, it) }

        return session.copy(
            id = session.id,
            subjectId = session.subjectId,
            timetableEntryId = session.timetableEntryId,
            sessionDate = sessionDate,
            startTime = startTime,
            endTime = endTime,
            expectedUnitCount = expectedUnits,
            notes = notes,
            isRescheduled = session.isRescheduled,
            originalDate = originalDate,
            originalTime = originalTime,
            rescheduledToDate = rescheduledToDate,
            rescheduledToTime = rescheduledToTime,
            rescheduledReason = rescheduledReason,
            autoMarked = session.autoMarked,
            createdAt = if (session.createdAt > 0) session.createdAt else System.currentTimeMillis(),
            updatedAt = if (session.updatedAt > 0) session.updatedAt else System.currentTimeMillis()
        )
    }

    fun sanitizeUnit(unit: AttendanceUnitEntity, sessionId: Long): AttendanceUnitEntity {
        val rawStatus = (unit.status as String?)?.trim()?.uppercase(Locale.US) ?: ""
        val status = when (rawStatus) {
            "PRESENT", "ATTENDED", "YES" -> "PRESENT"
            "ABSENT", "BUNKED", "MISSED", "NO" -> "ABSENT"
            "CANCELLED", "CANCELED", "HOLIDAY" -> "CANCELLED"
            "EVENT_ATTENDED", "EVENT", "ON_DUTY", "OD" -> "EVENT_ATTENDED"
            else -> "UNMARKED"
        }
        return unit.copy(
            id = 0,
            sessionId = sessionId,
            unitIndex = unit.unitIndex.coerceIn(0, MAX_UNITS_PER_SESSION - 1),
            status = status,
            markedAt = if (unit.markedAt > 0) unit.markedAt else System.currentTimeMillis(),
            updatedAt = if (unit.updatedAt > 0) unit.updatedAt else System.currentTimeMillis()
        )
    }

    fun sanitizeHoliday(holiday: HolidayEntity): HolidayEntity {
        val rawDate = (holiday.date as String?)
        val rawEndDate = (holiday.endDate as String?)
        val rawTitle = (holiday.title as String?)
        val rawNotes = (holiday.notes as String?)
        val date = DateUtils.normalizeDateIso(rawDate, DateUtils.todayIso())
        val normalizedEnd = DateUtils.normalizeDateIsoOrBlank(rawEndDate)
        val endDate = if (normalizedEnd.isBlank() || normalizedEnd <= date) "" else normalizedEnd
        val title = if (!rawTitle.isNullOrBlank()) rawTitle.trim() else "Holiday"
        val notes = rawNotes?.trim() ?: ""
        return holiday.copy(
            id = 0,
            date = date,
            title = title,
            notes = notes,
            endDate = endDate
        )
    }

    fun sanitizeEvent(event: EventEntity): EventEntity {
        val rawDate = (event.date as String?)
        val rawTitle = (event.title as String?)
        val rawStart = (event.startTime as String?)
        val rawEnd = (event.endTime as String?)
        val rawLocation = (event.location as String?)
        val rawOrganizer = (event.organizer as String?)
        val rawNotes = (event.notes as String?)

        val date = DateUtils.normalizeDateIso(rawDate, DateUtils.todayIso())
        val title = if (!rawTitle.isNullOrBlank()) rawTitle.trim() else "Event"
        val startTime = DateUtils.normalizeTime24(rawStart, "09:00")
        var endTime = DateUtils.normalizeTime24(rawEnd, "17:00")
        val startMins = DateUtils.toMinutesOfDay(startTime) ?: (9 * 60)
        val endMins = DateUtils.toMinutesOfDay(endTime) ?: (17 * 60)
        if (endMins <= startMins) {
            endTime = DateUtils.minutesToTime24((startMins + 60).coerceAtMost(23 * 60 + 59))
        }

        return event.copy(
            id = 0,
            date = date,
            title = title,
            startTime = startTime,
            endTime = endTime,
            location = rawLocation?.trim() ?: "",
            organizer = rawOrganizer?.trim() ?: "",
            notes = rawNotes?.trim() ?: "",
            createdAt = if (event.createdAt > 0) event.createdAt else System.currentTimeMillis(),
            updatedAt = if (event.updatedAt > 0) event.updatedAt else System.currentTimeMillis()
        )
    }

    suspend fun exportTimetableToJson(repository: AttendSmartlyRepository): String = withContext(Dispatchers.IO) {
        val entries = repository.allActiveTimetableEntries.first()
        val subjectIds = entries.map { it.subjectId }.toSet()
        val allSubjects = repository.allSubjects.first()
        val relevantSubjects = allSubjects.filter { subjectIds.contains(it.id) }

        val pkg = TimetableSharePackage(
            format = "AttendSmartly_TIMETABLE_V1",
            exportedAt = System.currentTimeMillis(),
            subjects = relevantSubjects,
            timetableEntries = entries
        )
        gson.toJson(pkg)
    }

    private fun isValidSingleJsonDocument(text: String): Boolean {
        return try {
            val reader = JsonReader(StringReader(text))
            reader.isLenient = false
            JsonParser.parseReader(reader)
            reader.peek() == JsonToken.END_DOCUMENT
        } catch (_: Exception) {
            false
        }
    }

    fun autoRepairJson(raw: String): String {
        var text = raw.trim().removePrefix("\uFEFF")
        if (text.isBlank() || isValidSingleJsonDocument(text)) {
            return text
        }

        // Pattern 1: Empty envelope pasted on top of "expectedUnitCount": 1 or similar session field
        if (text.contains(Regex("""\}\s*\"?c?t?e?d?UnitCount\"?""", RegexOption.IGNORE_CASE))) {
            text = text.replace(
                Regex("""\{\s*\"exportedAt\"[\s\S]*?\}\s*\"?c?t?e?d?UnitCount\"?""", RegexOption.IGNORE_CASE),
                "{\n  \"exportedAt\": ${System.currentTimeMillis()},\n  \"holidays\": [],\n  \"sessions\": [\n    {\n      \"expectedUnitCount\""
            )
            text = text.replace(
                Regex("""\}\s*\"?c?t?e?d?UnitCount\"?""", RegexOption.IGNORE_CASE),
                ",\n  \"sessions\": [\n    {\n      \"expectedUnitCount\""
            )
        }

        // Pattern 2: Multiple root objects or envelope followed by session id
        if (text.contains(Regex("""\}\s*\"id\":\s*\d+,\s*\"notes\"""", RegexOption.IGNORE_CASE))) {
            text = text.replace(
                Regex("""\{\s*\"exportedAt\"[\s\S]*?\}\s*\"id\":\s*(\d+)""", RegexOption.IGNORE_CASE),
                "{\n  \"exportedAt\": ${System.currentTimeMillis()},\n  \"holidays\": [],\n  \"sessions\": [\n    {\n      \"id\": $1"
            )
        }

        return text
    }

    fun extractBalancedSection(text: String, startIdx: Int, openChar: Char, closeChar: Char): String? {
        if (startIdx < 0 || startIdx >= text.length || text[startIdx] != openChar) return null
        var depth = 0
        var inString = false
        var isEscaped = false

        for (i in startIdx until text.length) {
            val c = text[i]
            if (isEscaped) {
                isEscaped = false
                continue
            }
            if (c == '\\') {
                isEscaped = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (c == openChar) depth++
                else if (c == closeChar) {
                    depth--
                    if (depth == 0) {
                        return text.substring(startIdx, i + 1)
                    }
                }
            }
        }
        return text.substring(startIdx) + closeChar
    }

    fun extractObjectsFromBlock(block: String): List<String> {
        val list = mutableListOf<String>()
        var i = 0
        while (i < block.length) {
            val start = block.indexOf('{', i)
            if (start == -1) break
            val obj = extractBalancedSection(block, start, '{', '}')
            if (obj != null) {
                list.add(obj)
                i = start + obj.length
            } else {
                i = start + 1
            }
        }
        return list
    }

    fun extractObjectsContaining(text: String, requiredKeys: List<String>): List<String> {
        val allObjs = extractObjectsFromBlock(text)
        return allObjs.filter { obj ->
            requiredKeys.all { key -> obj.contains("\"$key\"") }
        }
    }

    fun <T> parseJsonArray(jsonArray: JsonArray, clazz: Class<T>): List<T> {
        val list = mutableListOf<T>()
        for (elem in jsonArray) {
            try {
                val item = importGson.fromJson(elem, clazz)
                if (item != null) list.add(item)
            } catch (_: Exception) {}
        }
        return list
    }

    fun <T> tryParseArray(arrayJson: String, clazz: Class<T>): List<T> {
        val list = mutableListOf<T>()
        try {
            val elem = JsonParser.parseString(arrayJson)
            if (elem.isJsonArray) {
                for (item in elem.asJsonArray) {
                    try {
                        val obj = importGson.fromJson(item, clazz)
                        if (obj != null) list.add(obj)
                    } catch (_: Exception) {}
                }
                if (list.isNotEmpty()) return list
            }
        } catch (_: Exception) {}

        val objects = extractObjectsFromBlock(arrayJson)
        for (objStr in objects) {
            try {
                val obj = importGson.fromJson(objStr, clazz)
                if (obj != null) list.add(obj)
            } catch (_: Exception) {}
        }
        return list
    }

    fun extractEntitiesFromMalformedJson(
        rawText: String,
        outSubjects: MutableList<SubjectEntity>,
        outTimetable: MutableList<TimetableEntryEntity>,
        outSessions: MutableList<AttendanceSessionEntity>,
        outUnits: MutableList<AttendanceUnitEntity>,
        outHolidays: MutableList<HolidayEntity>,
        outEvents: MutableList<EventEntity> = mutableListOf()
    ) {
        val arrayPatterns = listOf(
            listOf("subjects", "subjectList", "subject_list", "allSubjects", "subjectsList") to "subjects",
            listOf("timetableEntries", "timetable_entries", "timetable", "entries", "allTimetableEntries", "schedule", "timetableList") to "timetable",
            listOf("sessions", "attendanceSessions", "attendance_sessions", "attendance", "allSessions", "sessionList", "session_list") to "sessions",
            listOf("units", "attendanceUnits", "attendance_units", "allUnits", "unitList", "unit_list") to "units",
            listOf("holidays", "holidayList", "holiday_list", "allHolidays") to "holidays",
            listOf("events", "eventList", "event_list", "allEvents") to "events"
        )

        for ((keys, type) in arrayPatterns) {
            val keyPattern = Regex("\"(?:${keys.joinToString("|")})\"\\s*:\\s*\\[", RegexOption.IGNORE_CASE)
            val match = keyPattern.find(rawText)
            if (match != null) {
                val arrayStart = match.range.last
                val arrayContent = extractBalancedSection(rawText, arrayStart, '[', ']')
                if (arrayContent != null) {
                    when (type) {
                        "subjects" -> outSubjects.addAll(tryParseArray(arrayContent, SubjectEntity::class.java))
                        "timetable" -> outTimetable.addAll(tryParseArray(arrayContent, TimetableEntryEntity::class.java))
                        "sessions" -> outSessions.addAll(tryParseArray(arrayContent, AttendanceSessionEntity::class.java))
                        "units" -> outUnits.addAll(tryParseArray(arrayContent, AttendanceUnitEntity::class.java))
                        "holidays" -> outHolidays.addAll(tryParseArray(arrayContent, HolidayEntity::class.java))
                        "events" -> outEvents.addAll(tryParseArray(arrayContent, EventEntity::class.java))
                    }
                }
            }
        }

        if (outSessions.isEmpty()) {
            val sessionObjects = extractObjectsContaining(rawText, listOf("sessionDate", "subjectId"))
            for (objStr in sessionObjects) {
                try {
                    val s = importGson.fromJson(objStr, AttendanceSessionEntity::class.java)
                    if (s != null && !(s.sessionDate as String?).isNullOrBlank()) outSessions.add(s)
                } catch (_: Exception) {}
            }
        }
        if (outSubjects.isEmpty()) {
            val subjectObjects = extractObjectsContaining(rawText, listOf("targetPercentage", "name"))
            for (objStr in subjectObjects) {
                try {
                    val s = importGson.fromJson(objStr, SubjectEntity::class.java)
                    if (s != null && !(s.name as String?).isNullOrBlank()) outSubjects.add(s)
                } catch (_: Exception) {}
            }
        }
        if (outTimetable.isEmpty()) {
            val ttObjects = extractObjectsContaining(rawText, listOf("dayOfWeek", "subjectId", "startTime"))
            for (objStr in ttObjects) {
                try {
                    val tt = importGson.fromJson(objStr, TimetableEntryEntity::class.java)
                    if (tt != null && tt.dayOfWeek in 1..7) outTimetable.add(tt)
                } catch (_: Exception) {}
            }
        }
        if (outUnits.isEmpty()) {
            val unitObjects = extractObjectsContaining(rawText, listOf("sessionId", "unitIndex", "status"))
            for (objStr in unitObjects) {
                try {
                    val u = importGson.fromJson(objStr, AttendanceUnitEntity::class.java)
                    if (u != null) outUnits.add(u)
                } catch (_: Exception) {}
            }
        }
    }

    suspend fun importTimetableFromJson(
        jsonString: String,
        repository: AttendSmartlyRepository,
        effectiveStartDate: String = DateUtils.todayIso(),
        replaceExisting: Boolean = false
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val raw = jsonString.trim().removePrefix("\uFEFF")
            if (raw.isBlank()) {
                return@withContext Pair(false, "Backup file is empty.")
            }

            val cleanJson = autoRepairJson(raw)

            val subjects = mutableListOf<SubjectEntity>()
            val timetableEntries = mutableListOf<TimetableEntryEntity>()
            val sessions = mutableListOf<AttendanceSessionEntity>()
            val units = mutableListOf<AttendanceUnitEntity>()
            val holidays = mutableListOf<HolidayEntity>()
            val events = mutableListOf<EventEntity>()

            var hasTrailingUnparsedTokens = false

            try {
                val reader = JsonReader(StringReader(cleanJson)).apply { isLenient = true }
                val jsonElement = JsonParser.parseReader(reader)
                hasTrailingUnparsedTokens = try {
                    reader.peek() != JsonToken.END_DOCUMENT
                } catch (_: Exception) {
                    true
                }

                if (jsonElement.isJsonObject) {
                    var obj = jsonElement.asJsonObject
                    // Unwrap top-level envelope if present
                    if (obj.has("data") && obj.get("data").isJsonObject) {
                        obj = obj.getAsJsonObject("data")
                    } else if (obj.has("backup") && obj.get("backup").isJsonObject) {
                        obj = obj.getAsJsonObject("backup")
                    } else if (obj.has("payload") && obj.get("payload").isJsonObject) {
                        obj = obj.getAsJsonObject("payload")
                    }

                    fun findArray(vararg keys: String): JsonArray? {
                        for (k in keys) {
                            val elem = obj.get(k)
                            if (elem != null && elem.isJsonArray) {
                                return elem.asJsonArray
                            }
                        }
                        return null
                    }

                    findArray("subjects", "subjectList", "subject_list", "allSubjects", "subjectsList")?.let {
                        subjects.addAll(parseJsonArray(it, SubjectEntity::class.java))
                    }
                    findArray("timetableEntries", "timetable_entries", "timetable", "entries", "allTimetableEntries", "schedule", "timetableList")?.let {
                        timetableEntries.addAll(parseJsonArray(it, TimetableEntryEntity::class.java))
                    }
                    findArray("sessions", "attendanceSessions", "attendance_sessions", "attendance", "allSessions", "sessionList", "session_list")?.let {
                        sessions.addAll(parseJsonArray(it, AttendanceSessionEntity::class.java))
                    }
                    findArray("units", "attendanceUnits", "attendance_units", "allUnits", "unitList", "unit_list")?.let {
                        units.addAll(parseJsonArray(it, AttendanceUnitEntity::class.java))
                    }
                    findArray("holidays", "holidayList", "holiday_list", "allHolidays")?.let {
                        holidays.addAll(parseJsonArray(it, HolidayEntity::class.java))
                    }
                    findArray("events", "eventList", "event_list", "allEvents")?.let {
                        events.addAll(parseJsonArray(it, EventEntity::class.java))
                    }
                } else if (jsonElement.isJsonArray) {
                    val array = jsonElement.asJsonArray
                    if (array.size() > 0 && array.get(0).isJsonObject) {
                        val firstObj = array.get(0).asJsonObject
                        if (firstObj.has("dayOfWeek") || (firstObj.has("startTime") && !firstObj.has("sessionDate"))) {
                            timetableEntries.addAll(parseJsonArray(array, TimetableEntryEntity::class.java))
                        } else if (firstObj.has("sessionDate")) {
                            sessions.addAll(parseJsonArray(array, AttendanceSessionEntity::class.java))
                        } else if (firstObj.has("targetPercentage") || firstObj.has("colorValue") || firstObj.has("teacherName")) {
                            subjects.addAll(parseJsonArray(array, SubjectEntity::class.java))
                        } else {
                            timetableEntries.addAll(parseJsonArray(array, TimetableEntryEntity::class.java))
                        }
                    }
                }
            } catch (_: Exception) {
                hasTrailingUnparsedTokens = true
            }

            if (hasTrailingUnparsedTokens || (subjects.isEmpty() && timetableEntries.isEmpty() && sessions.isEmpty() && holidays.isEmpty() && events.isEmpty())) {
                val scannedSubjects = mutableListOf<SubjectEntity>()
                val scannedTimetable = mutableListOf<TimetableEntryEntity>()
                val scannedSessions = mutableListOf<AttendanceSessionEntity>()
                val scannedUnits = mutableListOf<AttendanceUnitEntity>()
                val scannedHolidays = mutableListOf<HolidayEntity>()
                val scannedEvents = mutableListOf<EventEntity>()
                extractEntitiesFromMalformedJson(
                    cleanJson,
                    scannedSubjects,
                    scannedTimetable,
                    scannedSessions,
                    scannedUnits,
                    scannedHolidays,
                    scannedEvents
                )
                if (subjects.isEmpty()) subjects.addAll(scannedSubjects)
                if (timetableEntries.isEmpty()) timetableEntries.addAll(scannedTimetable)
                if (sessions.isEmpty()) sessions.addAll(scannedSessions)
                if (units.isEmpty()) units.addAll(scannedUnits)
                if (holidays.isEmpty()) holidays.addAll(scannedHolidays)
                if (events.isEmpty()) events.addAll(scannedEvents)
            }

            if (timetableEntries.isEmpty() && subjects.isEmpty() && sessions.isEmpty() && holidays.isEmpty() && events.isEmpty()) {
                return@withContext Pair(false, "No valid subjects, timetable entries, or attendance data found in file.")
            }

            val normalizedEffectiveStart = DateUtils.normalizeDateIso(effectiveStartDate, DateUtils.todayIso())

            val resultCounts = repository.runInTransaction {
                if (replaceExisting) {
                    val yesterdayStr = try {
                        LocalDate.parse(normalizedEffectiveStart, DateUtils.isoDateFormatter)
                            .minusDays(1)
                            .format(DateUtils.isoDateFormatter)
                    } catch (_: Exception) { "" }
                    if (yesterdayStr.isNotBlank()) {
                        repository.allActiveTimetableEntries.first().forEach {
                            repository.retireTimetableEntry(it.id, normalizedEffectiveStart)
                        }
                    }
                }

                // 1. Map and insert subjects without collapsing distinct types (e.g. Lecture vs Lab)
                val currentSubjectsList = repository.allSubjects.first().toMutableList()
                val subjectsByNameAndType = mutableMapOf<Pair<String, String>, SubjectEntity>()
                val subjectsByNameOnly = mutableMapOf<String, MutableList<SubjectEntity>>()

                fun indexSubject(s: SubjectEntity) {
                    val normName = s.name.trim().lowercase(Locale.US)
                    val normType = s.type.trim().lowercase(Locale.US)
                    subjectsByNameAndType[normName to normType] = s
                    val byName = subjectsByNameOnly.getOrPut(normName) { mutableListOf() }
                    byName.removeAll { it.id == s.id }
                    byName.add(s)
                }
                currentSubjectsList.forEach { indexSubject(it) }

                val existingSubjectIds = currentSubjectsList.map { it.id }.toSet()
                val subjectIdMap = mutableMapOf<Long, Long>()

                for (rawSub in subjects) {
                    val sub = sanitizeSubject(rawSub)
                    val normName = sub.name.trim().lowercase(Locale.US)
                    val normType = sub.type.trim().lowercase(Locale.US)

                    val rawTypePresent = !(rawSub.type as String?).isNullOrBlank()
                    val existing = subjectsByNameAndType[normName to normType]
                        ?: if (!rawTypePresent) subjectsByNameOnly[normName]?.singleOrNull() else null

                    if (existing != null) {
                        if (rawSub.id != 0L) {
                            subjectIdMap[rawSub.id] = existing.id
                        }
                        val shouldUpdate = replaceExisting ||
                            (existing.teacherName.isBlank() && sub.teacherName.isNotBlank()) ||
                            (existing.room.isBlank() && sub.room.isNotBlank()) ||
                            (existing.code.isBlank() && sub.code.isNotBlank()) ||
                            (existing.latitude == null && sub.latitude != null) ||
                            (existing.longitude == null && sub.longitude != null)

                        if (shouldUpdate) {
                            val merged = existing.copy(
                                teacherName = if (replaceExisting && sub.teacherName.isNotBlank()) sub.teacherName else existing.teacherName.ifBlank { sub.teacherName },
                                room = if (replaceExisting && sub.room.isNotBlank()) sub.room else existing.room.ifBlank { sub.room },
                                code = if (replaceExisting && sub.code.isNotBlank()) sub.code else existing.code.ifBlank { sub.code },
                                latitude = if (replaceExisting && sub.latitude != null) sub.latitude else (existing.latitude ?: sub.latitude),
                                longitude = if (replaceExisting && sub.longitude != null) sub.longitude else (existing.longitude ?: sub.longitude),
                                locationRadiusMeters = if (replaceExisting && sub.latitude != null) sub.locationRadiusMeters else if (existing.latitude == null && sub.latitude != null) sub.locationRadiusMeters else existing.locationRadiusMeters
                            )
                            repository.updateSubject(merged)
                            indexSubject(merged)
                        }
                    } else {
                        val newId = repository.insertSubject(sub.copy(id = 0))
                        val inserted = sub.copy(id = newId)
                        currentSubjectsList.add(inserted)
                        indexSubject(inserted)
                        if (rawSub.id != 0L) {
                            subjectIdMap[rawSub.id] = newId
                        }
                    }
                }

                // Helper to get or create valid subject ID for foreign key integrity
                suspend fun resolveSubjectId(rawSubjectId: Long): Long {
                    val mappedId = subjectIdMap[rawSubjectId]
                    if (mappedId != null) return mappedId

                    if (rawSubjectId > 0L && (existingSubjectIds.contains(rawSubjectId) || repository.getSubjectById(rawSubjectId) != null)) {
                        subjectIdMap[rawSubjectId] = rawSubjectId
                        return rawSubjectId
                    }

                    val existingPlaceholder = subjectsByNameOnly["imported subject"]?.firstOrNull()
                    if (existingPlaceholder != null) {
                        subjectIdMap[rawSubjectId] = existingPlaceholder.id
                        return existingPlaceholder.id
                    }

                    if (currentSubjectsList.isNotEmpty() && subjects.isEmpty()) {
                        // Partial export without subjects list: map to first available subject
                        val fallbackId = currentSubjectsList.first().id
                        subjectIdMap[rawSubjectId] = fallbackId
                        return fallbackId
                    }

                    val placeholder = SubjectEntity(
                        name = "Imported Subject",
                        type = "Lecture"
                    )
                    val createdId = repository.insertSubject(placeholder)
                    val inserted = placeholder.copy(id = createdId)
                    currentSubjectsList.add(inserted)
                    indexSubject(inserted)
                    subjectIdMap[rawSubjectId] = createdId
                    return createdId
                }

                // 2. Map and insert/deduplicate timetable entries
                val existingTimetable = repository.allTimetableEntries.first().toMutableList()
                val timetableIdMap = mutableMapOf<Long, Long>()
                var importedTimetableCount = 0

                for (rawEntry in timetableEntries) {
                    val resolvedSubId = resolveSubjectId(rawEntry.subjectId)
                    val rawStartDate = (rawEntry.startDate as String?)
                    val entryStartDate = if (!rawStartDate.isNullOrBlank()) {
                        DateUtils.normalizeDateIsoOrBlank(rawStartDate)
                    } else if (replaceExisting) {
                        normalizedEffectiveStart
                    } else {
                        ""
                    }
                    val entry = sanitizeTimetableEntry(rawEntry, entryStartDate).copy(
                        id = 0,
                        subjectId = resolvedSubId,
                        startDate = entryStartDate,
                        endDate = DateUtils.normalizeDateIsoOrBlank(rawEntry.endDate),
                        createdAt = if (rawEntry.createdAt > 0) rawEntry.createdAt else System.currentTimeMillis()
                    )

                    val duplicateExisting = existingTimetable.find { existing ->
                        existing.subjectId == entry.subjectId &&
                            existing.dayOfWeek == entry.dayOfWeek &&
                            existing.startTime == entry.startTime &&
                            existing.endTime == entry.endTime &&
                            existing.startDate == entry.startDate &&
                            existing.endDate == entry.endDate &&
                            existing.isActive == entry.isActive
                    }

                    if (duplicateExisting != null) {
                        if (rawEntry.id != 0L) {
                            timetableIdMap[rawEntry.id] = duplicateExisting.id
                        }
                        val enriched = duplicateExisting.copy(
                            roomOverride = duplicateExisting.roomOverride.ifBlank { entry.roomOverride },
                            teacherOverride = duplicateExisting.teacherOverride.ifBlank { entry.teacherOverride },
                            latitude = duplicateExisting.latitude ?: entry.latitude,
                            longitude = duplicateExisting.longitude ?: entry.longitude,
                            locationRadiusMeters = if (duplicateExisting.latitude == null && entry.latitude != null) entry.locationRadiusMeters else duplicateExisting.locationRadiusMeters,
                            autoMarkWindowStart = duplicateExisting.autoMarkWindowStart ?: entry.autoMarkWindowStart,
                            autoMarkWindowEnd = duplicateExisting.autoMarkWindowEnd ?: entry.autoMarkWindowEnd,
                            autoMarkRequiredMinutes = duplicateExisting.autoMarkRequiredMinutes ?: entry.autoMarkRequiredMinutes
                        )
                        if (enriched != duplicateExisting) {
                            repository.updateTimetableEntry(enriched)
                        }
                    } else {
                        val newId = repository.insertTimetableEntry(entry)
                        existingTimetable.add(entry.copy(id = newId))
                        if (rawEntry.id != 0L) {
                            timetableIdMap[rawEntry.id] = newId
                        }
                        importedTimetableCount++
                    }
                }

                // 3. Map and insert sessions & units (pre-grouped O(N + M))
                val unitsBySessionId = units.groupBy { it.sessionId }
                var importedSessionCount = 0

                for (rawSession in sessions) {
                    val resolvedSubId = resolveSubjectId(rawSession.subjectId)
                    val mappedTimetableId = if (rawSession.timetableEntryId != null) {
                        timetableIdMap[rawSession.timetableEntryId]
                    } else {
                        null
                    }

                    val session = sanitizeSession(rawSession).copy(
                        id = 0,
                        subjectId = resolvedSubId,
                        timetableEntryId = mappedTimetableId
                    )

                    val sessionUnits = if (rawSession.id != 0L) {
                        (unitsBySessionId[rawSession.id] ?: emptyList()).sortedBy { it.unitIndex }
                    } else {
                        emptyList()
                    }

                    val preparedUnits = if (sessionUnits.isNotEmpty()) {
                        sessionUnits.map { sanitizeUnit(it, 0) }
                    } else {
                        List(session.expectedUnitCount.coerceIn(1, MAX_UNITS_PER_SESSION)) { idx ->
                            AttendanceUnitEntity(
                                sessionId = 0,
                                unitIndex = idx,
                                status = AttendanceStatus.PRESENT.name
                            )
                        }
                    }

                    repository.createOrUpdateSessionWithUnits(session, preparedUnits)
                    importedSessionCount++
                }

                // 4. Insert deduplicated holidays
                val existingHolidays = repository.allHolidays.first()
                val existingHolidayKeys = existingHolidays.map {
                    Triple(it.date, it.effectiveEndDate(), it.title.trim().lowercase(Locale.US))
                }.toMutableSet()

                var importedHolidayCount = 0
                for (rawHoliday in holidays) {
                    val holiday = sanitizeHoliday(rawHoliday)
                    val key = Triple(holiday.date, holiday.effectiveEndDate(), holiday.title.trim().lowercase(Locale.US))
                    if (existingHolidayKeys.add(key)) {
                        repository.insertHoliday(holiday)
                        importedHolidayCount++
                    }
                }

                // 5. Insert deduplicated events
                val existingEvents = repository.allEvents.first()
                val existingEventKeys = existingEvents.map {
                    listOf(it.date, it.title.trim().lowercase(Locale.US), it.startTime, it.endTime)
                }.toMutableSet()

                for (rawEvent in events) {
                    val event = sanitizeEvent(rawEvent)
                    val key = listOf(event.date, event.title.trim().lowercase(Locale.US), event.startTime, event.endTime)
                    if (existingEventKeys.add(key)) {
                        repository.insertEventRaw(event)
                    }
                }

                Triple(importedTimetableCount, importedSessionCount, importedHolidayCount)
            }

            val (importedTimetableCount, importedSessionCount, importedHolidayCount) = resultCounts

            val msg = buildString {
                val parts = mutableListOf<String>()
                if (importedTimetableCount > 0) parts.add("$importedTimetableCount timetable entries")
                if (importedSessionCount > 0) parts.add("$importedSessionCount attendance sessions")
                if (subjects.isNotEmpty() && importedTimetableCount == 0 && importedSessionCount == 0) parts.add("${subjects.size} subjects")
                if (importedHolidayCount > 0 && parts.isEmpty()) parts.add("$importedHolidayCount holidays")
                if (parts.isEmpty()) {
                    append("Backup restored successfully!")
                } else {
                    append("Successfully imported ${parts.joinToString(" and ")}!")
                }
            }

            Pair(true, msg)
        } catch (e: Exception) {
            e.printStackTrace()
            Pair(false, "Failed to import backup: ${e.localizedMessage ?: e.message}")
        }
    }

    suspend fun exportToJson(repository: AttendSmartlyRepository): String = withContext(Dispatchers.IO) {
        val backup = AttendSmartlyBackup(
            version = 1,
            exportedAt = System.currentTimeMillis(),
            subjects = repository.allSubjects.first(),
            timetableEntries = repository.allTimetableEntries.first(),
            sessions = repository.allSessions.first(),
            units = repository.allUnits.first(),
            holidays = repository.allHolidays.first(),
            events = repository.allEvents.first()
        )
        gson.toJson(backup)
    }

    suspend fun restoreFromJson(
        jsonString: String,
        repository: AttendSmartlyRepository
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            importTimetableFromJson(
                jsonString = jsonString,
                repository = repository,
                effectiveStartDate = DateUtils.todayIso(),
                replaceExisting = false
            )
        } catch (e: Exception) {
            e.printStackTrace()
            Pair(false, "Failed to import backup: ${e.localizedMessage ?: e.message}")
        }
    }

    private fun csvCell(value: String): String = "\"${value.replace("\"", "\"\"")}\""

    suspend fun exportToCsv(repository: AttendSmartlyRepository): String = withContext(Dispatchers.IO) {
        val subjects = repository.allSubjects.first()
        val holidays = repository.allHolidays.first()
        val allSessions = SubjectReportHelper.filterActiveNonHolidaySessions(
            sessions = repository.allSessions.first(),
            holidays = holidays
        )
        val allUnits = repository.allUnits.first()

        val sb = StringBuilder()
        sb.append("Subject Name,Subject Code,Subject Type,Conducted Units,Present Units,Absent Units,Cancelled Units,Event Attended Units,Current Attendance %,Target %,Status\n")

        for (subject in subjects) {
            val subjectSessions = allSessions.filter { it.subjectId == subject.id }
            val sessionIds = subjectSessions.map { it.id }.toSet()
            val subjectUnits = allUnits.filter { sessionIds.contains(it.sessionId) }
            val unitStatuses = subjectUnits.mapNotNull {
                try { AttendanceStatus.valueOf(it.status) } catch (_: Exception) { null }
            }

            val summary = AttendanceCalculator.calculate(unitStatuses, subject.targetPercentage)

            sb.append("${csvCell(subject.name)},")
            sb.append("${csvCell(subject.code)},")
            sb.append("${csvCell(subject.type)},")
            sb.append("${summary.totalConductedUnits},")
            sb.append("${summary.presentUnits},")
            sb.append("${summary.absentUnits},")
            sb.append("${summary.cancelledUnits},")
            sb.append("${summary.eventAttendedUnits},")
            sb.append("${String.format(Locale.US, "%.2f", summary.percentage)}%,")
            sb.append("${subject.targetPercentage}%,")
            sb.append("${csvCell(summary.statusMessage)}\n")
        }

        sb.toString()
    }

    suspend fun exportDataToJson(context: Context, repository: AttendSmartlyRepository, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val json = exportToJson(repository)
        writeTextToUri(context, uri, json)
    }

    suspend fun importDataFromJson(context: Context, repository: AttendSmartlyRepository, uri: Uri): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val json = readTextFromUri(context, uri)
            ?: return@withContext Pair(false, "Could not open or read the selected file.")
        restoreFromJson(json, repository)
    }

    suspend fun exportAttendanceCsv(context: Context, repository: AttendSmartlyRepository, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val csv = exportToCsv(repository)
        writeTextToUri(context, uri, csv)
    }

    /**
     * Generates an organized CSV report with summary stats plus a chronological date-by-date
     * attendance breakdown (Present, Absent, Bunked, Cancelled, Event Attended, Unmarked)
     * grouped cleanly per subject.
     */
    suspend fun exportDetailedReportToCsv(
        repository: AttendSmartlyRepository,
        subjectId: Long? = null,
        trackBySemester: Boolean = false,
        semesterStartDate: String = "",
        semesterEndDate: String = ""
    ): String = withContext(Dispatchers.IO) {
        val subjects = repository.allSubjects.first()
        val sessions = repository.allSessions.first()
        val units = repository.allUnits.first()
        val events = repository.allEvents.first()
        val holidays = repository.allHolidays.first()

        val reports = SubjectReportHelper.buildSubjectReports(
            subjects = subjects,
            sessions = sessions,
            units = units,
            events = events,
            holidays = holidays,
            trackBySemester = trackBySemester,
            semesterStartDate = semesterStartDate,
            semesterEndDate = semesterEndDate,
            subjectIdFilter = subjectId,
            includeArchivedSubjects = false,
            sortDescending = false
        )

        val scopeLabel = if (subjectId != null && reports.size == 1) {
            val sub = reports.first().subject
            if (sub.code.isNotBlank()) "${sub.name} (${sub.code})" else sub.name
        } else {
            "All Subjects"
        }

        val sb = StringBuilder()
        sb.append("${csvCell("AttendSmartly - Detailed Subject Attendance Report")}\n")
        sb.append("${csvCell("Generated On")},${csvCell(DateUtils.todayIso())}\n")
        sb.append("${csvCell("Scope")},${csvCell(scopeLabel)}\n\n")

        if (reports.isEmpty()) {
            sb.append("${csvCell("No subjects or attendance records found for the selected filter.")}\n")
            return@withContext sb.toString()
        }

        if (reports.size > 1) {
            sb.append("${csvCell("SUBJECT SUMMARY")}\n")
            sb.append("Subject Name,Subject Code,Subject Type,Conducted Units,Present Units,Absent Units,Cancelled Units,Event Attended Units,Current Attendance %,Target %,Status\n")
            for (report in reports) {
                val sub = report.subject
                val summary = report.summary
                sb.append("${csvCell(sub.name)},")
                sb.append("${csvCell(sub.code)},")
                sb.append("${csvCell(sub.type)},")
                sb.append("${summary.totalConductedUnits},")
                sb.append("${summary.presentUnits},")
                sb.append("${summary.absentUnits},")
                sb.append("${summary.cancelledUnits},")
                sb.append("${summary.eventAttendedUnits},")
                sb.append("${String.format(Locale.US, "%.2f", summary.percentage)}%,")
                sb.append("${String.format(Locale.US, "%.0f", sub.targetPercentage)}%,")
                sb.append("${csvCell(summary.statusMessage)}\n")
            }
            sb.append("\n")
        }

        for (report in reports) {
            val sub = report.subject
            val summary = report.summary
            val subjectHeader = buildString {
                append("SUBJECT: ${sub.name}")
                if (sub.code.isNotBlank()) append(" (${sub.code})")
                append(" [${sub.type}]")
            }
            sb.append("${csvCell(subjectHeader)}\n")
            sb.append(
                listOf(
                    csvCell("Summary"),
                    csvCell("Conducted: ${summary.totalConductedUnits}"),
                    csvCell("Present: ${summary.presentUnits}"),
                    csvCell("Absent: ${summary.absentUnits}"),
                    csvCell("Cancelled: ${summary.cancelledUnits}"),
                    csvCell("Event Attended: ${summary.eventAttendedUnits}"),
                    csvCell("Attendance: ${String.format(Locale.US, "%.2f", summary.percentage)}%"),
                    csvCell("Target: ${String.format(Locale.US, "%.0f", sub.targetPercentage)}%")
                ).joinToString(",")
            )
            sb.append("\n")
            sb.append("Date,Day,Start Time,End Time,Attendance Status,Unit Breakdown,Present Units,Absent Units,Bunked Units,Cancelled Units,Event Attended Units,Unmarked Units,Event / Notes,Rescheduled Info\n")

            if (report.rows.isEmpty()) {
                sb.append("${csvCell("No sessions recorded yet")}\n")
            } else {
                for (row in report.rows) {
                    val sess = row.session
                    val dayName = DateUtils.getDayOfWeekName(DateUtils.getDayOfWeekInt(sess.sessionDate))
                    val unitBreakdown = row.unitStatuses.mapIndexed { idx, st ->
                        "Unit ${idx + 1}: ${st.displayLabel}"
                    }.joinToString(" | ")

                    val eventAndNotes = buildList {
                        row.holidayTitle?.let { add("Holiday: $it (Not counted)") }
                        row.matchedEvent?.let { ev ->
                            val details = listOfNotNull(
                                "Event: ${ev.title}",
                                ev.location.takeIf { it.isNotBlank() },
                                ev.organizer.takeIf { it.isNotBlank() }
                            ).joinToString(" - ")
                            add(details)
                        }
                        val note = sess.notes.trim()
                        if (note.isNotBlank() && row.matchedEvent?.let { note == "Event: ${it.title}" } != true) {
                            add(note)
                        }
                    }.joinToString(" | ")

                    val rescheduledInfo = when {
                        sess.isRescheduled && sess.originalDate != null -> {
                            "Rescheduled from ${sess.originalDate} ${DateUtils.formatTime(sess.originalTime ?: "")}".trim()
                        }
                        sess.rescheduledToDate != null -> {
                            "Moved to ${sess.rescheduledToDate} ${DateUtils.formatTime(sess.rescheduledToTime ?: "")}".trim()
                        }
                        else -> ""
                    }

                    sb.append(
                        listOf(
                            csvCell(sess.sessionDate),
                            csvCell(dayName),
                            csvCell(DateUtils.formatTime(sess.startTime)),
                            csvCell(DateUtils.formatTime(sess.endTime)),
                            csvCell(row.statusLabel),
                            csvCell(unitBreakdown),
                            row.presentUnits.toString(),
                            row.absentUnits.toString(),
                            row.bunkedUnits.toString(),
                            row.cancelledUnits.toString(),
                            row.eventAttendedUnits.toString(),
                            row.unmarkedUnits.toString(),
                            csvCell(eventAndNotes),
                            csvCell(rescheduledInfo)
                        ).joinToString(",")
                    )
                    sb.append("\n")
                }
            }
            sb.append("\n")
        }

        sb.toString()
    }

    suspend fun exportDetailedAttendanceCsv(
        context: Context,
        repository: AttendSmartlyRepository,
        uri: Uri,
        subjectId: Long? = null,
        trackBySemester: Boolean = false,
        semesterStartDate: String = "",
        semesterEndDate: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val csv = exportDetailedReportToCsv(
            repository = repository,
            subjectId = subjectId,
            trackBySemester = trackBySemester,
            semesterStartDate = semesterStartDate,
            semesterEndDate = semesterEndDate
        )
        writeTextToUri(context, uri, csv)
    }

    suspend fun writeTextToUri(context: Context, uri: Uri, content: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val stream = context.contentResolver.openOutputStream(uri) ?: return@withContext false
            stream.use { outputStream ->
                outputStream.write(content.toByteArray(StandardCharsets.UTF_8))
                outputStream.flush()
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun readTextFromUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
                    reader.readText().trim().removePrefix("\uFEFF")
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
