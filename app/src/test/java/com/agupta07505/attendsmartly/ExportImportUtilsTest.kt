/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly

import com.agupta07505.attendsmartly.data.local.dao.AttendanceDao
import com.agupta07505.attendsmartly.data.local.dao.EventDao
import com.agupta07505.attendsmartly.data.local.dao.HolidayDao
import com.agupta07505.attendsmartly.data.local.dao.SubjectDao
import com.agupta07505.attendsmartly.data.local.dao.TimetableDao
import com.agupta07505.attendsmartly.data.local.entity.AttendanceSessionEntity
import com.agupta07505.attendsmartly.data.local.entity.AttendanceUnitEntity
import com.agupta07505.attendsmartly.data.local.entity.EventEntity
import com.agupta07505.attendsmartly.data.local.entity.HolidayEntity
import com.agupta07505.attendsmartly.data.local.entity.SubjectEntity
import com.agupta07505.attendsmartly.data.local.entity.TimetableEntryEntity
import com.agupta07505.attendsmartly.data.repository.AttendSmartlyRepository
import com.agupta07505.attendsmartly.domain.model.AttendanceStatus
import com.agupta07505.attendsmartly.util.ExportImportUtils
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportImportUtilsTest {

    @Test
    fun testSanitizeOlderTimetableEntryWithNulls() {
        // Simulating an entity deserialized by Gson from older JSON where isActive and startDate were missing
        val rawJson = """
            {
                "id": 1,
                "subjectId": 2,
                "dayOfWeek": 1,
                "startTime": "09:00",
                "endTime": "10:00"
            }
        """.trimIndent()

        val gson = Gson()
        val deserialized = gson.fromJson(rawJson, TimetableEntryEntity::class.java)

        val sanitized = ExportImportUtils.sanitizeTimetableEntry(deserialized, defaultStartDate = "2026-08-20")

        assertTrue(sanitized.isActive)
        assertEquals("2026-08-20", sanitized.startDate)
        assertEquals("", sanitized.endDate)
        assertEquals("", sanitized.notes)
        assertEquals("", sanitized.roomOverride)
        assertEquals("", sanitized.teacherOverride)
        assertEquals(1, sanitized.attendanceUnitCount)
    }

    @Test
    fun testSanitizeOlderAttendanceSessionWithNulls() {
        val rawJson = """
            {
                "id": 5,
                "subjectId": 2,
                "sessionDate": "2026-08-15",
                "startTime": "10:00",
                "endTime": "11:00",
                "expectedUnitCount": 1
            }
        """.trimIndent()

        val gson = Gson()
        val deserialized = gson.fromJson(rawJson, AttendanceSessionEntity::class.java)

        val sanitized = ExportImportUtils.sanitizeSession(deserialized)

        assertEquals("", sanitized.notes)
        assertEquals("", sanitized.rescheduledReason)
        assertEquals(false, sanitized.isRescheduled)
        assertEquals("2026-08-15", sanitized.sessionDate)
    }

    @Test
    fun testSanitizeOlderSubjectWithNulls() {
        val rawJson = """
            {
                "id": 2,
                "name": "Database Systems"
            }
        """.trimIndent()

        val gson = Gson()
        val deserialized = gson.fromJson(rawJson, SubjectEntity::class.java)

        val sanitized = ExportImportUtils.sanitizeSubject(deserialized)

        assertEquals("Database Systems", sanitized.name)
        assertEquals("", sanitized.code)
        assertEquals("Lecture", sanitized.type)
        assertEquals("", sanitized.teacherName)
        assertEquals("", sanitized.room)
        assertEquals(75.0, sanitized.targetPercentage, 0.01)
        assertEquals(60, sanitized.attendanceUnitMinutes)
        assertEquals(1, sanitized.defaultAttendanceUnits)
    }

    @Test
    fun testSanitizeUnitStatus() {
        val u1 = AttendanceUnitEntity(sessionId = 1, unitIndex = 0, status = "PRESENT")
        val u2 = AttendanceUnitEntity(sessionId = 1, unitIndex = 1, status = "bunked")
        val u3 = AttendanceUnitEntity(sessionId = 1, unitIndex = 2, status = "")

        assertEquals("PRESENT", ExportImportUtils.sanitizeUnit(u1, 10).status)
        assertEquals("ABSENT", ExportImportUtils.sanitizeUnit(u2, 10).status)
        assertEquals("UNMARKED", ExportImportUtils.sanitizeUnit(u3, 10).status)
    }

    @Test
    fun testSanitizeHolidayWithNulls() {
        val rawJson = """
            {
                "id": 1,
                "notes": null
            }
        """.trimIndent()

        val gson = Gson()
        val deserialized = gson.fromJson(rawJson, com.agupta07505.attendsmartly.data.local.entity.HolidayEntity::class.java)
        val sanitized = ExportImportUtils.sanitizeHoliday(deserialized)

        assertEquals("Holiday", sanitized.title)
        assertEquals("", sanitized.notes)
        assertTrue(sanitized.date.isNotBlank())
    }

    @Test
    fun testSanitizeExtendedUnitStatuses() {
        val u1 = AttendanceUnitEntity(sessionId = 1, unitIndex = 0, status = "ATTENDED")
        val u2 = AttendanceUnitEntity(sessionId = 1, unitIndex = 1, status = "MISSED")
        val u3 = AttendanceUnitEntity(sessionId = 1, unitIndex = 2, status = "CANCELED")
        val u4 = AttendanceUnitEntity(sessionId = 1, unitIndex = 3, status = "YES")
        val u5 = AttendanceUnitEntity(sessionId = 1, unitIndex = 4, status = "NO")
        val u6 = AttendanceUnitEntity(sessionId = 1, unitIndex = 5, status = "EVENT_ATTENDED")
        val u7 = AttendanceUnitEntity(sessionId = 1, unitIndex = 6, status = "OD")

        assertEquals("PRESENT", ExportImportUtils.sanitizeUnit(u1, 10).status)
        assertEquals("ABSENT", ExportImportUtils.sanitizeUnit(u2, 10).status)
        assertEquals("CANCELLED", ExportImportUtils.sanitizeUnit(u3, 10).status)
        assertEquals("PRESENT", ExportImportUtils.sanitizeUnit(u4, 10).status)
        assertEquals("ABSENT", ExportImportUtils.sanitizeUnit(u5, 10).status)
        assertEquals("EVENT_ATTENDED", ExportImportUtils.sanitizeUnit(u6, 10).status)
        assertEquals("EVENT_ATTENDED", ExportImportUtils.sanitizeUnit(u7, 10).status)
    }

    @Test
    fun testEventBackupExportAndRestoreRoundTrip() = runBlocking {
        val repo = createInMemoryRepository()
        val subId = repo.insertSubject(SubjectEntity(name = "Algorithms", code = "CS301"))
        val sessId = repo.createOrUpdateSessionWithUnits(
            AttendanceSessionEntity(
                subjectId = subId,
                sessionDate = "2026-12-06",
                startTime = "10:00",
                endTime = "11:00",
                expectedUnitCount = 1,
                notes = "Event: Hackathon"
            ),
            listOf(AttendanceUnitEntity(sessionId = 0, unitIndex = 0, status = "EVENT_ATTENDED"))
        )
        assertTrue(sessId > 0)
        repo.insertEventRaw(
            EventEntity(
                date = "2026-12-06",
                title = "Hackathon",
                startTime = "09:30",
                endTime = "16:00",
                location = "Main Hall",
                organizer = "IEEE",
                notes = "Winner"
            )
        )

        val json = ExportImportUtils.exportToJson(repo)
        val restoredRepo = createInMemoryRepository()
        val (ok, msg) = ExportImportUtils.restoreFromJson(json, restoredRepo)
        assertTrue("Restore failed: $msg", ok)

        val restoredEvents = restoredRepo.allEvents.first()
        assertEquals(1, restoredEvents.size)
        assertEquals("Hackathon", restoredEvents[0].title)
        assertEquals("09:30", restoredEvents[0].startTime)
        assertEquals("16:00", restoredEvents[0].endTime)
        assertEquals("Main Hall", restoredEvents[0].location)
        assertEquals("IEEE", restoredEvents[0].organizer)
        assertEquals("Winner", restoredEvents[0].notes)

        val restoredUnits = restoredRepo.allUnits.first()
        assertEquals(1, restoredUnits.size)
        assertEquals("EVENT_ATTENDED", restoredUnits[0].status)

        // Second restore should not duplicate identical event
        ExportImportUtils.restoreFromJson(json, restoredRepo)
        assertEquals(1, restoredRepo.allEvents.first().size)
    }

    @Test
    fun testDetailedSubjectReportCsvExport() = runBlocking {
        val repo = createInMemoryRepository()
        val mathId = repo.insertSubject(SubjectEntity(name = "Mathematics", code = "MA101", targetPercentage = 75.0))
        val csId = repo.insertSubject(SubjectEntity(name = "Operating Systems", code = "CS301", targetPercentage = 80.0))

        repo.createOrUpdateSessionWithUnits(
            AttendanceSessionEntity(subjectId = mathId, sessionDate = "2026-12-01", startTime = "09:00", endTime = "10:00", expectedUnitCount = 1),
            listOf(AttendanceUnitEntity(sessionId = 0, unitIndex = 0, status = "PRESENT"))
        )
        repo.createOrUpdateSessionWithUnits(
            AttendanceSessionEntity(subjectId = mathId, sessionDate = "2026-12-02", startTime = "09:00", endTime = "10:00", expectedUnitCount = 1),
            listOf(AttendanceUnitEntity(sessionId = 0, unitIndex = 0, status = "ABSENT"))
        )
        repo.createOrUpdateSessionWithUnits(
            AttendanceSessionEntity(subjectId = csId, sessionDate = "2026-12-06", startTime = "10:00", endTime = "11:00", expectedUnitCount = 1, notes = "Event: Tech Symposium"),
            listOf(AttendanceUnitEntity(sessionId = 0, unitIndex = 0, status = "EVENT_ATTENDED"))
        )
        repo.insertEventRaw(
            EventEntity(date = "2026-12-06", title = "Tech Symposium", startTime = "09:30", endTime = "15:00", location = "Auditorium")
        )

        val fullCsv = ExportImportUtils.exportDetailedReportToCsv(repo)
        assertTrue(fullCsv.contains("SUBJECT SUMMARY"))
        assertTrue(fullCsv.contains("SUBJECT: Mathematics (MA101)"))
        assertTrue(fullCsv.contains("SUBJECT: Operating Systems (CS301)"))
        assertTrue(fullCsv.contains("\"2026-12-01\""))
        assertTrue(fullCsv.contains("\"Present\""))
        assertTrue(fullCsv.contains("\"2026-12-02\""))
        assertTrue(fullCsv.contains("\"Absent\""))
        assertTrue(fullCsv.contains("\"2026-12-06\""))
        assertTrue(fullCsv.contains("\"Event Attended\""))
        assertTrue(fullCsv.contains("Event: Tech Symposium - Auditorium"))

        // Single-subject export contains only the targeted subject
        val singleCsv = ExportImportUtils.exportDetailedReportToCsv(repo, subjectId = mathId)
        assertTrue(singleCsv.contains("SUBJECT: Mathematics (MA101)"))
        assertTrue(!singleCsv.contains("SUBJECT: Operating Systems"))
    }

    @Test
    fun testV12BackupWithMissingFieldsAndNullsDeserialization() {
        // Simulating a realistic v1.2 backup JSON where newer fields are missing
        val v12Json = """
            {
                "version": 1,
                "exportedAt": 1724140000000,
                "subjects": [
                    {
                        "id": 1,
                        "name": "Machine Learning",
                        "code": "CS401",
                        "type": "Lecture",
                        "colorValue": 4280391411,
                        "targetPercentage": 75.0
                    }
                ],
                "timetableEntries": [
                    {
                        "id": 101,
                        "subjectId": 1,
                        "dayOfWeek": 1,
                        "startTime": "09:00",
                        "endTime": "10:00",
                        "attendanceUnitCount": 1
                    }
                ],
                "sessions": [
                    {
                        "id": 201,
                        "subjectId": 1,
                        "timetableEntryId": 101,
                        "sessionDate": "2026-08-18",
                        "startTime": "09:00",
                        "endTime": "10:00",
                        "expectedUnitCount": 1
                    }
                ],
                "units": [
                    {
                        "id": 301,
                        "sessionId": 201,
                        "unitIndex": 0,
                        "status": "PRESENT"
                    }
                ],
                "holidays": [
                    {
                        "id": 401,
                        "date": "2026-08-15",
                        "title": "Independence Day"
                    }
                ]
            }
        """.trimIndent()

        val jsonElement = com.google.gson.JsonParser.parseString(v12Json)
        assertTrue(jsonElement.isJsonObject)
        val obj = jsonElement.asJsonObject

        val subjectsJson = obj.get("subjects").asJsonArray
        val parsedSubjects = ExportImportUtils.parseJsonArray(subjectsJson, SubjectEntity::class.java)

        assertEquals(1, parsedSubjects.size)
        val sanitizedSub = ExportImportUtils.sanitizeSubject(parsedSubjects[0])
        assertEquals("Machine Learning", sanitizedSub.name)
        assertEquals("CS401", sanitizedSub.code)
        assertEquals("Lecture", sanitizedSub.type)
        assertEquals("Book", sanitizedSub.iconName)
        assertEquals(60, sanitizedSub.defaultSessionDurationMinutes)

        val timetableJson = obj.get("timetableEntries").asJsonArray
        val parsedEntries = ExportImportUtils.parseJsonArray(timetableJson, TimetableEntryEntity::class.java)
        assertEquals(1, parsedEntries.size)
        val sanitizedEntry = ExportImportUtils.sanitizeTimetableEntry(parsedEntries[0])
        assertTrue(sanitizedEntry.isActive)
        assertEquals("09:00", sanitizedEntry.startTime)
        assertEquals("10:00", sanitizedEntry.endTime)

        val sessionsJson = obj.get("sessions").asJsonArray
        val parsedSessions = ExportImportUtils.parseJsonArray(sessionsJson, AttendanceSessionEntity::class.java)
        assertEquals(1, parsedSessions.size)
        val sanitizedSession = ExportImportUtils.sanitizeSession(parsedSessions[0])
        assertEquals("2026-08-18", sanitizedSession.sessionDate)
        assertEquals(false, sanitizedSession.isRescheduled)
        assertEquals("", sanitizedSession.rescheduledReason)

        val unitsJson = obj.get("units").asJsonArray
        val parsedUnits = ExportImportUtils.parseJsonArray(unitsJson, AttendanceUnitEntity::class.java)
        assertEquals(1, parsedUnits.size)
        val sanitizedUnit = ExportImportUtils.sanitizeUnit(parsedUnits[0], 201)
        assertEquals("PRESENT", sanitizedUnit.status)

        val holidaysJson = obj.get("holidays").asJsonArray
        val parsedHolidays = ExportImportUtils.parseJsonArray(holidaysJson, com.agupta07505.attendsmartly.data.local.entity.HolidayEntity::class.java)
        assertEquals(1, parsedHolidays.size)
        val sanitizedHoliday = ExportImportUtils.sanitizeHoliday(parsedHolidays[0])
        assertEquals("Independence Day", sanitizedHoliday.title)
        assertEquals("2026-08-15", sanitizedHoliday.date)
    }

    @Test
    fun testFullBackupRoundTripSerialization() {
        val subject = SubjectEntity(
            id = 10,
            name = "Advanced Algorithms",
            code = "CS501",
            type = "Lecture",
            teacherName = "Prof. Turing",
            room = "Room-404",
            colorValue = 0xFF4CAF50L,
            targetPercentage = 80.0
        )
        val entry = TimetableEntryEntity(
            id = 20,
            subjectId = 10,
            dayOfWeek = 2,
            startTime = "10:00",
            endTime = "12:00",
            attendanceUnitCount = 2
        )
        val session = AttendanceSessionEntity(
            id = 30,
            subjectId = 10,
            timetableEntryId = 20,
            sessionDate = "2026-08-20",
            startTime = "10:00",
            endTime = "12:00",
            expectedUnitCount = 2
        )
        val unit1 = AttendanceUnitEntity(id = 40, sessionId = 30, unitIndex = 0, status = "PRESENT")
        val unit2 = AttendanceUnitEntity(id = 41, sessionId = 30, unitIndex = 1, status = "ABSENT")
        val holiday = com.agupta07505.attendsmartly.data.local.entity.HolidayEntity(id = 50, date = "2026-08-15", title = "Independence Day")

        val backup = com.agupta07505.attendsmartly.util.AttendSmartlyBackup(
            version = 1,
            exportedAt = System.currentTimeMillis(),
            subjects = listOf(subject),
            timetableEntries = listOf(entry),
            sessions = listOf(session),
            units = listOf(unit1, unit2),
            holidays = listOf(holiday)
        )

        val gson = Gson()
        val json = gson.toJson(backup)
        val deserialized = gson.fromJson(json, com.agupta07505.attendsmartly.util.AttendSmartlyBackup::class.java)

        assertEquals(1, deserialized.subjects.size)
        assertEquals("Advanced Algorithms", deserialized.subjects[0].name)
        assertEquals(1, deserialized.timetableEntries.size)
        assertEquals(2, deserialized.timetableEntries[0].attendanceUnitCount)
        assertEquals(1, deserialized.sessions.size)
        assertEquals("2026-08-20", deserialized.sessions[0].sessionDate)
        assertEquals(2, deserialized.units.size)
        assertEquals("PRESENT", deserialized.units[0].status)
        assertEquals("ABSENT", deserialized.units[1].status)
        assertEquals(1, deserialized.holidays.size)
        assertEquals("Independence Day", deserialized.holidays[0].title)
    }

    @Test
    fun testImportActualHelperBackupFile() {
        val backupFile = java.io.File("A:\\AttendSmartly\\helper\\AttendSmartly_backup.json")
        if (backupFile.exists()) {
            val jsonContent = backupFile.readText()
            val gson = Gson()
            val backup = gson.fromJson(jsonContent, com.agupta07505.attendsmartly.util.AttendSmartlyBackup::class.java)

            org.junit.Assert.assertNotNull(backup)
            assertTrue("Should contain subjects", backup.subjects.isNotEmpty())
            assertTrue("Should contain timetable entries", backup.timetableEntries.isNotEmpty())
            assertTrue("Should contain sessions", backup.sessions.isNotEmpty())
            assertTrue("Should contain units", backup.units.isNotEmpty())

            // Sanitize all entities to ensure no NPE or SQLite constraints
            val sanitizedSubjects = backup.subjects.map { ExportImportUtils.sanitizeSubject(it) }
            val sanitizedTimetable = backup.timetableEntries.map { ExportImportUtils.sanitizeTimetableEntry(it) }
            val sanitizedSessions = backup.sessions.map { ExportImportUtils.sanitizeSession(it) }
            val sanitizedUnits = backup.units.map { ExportImportUtils.sanitizeUnit(it, it.sessionId) }

            assertEquals(backup.subjects.size, sanitizedSubjects.size)
            assertEquals(backup.timetableEntries.size, sanitizedTimetable.size)
            assertEquals(backup.sessions.size, sanitizedSessions.size)
            assertEquals(backup.units.size, sanitizedUnits.size)
        }
    }

    @Test
    fun testMalformedJsonWithCorruptedHeaderRecovery() {
        val corruptedJson = """
            {
              "exportedAt": 1787195259305,
              "holidays": [],
              "sessions": [],
              "subjects": [],
              "timetableEntries": [],
              "units": [],
              "version": 1
            }ctedUnitCount": 1,
                  "id": 177,
                  "notes": "",
                  "sessionDate": "2026-10-08",
                  "startTime": "10:00",
                  "subjectId": 75,
                  "timetableEntryId": 204,
                  "updatedAt": 1786595641840
                }
              ],
              "subjects": [
                {
                  "id": 75,
                  "name": "COA",
                  "targetPercentage": 75.0
                }
              ],
              "timetableEntries": [
                {
                  "id": 204,
                  "subjectId": 75,
                  "dayOfWeek": 4,
                  "startTime": "10:00",
                  "endTime": "11:00"
                }
              ],
              "units": [
                {
                  "id": 1,
                  "sessionId": 177,
                  "unitIndex": 0,
                  "status": "PRESENT"
                }
              ]
            }
        """.trimIndent()

        val repaired = ExportImportUtils.autoRepairJson(corruptedJson)
        val subjects = mutableListOf<SubjectEntity>()
        val timetable = mutableListOf<TimetableEntryEntity>()
        val sessions = mutableListOf<AttendanceSessionEntity>()
        val units = mutableListOf<AttendanceUnitEntity>()
        val holidays = mutableListOf<HolidayEntity>()

        ExportImportUtils.extractEntitiesFromMalformedJson(repaired, subjects, timetable, sessions, units, holidays)

        assertEquals(1, subjects.size)
        assertEquals("COA", subjects[0].name)
        assertEquals(1, timetable.size)
        assertEquals(204L, timetable[0].id)
        assertEquals(1, sessions.size)
        assertEquals("2026-10-08", sessions[0].sessionDate)
        assertEquals(1, units.size)
        assertEquals("PRESENT", units[0].status)
    }

    @Test
    fun testTimetableEntryRescheduleAndEffectiveDateSanitization() {
        val originalEntry = TimetableEntryEntity(
            id = 10,
            subjectId = 1,
            dayOfWeek = 1, // Monday
            startTime = "10:00",
            endTime = "11:00",
            startDate = "2026-08-01",
            endDate = ""
        )

        // Rescheduled / Moved to Friday starting from 2026-08-22
        val movedEntry = originalEntry.copy(
            id = 0,
            dayOfWeek = 5, // Friday
            startDate = "2026-08-22",
            endDate = ""
        )

        val sanitizedOriginal = ExportImportUtils.sanitizeTimetableEntry(originalEntry.copy(endDate = "2026-08-21"))
        val sanitizedMoved = ExportImportUtils.sanitizeTimetableEntry(movedEntry)

        assertEquals("2026-08-21", sanitizedOriginal.endDate)
        assertEquals(1, sanitizedOriginal.dayOfWeek)

        assertEquals("2026-08-22", sanitizedMoved.startDate)
        assertEquals("", sanitizedMoved.endDate)
        assertEquals(5, sanitizedMoved.dayOfWeek)
        assertTrue(sanitizedMoved.isActive)
    }

    @Test
    fun testSanitizeLocationOnSubjectAndTimetableEntry() {
        val validSubject = SubjectEntity(
            id = 1,
            name = "Robotics",
            latitude = 28.6139,
            longitude = 77.2090,
            locationRadiusMeters = 100
        )
        val sanitizedSub = ExportImportUtils.sanitizeSubject(validSubject)
        assertEquals(28.6139, sanitizedSub.latitude!!, 0.0001)
        assertEquals(77.2090, sanitizedSub.longitude!!, 0.0001)
        assertEquals(100, sanitizedSub.locationRadiusMeters)

        // Invalid coordinates and negative radius
        val invalidSubject = SubjectEntity(
            id = 2,
            name = "Physics",
            latitude = 195.0, // Out of bounds
            longitude = -250.0, // Out of bounds
            locationRadiusMeters = -10
        )
        val sanitizedInvalid = ExportImportUtils.sanitizeSubject(invalidSubject)
        org.junit.Assert.assertNull(sanitizedInvalid.latitude)
        org.junit.Assert.assertNull(sanitizedInvalid.longitude)
        assertEquals(50, sanitizedInvalid.locationRadiusMeters)

        val entry = TimetableEntryEntity(
            id = 10,
            subjectId = 1,
            dayOfWeek = 1,
            startTime = "09:00",
            endTime = "10:00",
            latitude = 12.9716,
            longitude = 77.5946,
            locationRadiusMeters = 75
        )
        val sanitizedEntry = ExportImportUtils.sanitizeTimetableEntry(entry)
        assertEquals(12.9716, sanitizedEntry.latitude!!, 0.0001)
        assertEquals(77.5946, sanitizedEntry.longitude!!, 0.0001)
        assertEquals(75, sanitizedEntry.locationRadiusMeters)

        // Tight classroom radii (5m, 10m, 20m, and 1m..5000m custom bounds) should be preserved
        listOf(1, 5, 10, 20, 5000).forEach { validRadius ->
            val subWithRadius = ExportImportUtils.sanitizeSubject(
                validSubject.copy(locationRadiusMeters = validRadius)
            )
            assertEquals(validRadius, subWithRadius.locationRadiusMeters)

            val slotWithRadius = ExportImportUtils.sanitizeTimetableEntry(
                entry.copy(locationRadiusMeters = validRadius)
            )
            assertEquals(validRadius, slotWithRadius.locationRadiusMeters)
        }

        // Zero or > 5000m radius should fall back to default 50m
        assertEquals(50, ExportImportUtils.sanitizeSubject(validSubject.copy(locationRadiusMeters = 0)).locationRadiusMeters)
        assertEquals(50, ExportImportUtils.sanitizeSubject(validSubject.copy(locationRadiusMeters = 5001)).locationRadiusMeters)
        assertEquals(50, ExportImportUtils.sanitizeTimetableEntry(entry.copy(locationRadiusMeters = 0)).locationRadiusMeters)
    }

    @Test
    fun testSanitizeSessionAutoMarked() {
        val session = AttendanceSessionEntity(
            id = 1,
            subjectId = 1,
            sessionDate = "2026-09-22",
            startTime = "09:00",
            endTime = "10:00",
            autoMarked = true
        )
        val sanitized = ExportImportUtils.sanitizeSession(session)
        assertTrue(sanitized.autoMarked)
    }

    @Test
    fun testLocationBackupRoundTripSerialization() {
        val subject = SubjectEntity(
            id = 10,
            name = "Computer Architecture",
            latitude = 28.5450,
            longitude = 77.1926,
            locationRadiusMeters = 60
        )
        val entry = TimetableEntryEntity(
            id = 20,
            subjectId = 10,
            dayOfWeek = 3,
            startTime = "11:00",
            endTime = "12:00",
            latitude = 28.5452,
            longitude = 77.1928,
            locationRadiusMeters = 40
        )
        val session = AttendanceSessionEntity(
            id = 30,
            subjectId = 10,
            timetableEntryId = 20,
            sessionDate = "2026-09-22",
            startTime = "11:00",
            endTime = "12:00",
            autoMarked = true
        )

        val backup = com.agupta07505.attendsmartly.util.AttendSmartlyBackup(
            version = 1,
            exportedAt = System.currentTimeMillis(),
            subjects = listOf(subject),
            timetableEntries = listOf(entry),
            sessions = listOf(session)
        )

        val gson = Gson()
        val json = gson.toJson(backup)
        val deserialized = gson.fromJson(json, com.agupta07505.attendsmartly.util.AttendSmartlyBackup::class.java)

        assertEquals(1, deserialized.subjects.size)
        assertEquals(28.5450, deserialized.subjects[0].latitude!!, 0.0001)
        assertEquals(77.1926, deserialized.subjects[0].longitude!!, 0.0001)
        assertEquals(60, deserialized.subjects[0].locationRadiusMeters)

        assertEquals(1, deserialized.timetableEntries.size)
        assertEquals(28.5452, deserialized.timetableEntries[0].latitude!!, 0.0001)
        assertEquals(77.1928, deserialized.timetableEntries[0].longitude!!, 0.0001)
        assertEquals(40, deserialized.timetableEntries[0].locationRadiusMeters)

        assertEquals(1, deserialized.sessions.size)
        assertTrue(deserialized.sessions[0].autoMarked)
    }

    @Test
    fun testOlderBackupWithoutLocationDeserializesGracefullyWithDefaults() {
        val legacyJson = """
            {
                "version": 1,
                "exportedAt": 1724140000000,
                "subjects": [
                    {
                        "id": 1,
                        "name": "Linear Algebra"
                    }
                ],
                "timetableEntries": [
                    {
                        "id": 101,
                        "subjectId": 1,
                        "dayOfWeek": 2,
                        "startTime": "09:00",
                        "endTime": "10:00"
                    }
                ],
                "sessions": [
                    {
                        "id": 201,
                        "subjectId": 1,
                        "sessionDate": "2026-08-20",
                        "startTime": "09:00",
                        "endTime": "10:00"
                    }
                ]
            }
        """.trimIndent()

        val gson = Gson()
        val deserialized = gson.fromJson(legacyJson, com.agupta07505.attendsmartly.util.AttendSmartlyBackup::class.java)
        val sanitizedSub = ExportImportUtils.sanitizeSubject(deserialized.subjects[0])
        val sanitizedEntry = ExportImportUtils.sanitizeTimetableEntry(deserialized.timetableEntries[0])
        val sanitizedSession = ExportImportUtils.sanitizeSession(deserialized.sessions[0])

        org.junit.Assert.assertNull(sanitizedSub.latitude)
        org.junit.Assert.assertNull(sanitizedSub.longitude)
        assertEquals(50, sanitizedSub.locationRadiusMeters)

        org.junit.Assert.assertNull(sanitizedEntry.latitude)
        org.junit.Assert.assertNull(sanitizedEntry.longitude)
        assertEquals(50, sanitizedEntry.locationRadiusMeters)

        org.junit.Assert.assertFalse(sanitizedSession.autoMarked)
    }

    @Test
    fun testSanitizeNormalizesLegacyTimesAndDates() {
        val legacyEntry = TimetableEntryEntity(
            id = 1,
            subjectId = 1,
            dayOfWeek = 1,
            startTime = "9:00",
            endTime = "2:30 PM",
            startDate = "2026/8/5",
            autoMarkWindowStart = "10:00",
            autoMarkWindowEnd = "10:10",
            autoMarkRequiredMinutes = 10
        )
        val sanitized = ExportImportUtils.sanitizeTimetableEntry(legacyEntry)
        assertEquals("09:00", sanitized.startTime)
        assertEquals("14:30", sanitized.endTime)
        assertEquals("2026-08-05", sanitized.startDate)
        assertEquals("10:00", sanitized.autoMarkWindowStart)
        assertEquals("10:10", sanitized.autoMarkWindowEnd)
        assertEquals(10, sanitized.autoMarkRequiredMinutes)
    }

    @Test
    fun testRestoreLegacyBackupWithQuirkyTypesAndRepeatedRestoreIsIdempotent() = runBlocking {
        val repo = createInMemoryRepository()

        val legacyQuirkyJson = """
            {
              "version": 1,
              "exportedAt": 1724140000000,
              "subjects": [
                {
                  "id": 10,
                  "name": "DAA",
                  "type": "Lecture",
                  "colorValue": "#FF2196F3",
                  "targetPercentage": "75",
                  "isArchived": 0
                },
                {
                  "id": 11,
                  "name": "DAA",
                  "type": "Lab",
                  "colorValue": 4283215696,
                  "targetPercentage": null,
                  "isArchived": "false"
                }
              ],
              "timetableEntries": [
                {
                  "id": 100,
                  "subjectId": 10,
                  "dayOfWeek": 1,
                  "startTime": "9:00",
                  "endTime": "11:00",
                  "attendanceUnitCount": 2,
                  "isActive": 1
                }
              ],
              "sessions": [
                {
                  "id": 200,
                  "subjectId": 10,
                  "timetableEntryId": 100,
                  "sessionDate": "2026-08-18",
                  "startTime": "09:00",
                  "endTime": "11:00",
                  "expectedUnitCount": 2,
                  "notes": null,
                  "isRescheduled": 0
                }
              ],
              "units": [
                { "id": 300, "sessionId": 200, "unitIndex": 0, "status": "PRESENT" },
                { "id": 301, "sessionId": 200, "unitIndex": 1, "status": null }
              ],
              "holidays": [
                { "id": 400, "date": "2026-08-15", "title": "Independence Day", "notes": null }
              ]
            }
        """.trimIndent()

        val (ok1, _) = ExportImportUtils.restoreFromJson(legacyQuirkyJson, repo)
        assertTrue("First restore should succeed", ok1)
        assertEquals(2, repo.allSubjects.first().size) // Lecture & Lab must stay separate
        assertEquals(1, repo.allTimetableEntries.first().size)
        assertEquals(1, repo.allSessions.first().size)
        assertEquals(2, repo.allUnits.first().size)
        assertEquals(1, repo.allHolidays.first().size)

        // Second restore of the same backup should NOT duplicate timetable entries or holidays
        val (ok2, _) = ExportImportUtils.restoreFromJson(legacyQuirkyJson, repo)
        assertTrue("Second restore should succeed", ok2)
        assertEquals(2, repo.allSubjects.first().size)
        assertEquals(1, repo.allTimetableEntries.first().size)
        assertEquals(1, repo.allSessions.first().size)
        assertEquals(2, repo.allUnits.first().size)
        assertEquals(1, repo.allHolidays.first().size)
    }

    @Test
    fun testRestoreRepoHelperBackupFileEndToEnd() = runBlocking {
        val candidates = listOf(
            java.io.File("helper/AttendSmartly_backup.json"),
            java.io.File("../helper/AttendSmartly_backup.json")
        )
        val backupFile = candidates.firstOrNull { it.exists() } ?: return@runBlocking
        val repo = createInMemoryRepository()
        val (ok, msg) = ExportImportUtils.restoreFromJson(backupFile.readText(), repo)
        assertTrue("Helper backup restore failed: $msg", ok)
        assertEquals(9, repo.allSubjects.first().size)
        assertEquals(18, repo.allTimetableEntries.first().size)
        assertTrue(repo.allSessions.first().isNotEmpty())
        assertTrue(repo.allUnits.first().isNotEmpty())
    }

    @Test
    fun testHolidayRangeBackupRestoreAndCsvExclusion() = runBlocking {
        val repo = createInMemoryRepository()
        val subId = repo.insertSubject(SubjectEntity(name = "Algorithms", code = "CS301", type = "Lecture"))

        // Sessions across Dec 19..23: Dec 20-22 are inside holiday range
        suspend fun addSession(dateIso: String, status: AttendanceStatus) {
            val sessId = repo.createOrUpdateSessionWithUnits(
                AttendanceSessionEntity(
                    subjectId = subId,
                    timetableEntryId = null,
                    sessionDate = dateIso,
                    startTime = "09:00",
                    endTime = "10:00",
                    expectedUnitCount = 1
                ),
                listOf(AttendanceUnitEntity(sessionId = 0, unitIndex = 0, status = status.name))
            )
            assertTrue(sessId > 0)
        }

        addSession("2026-12-19", AttendanceStatus.PRESENT)
        addSession("2026-12-20", AttendanceStatus.ABSENT)  // start holiday date
        addSession("2026-12-21", AttendanceStatus.ABSENT)  // middle holiday date
        addSession("2026-12-22", AttendanceStatus.PRESENT) // end holiday date
        addSession("2026-12-23", AttendanceStatus.ABSENT)

        repo.saveHoliday(
            HolidayEntity(
                date = "2026-12-20",
                endDate = "2026-12-22",
                title = "Winter Break",
                notes = "Campus closed"
            )
        )

        val summaryCsv = ExportImportUtils.exportToCsv(repo)
        // Only Dec 19 (Present) & Dec 23 (Absent) should count: Conducted=2, Present=1, Absent=1, 50.0%
        assertTrue(summaryCsv.contains("\"Algorithms\",\"CS301\",\"Lecture\",2,1,1,0,0,50.00%,"))

        val detailedCsv = ExportImportUtils.exportDetailedReportToCsv(repo, subjectId = subId)
        assertTrue(detailedCsv.contains("Holiday (Winter Break)"))
        assertTrue(detailedCsv.contains("Holiday: Winter Break (Not counted)"))
        assertTrue(
            detailedCsv.contains(
                "\"Summary\",\"Conducted: 2\",\"Present: 1\",\"Absent: 1\",\"Cancelled: 0\",\"Event Attended: 0\",\"Attendance: 50.00%\",\"Target: 75%\""
            )
        )

        // JSON export + double restore should preserve endDate without duplicating holidays
        val json = ExportImportUtils.exportToJson(repo)
        val restoredRepo = createInMemoryRepository()
        val (ok1, _) = ExportImportUtils.restoreFromJson(json, restoredRepo)
        assertTrue(ok1)
        val (ok2, _) = ExportImportUtils.restoreFromJson(json, restoredRepo)
        assertTrue(ok2)

        val restoredHolidays = restoredRepo.allHolidays.first()
        assertEquals(1, restoredHolidays.size)
        assertEquals("2026-12-20", restoredHolidays.first().date)
        assertEquals("2026-12-22", restoredHolidays.first().effectiveEndDate())
        assertTrue(restoredHolidays.first().coversDate("2026-12-21"))
    }

    private fun createInMemoryRepository(): AttendSmartlyRepository {
        val subjects = MutableStateFlow<List<SubjectEntity>>(emptyList())
        val entriesFlow = MutableStateFlow<List<TimetableEntryEntity>>(emptyList())
        val sessions = MutableStateFlow<List<AttendanceSessionEntity>>(emptyList())
        val unitsFlow = MutableStateFlow<List<AttendanceUnitEntity>>(emptyList())
        val holidays = MutableStateFlow<List<HolidayEntity>>(emptyList())
        val events = MutableStateFlow<List<EventEntity>>(emptyList())

        var nextSubId = 1L
        var nextEntryId = 1L
        var nextSessionId = 1L
        var nextUnitId = 1L
        var nextHolidayId = 1L
        var nextEventId = 1L

        val subjectDao = object : SubjectDao {
            override fun getActiveSubjects(): Flow<List<SubjectEntity>> = subjects.map { list -> list.filter { !it.isArchived } }
            override fun getAllSubjects(): Flow<List<SubjectEntity>> = subjects
            override fun getSubjectByIdFlow(id: Long): Flow<SubjectEntity?> = subjects.map { it.find { s -> s.id == id } }
            override suspend fun getSubjectById(id: Long): SubjectEntity? = subjects.value.find { it.id == id }
            override suspend fun insertSubject(subject: SubjectEntity): Long {
                val id = if (subject.id > 0) subject.id else nextSubId++
                val copy = subject.copy(id = id)
                subjects.value = subjects.value.filterNot { it.id == id } + copy
                return id
            }
            override suspend fun updateSubject(subject: SubjectEntity) {
                subjects.value = subjects.value.map { if (it.id == subject.id) subject else it }
            }
            override suspend fun setArchivedStatus(id: Long, isArchived: Boolean) {
                subjects.value = subjects.value.map { if (it.id == id) it.copy(isArchived = isArchived) else it }
            }
            override suspend fun deleteSubject(subject: SubjectEntity) = deleteSubjectById(subject.id)
            override suspend fun deleteSubjectById(id: Long) {
                subjects.value = subjects.value.filterNot { it.id == id }
            }
        }

        val timetableDao = object : TimetableDao {
            override fun getAllActiveEntries(currentDate: String): Flow<List<TimetableEntryEntity>> = entriesFlow.map { list ->
                list.filter { it.isActive && (it.endDate.isBlank() || it.endDate >= currentDate) }
            }
            override fun getAllActiveEntriesRaw(): Flow<List<TimetableEntryEntity>> = entriesFlow.map { it.filter { e -> e.isActive } }
            override fun getAllEntries(): Flow<List<TimetableEntryEntity>> = entriesFlow
            override fun getEntriesForDay(dayOfWeek: Int, currentDate: String): Flow<List<TimetableEntryEntity>> =
                entriesFlow.map { it.filter { e -> e.dayOfWeek == dayOfWeek && e.isActive } }
            override fun getEntriesForDayAndDate(dayOfWeek: Int, date: String): Flow<List<TimetableEntryEntity>> =
                entriesFlow.map { it.filter { e -> e.dayOfWeek == dayOfWeek && e.isActive } }
            override fun getEntriesForSubject(subjectId: Long): Flow<List<TimetableEntryEntity>> =
                entriesFlow.map { it.filter { e -> e.subjectId == subjectId } }
            override suspend fun getEntryById(id: Long): TimetableEntryEntity? = entriesFlow.value.find { it.id == id }
            override suspend fun insertEntry(entry: TimetableEntryEntity): Long {
                val id = if (entry.id > 0) entry.id else nextEntryId++
                val copy = entry.copy(id = id)
                entriesFlow.value = entriesFlow.value.filterNot { it.id == id } + copy
                return id
            }
            override suspend fun insertEntries(entries: List<TimetableEntryEntity>): List<Long> = entries.map { insertEntry(it) }
            override suspend fun updateEntry(entry: TimetableEntryEntity) {
                entriesFlow.value = entriesFlow.value.map { if (it.id == entry.id) entry else it }
            }
            override suspend fun updateEntries(entries: List<TimetableEntryEntity>) {
                entries.forEach { updateEntry(it) }
            }
            override suspend fun deleteEntry(entry: TimetableEntryEntity) = deleteEntryById(entry.id)
            override suspend fun deleteEntryById(id: Long) {
                entriesFlow.value = entriesFlow.value.filterNot { it.id == id }
            }
            override suspend fun endActiveTimetableEntries(endDate: String, updatedAt: Long) {
                entriesFlow.value = entriesFlow.value.map { if (it.isActive && (it.endDate.isBlank() || it.endDate > endDate)) it.copy(endDate = endDate) else it }
            }
            override suspend fun setEntryEndDate(id: Long, endDate: String, updatedAt: Long) {
                entriesFlow.value = entriesFlow.value.map { if (it.id == id) it.copy(endDate = endDate) else it }
            }
            override suspend fun deleteAllEntries() {
                entriesFlow.value = emptyList()
            }
        }

        val attendanceDao = object : AttendanceDao {
            override fun getSessionsForDate(date: String): Flow<List<AttendanceSessionEntity>> =
                sessions.map { it.filter { s -> s.sessionDate == date } }
            override suspend fun getSessionForSubjectAndDate(subjectId: Long, date: String): AttendanceSessionEntity? =
                sessions.value.firstOrNull { it.subjectId == subjectId && it.sessionDate == date }
            override suspend fun getSessionForSubjectDateAndTime(subjectId: Long, date: String, startTime: String): AttendanceSessionEntity? =
                sessions.value.firstOrNull { it.subjectId == subjectId && it.sessionDate == date && it.startTime == startTime }
            override suspend fun getSessionForTimetableAndDate(timetableEntryId: Long, date: String): AttendanceSessionEntity? =
                sessions.value.firstOrNull { it.timetableEntryId == timetableEntryId && it.sessionDate == date }
            override fun getSessionsForSubject(subjectId: Long): Flow<List<AttendanceSessionEntity>> =
                sessions.map { it.filter { s -> s.subjectId == subjectId } }
            override fun getAllSessions(): Flow<List<AttendanceSessionEntity>> = sessions
            override suspend fun getSessionById(sessionId: Long): AttendanceSessionEntity? = sessions.value.find { it.id == sessionId }
            override suspend fun insertSession(session: AttendanceSessionEntity): Long {
                val id = if (session.id > 0) session.id else nextSessionId++
                val copy = session.copy(id = id)
                sessions.value = sessions.value.filterNot { it.id == id } + copy
                return id
            }
            override suspend fun updateSession(session: AttendanceSessionEntity) {
                sessions.value = sessions.value.map { if (it.id == session.id) session else it }
            }
            override suspend fun deleteSession(session: AttendanceSessionEntity) = deleteSessionById(session.id)
            override suspend fun deleteSessionById(sessionId: Long) {
                sessions.value = sessions.value.filterNot { it.id == sessionId }
                deleteUnitsForSession(sessionId)
            }
            override suspend fun getSessionsForTimetableEntry(timetableEntryId: Long): List<AttendanceSessionEntity> =
                sessions.value.filter { it.timetableEntryId == timetableEntryId }
            override suspend fun getSessionsForTimetableEntryFromDate(timetableEntryId: Long, fromDate: String): List<AttendanceSessionEntity> =
                sessions.value.filter { it.timetableEntryId == timetableEntryId && it.sessionDate >= fromDate }
            override fun getUnitsForSessionFlow(sessionId: Long): Flow<List<AttendanceUnitEntity>> =
                unitsFlow.map { it.filter { u -> u.sessionId == sessionId }.sortedBy { u -> u.unitIndex } }
            override suspend fun getUnitsForSession(sessionId: Long): List<AttendanceUnitEntity> =
                unitsFlow.value.filter { it.sessionId == sessionId }.sortedBy { it.unitIndex }
            override fun getAllUnitsForSubject(subjectId: Long): Flow<List<AttendanceUnitEntity>> = unitsFlow.map { list ->
                val ids = sessions.value.filter { it.subjectId == subjectId }.map { it.id }.toSet()
                list.filter { ids.contains(it.sessionId) }
            }
            override fun getAllUnits(): Flow<List<AttendanceUnitEntity>> = unitsFlow
            override suspend fun getUnitById(unitId: Long): AttendanceUnitEntity? = unitsFlow.value.find { it.id == unitId }
            override suspend fun insertUnit(unit: AttendanceUnitEntity): Long {
                val id = if (unit.id > 0) unit.id else nextUnitId++
                val copy = unit.copy(id = id)
                unitsFlow.value = unitsFlow.value.filterNot { it.id == id } + copy
                return id
            }
            override suspend fun insertUnits(units: List<AttendanceUnitEntity>): List<Long> = units.map { insertUnit(it) }
            override suspend fun updateUnit(unit: AttendanceUnitEntity) {
                unitsFlow.value = unitsFlow.value.map { if (it.id == unit.id) unit else it }
            }
            override suspend fun updateUnits(units: List<AttendanceUnitEntity>) {
                units.forEach { updateUnit(it) }
            }
            override suspend fun deleteUnit(unit: AttendanceUnitEntity) {
                unitsFlow.value = unitsFlow.value.filterNot { it.id == unit.id }
            }
            override suspend fun deleteUnitsForSession(sessionId: Long) {
                unitsFlow.value = unitsFlow.value.filterNot { it.sessionId == sessionId }
            }
        }

        val holidayDao = object : HolidayDao {
            override fun getAllHolidays(): Flow<List<HolidayEntity>> = holidays
            override suspend fun getHolidayByDate(date: String): HolidayEntity? = holidays.value.firstOrNull { it.coversDate(date) }
            override suspend fun getHolidayById(id: Long): HolidayEntity? = holidays.value.firstOrNull { it.id == id }
            override suspend fun insertHoliday(holiday: HolidayEntity): Long {
                val id = if (holiday.id > 0) holiday.id else nextHolidayId++
                val copy = holiday.copy(id = id)
                holidays.value = holidays.value.filterNot { it.id == id } + copy
                return id
            }
            override suspend fun updateHoliday(holiday: HolidayEntity) {
                holidays.value = holidays.value.map { if (it.id == holiday.id) holiday else it }
            }
            override suspend fun deleteHoliday(holiday: HolidayEntity) = deleteHolidayById(holiday.id)
            override suspend fun deleteHolidayById(id: Long) {
                holidays.value = holidays.value.filterNot { it.id == id }
            }
        }

        val eventDao = object : EventDao {
            override fun getAllEvents(): Flow<List<EventEntity>> = events
            override fun getEventsForDate(date: String): Flow<List<EventEntity>> =
                events.map { it.filter { ev -> ev.date == date } }
            override suspend fun getEventsForDateSync(date: String): List<EventEntity> =
                events.value.filter { it.date == date }
            override suspend fun getEventById(id: Long): EventEntity? =
                events.value.firstOrNull { it.id == id }
            override suspend fun insertEvent(event: EventEntity): Long {
                val id = if (event.id > 0) event.id else nextEventId++
                val copy = event.copy(id = id)
                events.value = events.value.filterNot { it.id == id } + copy
                return id
            }
            override suspend fun updateEvent(event: EventEntity) {
                events.value = events.value.map { if (it.id == event.id) event else it }
            }
            override suspend fun deleteEvent(event: EventEntity) = deleteEventById(event.id)
            override suspend fun deleteEventById(id: Long) {
                events.value = events.value.filterNot { it.id == id }
            }
            override suspend fun deleteAllEvents() {
                events.value = emptyList()
            }
        }

        return AttendSmartlyRepository(subjectDao, timetableDao, attendanceDao, holidayDao, eventDao)
    }
}
