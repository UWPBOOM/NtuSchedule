package com.example.ntuschedule

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ScheduleReviewTest {
    private val start = LocalDate.of(2026, 8, 31)
    private val math = Course(1, "a", "高等数学", "周老师", "逸夫楼", 3, 1, 2, "1,2,3,4", 1, IMPORTED)
    private val english = math.copy(id = 2, name = "英语", dayOfWeek = 4)
    private val club = math.copy(id = 3, name = "社团", dayOfWeek = 4, startPeriod = 2, endPeriod = 3, source = MANUAL)

    @Test fun incompleteButParseableResultsAreFlagged() {
        val full = List(17) { math.copy(id = it + 1, name = "课程$it") }
        val partial = listOf(full.first())
        assertTrue(ParsedSchedule(partial).canReplace)
        val loss = requireNotNull(detectScheduleLoss(full, partial))
        assertEquals(17, loss.beforeCount)
        assertEquals(1, loss.incomingCount)
        assertEquals(68, loss.beforeLessons)
        assertEquals(4, loss.incomingLessons)
        assertNotNull(detectScheduleLoss(full.take(2), partial))
        assertNotNull(detectScheduleLoss(full.take(12), full.take(9)))
        assertNull(detectScheduleLoss(full, full.dropLast(1)))
        assertNotNull(detectScheduleLoss(listOf(math), listOf(math.copy(weeks = "1,2"))))
        assertNotNull(detectScheduleLoss(listOf(math), listOf(english)))
        assertNull(detectScheduleLoss(emptyList(), partial))
    }

    @Test fun comparesOriginalWeekCountsWithoutManualEditsOrRowSplits() {
        val local = math.copy(name = "自选课", weeks = "1", source = math.sourceForEdit())
        val half = math.copy(weeks = "1,2")
        val split = listOf(half, math.copy(weeks = "3,4", dayOfWeek = 5))
        assertNull(detectScheduleLoss(listOf(local, club), split))
        assertNull(detectScheduleLoss(split, listOf(math)))
        assertNull(detectScheduleLoss(listOf(club), listOf(math)))
        assertNull(detectScheduleLoss(listOf(local, club), listOf(math)))
        val loss = requireNotNull(detectScheduleLoss(listOf(local, club), listOf(half)))
        assertEquals(1, loss.beforeCount)
        assertEquals(4, loss.beforeLessons)
    }

    @Test fun movedClassConflictsWithManualLessonOnlyOnSharedWeeksAndPeriods() {
        val after = math.copy(dayOfWeek = 4, weeks = "1,3,4")
        val row = newScheduleConflicts(listOf(math, club), listOf(after, club), start, start).single()
        assertEquals(listOf(1, 3, 4), row.weeks)
        assertEquals(start.plusDays(3), row.firstDate)
        assertTrue(row.summary.contains("第 2 节"))
        assertTrue(row.summary.contains("周四"))
        assertTrue(row.summary.contains("高等数学") && row.summary.contains("社团"))
        val practice = math.copy(dayOfWeek = 0, startPeriod = 0, endPeriod = 0)
        val separate = listOf(after, club.copy(weeks = "2"), practice)
        assertTrue(newScheduleConflicts(emptyList(), separate, start, start).isEmpty())
    }

    @Test fun existingConflictsAreNotRepeatedWhenRowsAreReorderedEditedOrSplit() {
        val old = listOf(english.copy(weeks = "1,2,3"), club)
        val rows = listOf(club, english.copy(id = 0, room = "B", weeks = "1"), english.copy(id = 0, weeks = "2,3"))
        assertTrue(newScheduleConflicts(old, rows, start, start).isEmpty())
        val allWeeks = newScheduleConflicts(old, listOf(english, club), start, start).single()
        assertEquals(listOf(4), allWeeks.weeks)
        assertEquals(start.plusWeeks(3).plusDays(3), allWeeks.firstDate)
    }

    @Test fun applyingRescheduledDaysUsesActualDatesIncludingWhenFirstMondayChanges() {
        val moved = listOf(ScheduleAdjustment(start.plusDays(2), start.plusDays(10)))
        val rows = listOf(math, club)
        val conflict = newScheduleConflicts(listOf(club), rows, start, start, moved).single()
        assertEquals(start.plusDays(10), conflict.firstDate)
        assertEquals(listOf(2), conflict.weeks)
        assertTrue(newScheduleConflicts(rows, rows, start, start, moved).isEmpty())
        val first = listOf(english.copy(weeks = "1"), club)
        val shifted = newScheduleConflicts(first, first, start, start.plusWeeks(1)).single()
        assertEquals(start.plusDays(10), shifted.firstDate)
        assertEquals(listOf(1), shifted.weeks)
    }

    @Test fun groupsOverlapsByPairRatherThanJoiningAdjacentChains() {
        val late = english.copy(id = 0, name = "实验", startPeriod = 3, endPeriod = 5)
        val rows = listOf(late, club.copy(id = 0), english.copy(id = 0))
        val conflicts = newScheduleConflicts(emptyList(), rows, start, start)
        assertEquals(2, conflicts.size)
        assertTrue(conflicts.all { it.summary.contains("社团") })
        val repeated = listOf(math, math.copy(room = "B", id = 0))
        assertTrue(newScheduleConflicts(listOf(math), repeated, start, start).single().summary.contains("同名"))
        assertTrue(newScheduleConflicts(repeated, repeated, start, start).isEmpty())
    }

    @Test fun capsHighlyConflictingInputs() {
        val records = List(150) { math.copy(id = 0, name = "课程$it") }
        val conflicts = newScheduleConflicts(emptyList(), records, start, start)
        assertEquals(100, conflicts.size)
        assertTrue(conflicts.all { it.weeks == listOf(1, 2, 3, 4) })
    }
}
