package com.example.ntuschedule

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import androidx.datastore.preferences.core.mutablePreferencesOf

class ScheduleMergeTest {
    private val monday = LocalDate.of(2026, 8, 31)
    private val p = ScheduleProfile("a", "我的课表", monday.pickerMillis())
    private val math = Course(1, p.id, "高等数学", "李老师", "A101", 3, 1, 2, "1,2,3", 5, IMPORTED)
    private val lab = math.copy(id = 2, name = "大学物理实验", colorIndex = 3)
    private val english = math.copy(id = 3, name = "大学英语")
    private val manual = math.copy(id = 4, name = "自习", source = MANUAL)
    private fun plan(old: List<Course>, vararg incoming: Course) = ScheduleMerge.compare(p, monday,
        old, ParsedSchedule(incoming.map { it.copy(id = 0, profileId = "", colorIndex = 0, source = null) }))

    @Test fun detectsAddMoveAndCancellationAndRetainsManualCourses() {
        val old = listOf(math, lab, manual, manual.copy(id = 5, name = "社团"))
        val diff = plan(old, english, math.copy(dayOfWeek = 4))
        assertEquals(1, diff.additions)
        assertEquals(1, diff.adjustments)
        assertEquals(1, diff.removals)
        assertEquals(2, diff.manualCount)
        assertEquals(3, diff.changes.size)
        val merged = diff.merged(emptySet())
        assertEquals(4, merged.size)
        assertTrue(merged.containsAll(old.takeLast(2)))
        assertEquals(math.copy(dayOfWeek = 4), merged.single { it.name == math.name })
        assertFalse(merged.any { it.name == lab.name })
        assertEquals(0, merged.single { it.name == english.name }.id)
        assertTrue(merged.all { it.profileId == p.id })
        assertTrue(plan(merged, english, math.copy(dayOfWeek = 4)).changes.isEmpty())
    }

    @Test fun oneExactSlotIsNeverConsumedByAnotherSlotOfTheSameName() {
        val second = math.copy(id = 7, dayOfWeek = 4, teacher = "许老师")
        val third = math.copy(id = 8, dayOfWeek = 5, room = "B102", startPeriod = 3, endPeriod = 4)
        val diff = plan(listOf(math, second, third), second, third.copy(room = "B103"), math.copy(dayOfWeek = 2))
        val rows = diff.merged(emptySet())
        assertEquals(2, diff.adjustments)
        assertEquals(2, rows.single { it.id == 1 }.dayOfWeek)
        assertEquals("B103", rows.single { it.id == 8 }.room)
        assertTrue(rows.contains(second))
    }

    @Test fun cancellingFirstSectionDoesNotMoveItsPersonalChangesToAnotherSection() {
        val first = math.copy(source = math.sourceForEdit(), room = "个人教室")
        val second = math.copy(id = 5, dayOfWeek = 5, startPeriod = 7, endPeriod = 8, teacher = "周老师")
        val incoming = second.copy(room = "A105")
        val diff = plan(listOf(first, second), incoming)
        val result = diff.merged(emptySet())
        assertTrue(result.contains(incoming))
        assertTrue(result.contains(first.copy(source = MANUAL)))
        assertEquals(1, diff.adjustments)
        assertEquals(1, diff.removals)
    }

    @Test fun editedFieldsWinAndNewSchoolFieldsStillArriveAcrossRepeatedQueries() {
        val mine = math.copy(source = math.sourceForEdit(), room = "自选教室", name = "我的数学")
        val school = math.copy(room = "学校教室", weeks = "3,4", dayOfWeek = 4)
        val diff = plan(listOf(mine), school)
        val row = diff.merged(emptySet()).single()
        assertTrue(diff.changes.single().protectedEdit)
        assertEquals("自选教室", row.room)
        assertEquals("我的数学", row.name)
        assertEquals(4, row.dayOfWeek)
        assertEquals("3,4", row.weeks)
        assertTrue(plan(listOf(row), school).changes.isEmpty())
        val updated = plan(listOf(row), school.copy(teacher = "王老师")).merged(emptySet()).single()
        assertEquals("王老师", updated.teacher)
        assertEquals("自选教室", updated.room)
        assertEquals(row.source, row.sourceForEdit())
    }

    @Test fun cancelledEditedCourseRemainsAsManualAndColorOnlyEditDoesNotPreventRemoval() {
        val edited = math.copy(teacher = "自己修改", source = math.sourceForEdit())
        val recolored = lab.copy(colorIndex = 6, source = lab.sourceForEdit())
        val rows = plan(listOf(edited, recolored), english).merged(emptySet())
        assertTrue(rows.contains(edited.copy(source = MANUAL)))
        assertFalse(rows.any { it.id == lab.id })
    }

    @Test fun legacyRowsRequireExplicitApprovalForEachRemovalOrReplacement() {
        val old = listOf(math, lab, english).map { it.copy(source = null) }
        val diff = plan(old, math.copy(room = "新教室"), english)
        assertEquals(2, diff.legacyCount)
        val safe = diff.merged(emptySet())
        assertEquals(4, safe.size)
        assertEquals(2, safe.count { it.source == MANUAL })
        assertTrue(safe.contains(english))
        val merged = diff.merged(setOf(1,2))
        assertEquals(2, merged.size)
        assertTrue(merged.contains(math.copy(room = "新教室")))
        assertTrue(merged.contains(english))
        assertEquals(3, diff.merged(setOf(1)).size)
    }

    @Test fun duplicatesReorderedWeeksAndMatchingManualRowsAreIdempotent() {
        val diff = plan(listOf(math,manual), math.copy(weeks = "3,1,2"), math, manual, manual)
        assertTrue(diff.changes.isEmpty())
        assertFalse(diff.needsUpdate(monday))
        assertEquals(2, diff.merged(emptySet()).size)
        assertTrue(diff.merged(emptySet()).contains(manual))
    }

    @Test fun duplicateImportKeepsPersonalFieldsButDateAndLegacyChangesStillNeedSaving() {
        val edited = math.copy(room = "自选教室", source = math.sourceForEdit())
        val same = plan(listOf(edited, manual), math)
        assertFalse(same.needsUpdate(monday))
        assertEquals(listOf(edited, manual), same.merged(emptySet()))
        assertTrue(same.needsUpdate(monday.plusWeeks(1)))
        assertTrue(plan(listOf(edited, manual), math.copy(dayOfWeek = 4)).needsUpdate(monday))
        val legacy = plan(listOf(math.copy(source = null), manual), math)
        assertTrue(legacy.changes.isEmpty())
        assertTrue(legacy.needsUpdate(monday))
        assertEquals(listOf(math, manual), legacy.merged(emptySet()))
    }

    @Test fun rejectsIncompleteAndCrossProfileInputs() {
        for (bad in listOf(ParsedSchedule(emptyList()), ParsedSchedule(listOf(math), skipped = 1),
            ParsedSchedule(listOf(lab.copy(dayOfWeek = 0))))) {
            assertThrows(IllegalArgumentException::class.java) { ScheduleMerge.compare(p, monday, listOf(math), bad) }
        }
        assertThrows(IllegalArgumentException::class.java) { plan(listOf(math.copy(profileId = "b")), math) }
    }

    @Test fun backupRoundTripCarriesOnlyTheRequiredBaselineAndRejectsInvalidProvenance() {
        val row = math.copy(room = "个人教室", source = math.sourceForEdit())
        val backup = ScheduleBackup.from(ScheduleData(listOf(p), listOf(row, manual), mutablePreferencesOf()))
        val saved = ScheduleBackup.read(backup.encode())
        assertEquals(row.source, saved.courses.first().source)
        assertEquals(MANUAL, saved.courses.last().source)
        assertFalse(requireNotNull(row.source).contains("profileId"))
        val bad = saved.copy(courses = listOf(saved.courses.first().copy(source = "unrecognized")))
        assertThrows(IllegalArgumentException::class.java) { ScheduleBackup.read(bad.encode()) }
    }
}
