package com.example.ntuschedule

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ImportReviewTest {
    private val start = LocalDate.of(2026,8,31)
    private val target = ScheduleProfile("a", "课表", start.pickerMillis())
    private val math = Course(1, target.id, "数学", "周老师", "A", 1, 1, 2, "1,2,3,4", 2, IMPORTED)
    private fun check(before: List<Course>, rows: List<Course>, hidden: List<Course> = emptyList()) =
        reviewImport(before, ParsedSchedule(rows), hidden.map { IgnoredCourse(1L, target.id, 2026, 3, it) },
            start, start, emptyList(), true)

    @Test fun optionalManualCoursesAreDeduplicatedAndIncludedInConflictPreviewOnlyForTheSameTerm() {
        val manual = math.copy(id = 2, name = "自习", source = MANUAL, dayOfWeek = 3)
        val before = listOf(math, manual)
        val moved = math.copy(dayOfWeek = 3)
        val review = check(before, listOf(moved))
        assertEquals(1, review.overwrite.count)
        assertTrue(review.overwrite.conflicts.isEmpty())
        val kept = requireNotNull(review.keepingManual)
        assertEquals(1, kept.manualCount)
        assertEquals(2, kept.count)
        assertTrue(kept.conflicts.single().summary.contains("自习"))
        val duplicate = manual.copy(source = null, id = 0, weeks = "2,1,4,3", colorIndex = 0)
        val same = check(before, listOf(math, duplicate, duplicate))
        assertEquals(2, same.keepingManual?.count)
        assertTrue(requireNotNull(same.keepingManual).conflicts.isEmpty())
        assertNull(reviewImport(before, ParsedSchedule(listOf(moved)), emptyList(),
            start, start.plusMonths(6), emptyList(), false).keepingManual)
    }

    @Test fun incompleteResultPreservesAllSchoolRowsAtConfirmation() {
        val old = (1..17).map { math.copy(id = it, name = "课程$it") }
        val audit = check(old, listOf(old.first()))
        assertEquals(17, audit.loss?.beforeCount)
        assertEquals(1, audit.loss?.incomingCount)
        val plan = ScheduleMerge.compare(target, start, old, audit.filtered)
        assertEquals(16, plan.removals)
        assertEquals(old, plan.merged(emptySet(), audit.loss != null))
        assertEquals(listOf(old.first()), plan.merged(emptySet(), keepMissing = false))
    }

    @Test fun ignoredEditedRowStaysHiddenThroughSplitAndASecondTeacherIsUnaffected() {
        val mine = math.copy(name = "微积分", teacher = "老师", source = math.sourceForEdit())
        val different = math.copy(teacher = "陈老师", dayOfWeek = 5)
        val split = listOf(math.copy(weeks = "1,2"), math.copy(weeks = "3,4", dayOfWeek = 4), different)
        val filtered = check(emptyList(), split, listOf(mine))
        assertEquals(listOf(different), filtered.filtered.courses)
        assertFalse(check(emptyList(), listOf(math), listOf(mine)).filtered.canReplace)
        assertEquals(split, check(emptyList(), split).filtered.courses)
    }

    @Test fun ignoringOneSectionNeverDropsTheOtherSectionOrSilentlyGuesses() {
        val other = math.copy(id = 2, dayOfWeek = 5)
        val moved = math.copy(dayOfWeek = 3)
        assertEquals(listOf(other), check(listOf(other), listOf(math, other), listOf(math)).filtered.courses)
        val uncertain = check(listOf(other), listOf(moved), listOf(math))
        assertEquals(1, uncertain.uncertain)
        assertEquals(listOf(moved), uncertain.filtered.courses)
    }

    @Test fun protectDoesNotInventConflictsWhenPartialWeeksRemainInOriginalSlot() {
        val student = math.copy(name = "社团", id = 2, source = MANUAL)
        val audit = check(listOf(math, student), listOf(math.copy(weeks = "1")))
        val plan = ScheduleMerge.compare(target, start, listOf(math, student), audit.filtered)
        val merged = plan.merged(emptySet(), keepMissing = true)
        assertEquals(2, merged.size)
        assertTrue(merged.containsAll(listOf(math, student)))
        assertTrue(newScheduleConflicts(plan.before, merged, start, start).isEmpty())
    }

    @Test fun mergingSchoolSegmentsKeepsOnlyWeeksThatWereNotIgnored() {
        val hidden = math.copy(weeks = "1,2")
        for (day in listOf(1, 4)) {
            val kept = math.copy(id = 2, dayOfWeek = day, weeks = "3,4")
            for (newDay in listOf(1, day, 5)) {
                val new = math.copy(dayOfWeek = newDay)
                val audit = check(listOf(kept), listOf(new), listOf(hidden))
                assertEquals("3,4", audit.filtered.courses.single().weeks)
                assertNull(audit.loss)
                val merged = ScheduleMerge.compare(target, start, listOf(kept), audit.filtered).merged(emptySet())
                assertEquals("3,4", merged.single().weeks)
                assertEquals(newDay, merged.single().dayOfWeek)
            }
        }
    }
}
