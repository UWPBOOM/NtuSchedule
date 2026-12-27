package com.example.ntuschedule

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ScheduleMergeRegressionTest {
    private val monday = LocalDate.of(2026, 8, 31)
    private val profile = ScheduleProfile("p", "课表")
    private val math = Course(1, profile.id, "高等数学", "李老师", "A101", 3, 1, 2, weeks(1, 16), 5, IMPORTED)
    private val local = math.copy(room = "个人教室", source = math.sourceForEdit())

    private fun weeks(start: Int, end: Int) = (start..end).joinToString(",")
    private fun plan(before: List<Course>, incoming: List<Course>, choices: Map<Int, Int> = emptyMap()) =
        ScheduleMerge.compare(profile, monday, before, ParsedSchedule(incoming), choices)

    private fun List<Course>.saved() = mapIndexed { i, c -> c.copy(id = i + 1) }

    @Test fun all240SplitPointsAndPersonalExceptionsPreserveActualLessonsAcrossRepeatAndRejoin() {
        for (split in 1..15) {
            val first = math.copy(weeks = weeks(1, split))
            val second = math.copy(dayOfWeek = 4, weeks = weeks(split + 1, 16))
            for (skip in 1..16) {
                val mine = local.copy(weeks = (1..16).filterNot { it == skip }.joinToString(","))
                val incoming = if (skip % 2 == 0) listOf(first, second) else listOf(second, first)
                val diff = plan(listOf(mine), incoming)
                assertFalse(diff.needsChoice)
                val result = diff.merged(emptySet()).saved()
                assertTrue(result.all { it.hasValidSource() && it.weeks.isNotBlank() && it.room == mine.room })
                val calendar = ScheduleCalendar(monday, result, emptyList())
                for (week in 1..16) {
                    val expected = if (week == skip) 0 else 1
                    assertEquals("split=$split skip=$skip week=$week", expected, calendar.weekCount(week))
                    val date = calendar.term.day(week, if (week <= split) 3 else 4)
                    assertEquals(expected, calendar[date].size)
                }
                val repeat = plan(result, incoming.reversed())
                assertTrue(repeat.changes.isEmpty())
                assertEquals(result, repeat.merged(emptySet()))
                val joined = plan(result, listOf(math)).merged(emptySet()).single()
                assertEquals(mine.weekNumbers(), joined.weekNumbers())
                assertEquals(mine.room, joined.room)
                assertEquals(math.dayOfWeek, joined.dayOfWeek)
                assertTrue(plan(listOf(joined), listOf(math)).changes.isEmpty())
            }
        }
    }

    @Test fun rejoiningTwoDifferentPersonalRoomsKeepsTheirWeeksAndIsIdempotent() {
        val first = math.copy(weeks = weeks(1, 8))
        val last = math.copy(id = 2, weeks = weeks(9, 16), dayOfWeek = 4)
        val firstMine = first.copy(source = first.sourceForEdit(), room = "A")
        val lastMine = last.copy(source = last.sourceForEdit(), room = "B")
        val updated = listOf(math.copy(dayOfWeek = 5))
        val joined = plan(listOf(firstMine, lastMine), updated).merged(emptySet()).saved()
        val calendar = ScheduleCalendar(monday, joined, emptyList())
        for (week in 1..16) {
            assertEquals(if (week < 9) "A" else "B", calendar[calendar.term.day(week, 5)].single().room)
            assertEquals(1, calendar.weekCount(week))
        }
        assertTrue(plan(joined, updated).changes.isEmpty())
    }

    @Test fun personalWeekAndSchoolWeekEditsDoNotReplaceEachOther() {
        val mine = local.copy(weeks = weeks(1, 15) + ",21")
        val updated = math.copy(weeks = weeks(2, 17))
        val row = plan(listOf(mine), listOf(updated)).merged(emptySet()).single()
        assertEquals(weeks(2, 15) + ",17,21", row.weeks)
        assertTrue(plan(listOf(row), listOf(updated)).changes.isEmpty())
    }

    @Test fun teacherIdentitySurvivesSwappedTimesAndReorderedRows() {
        val second = math.copy(id = 2, teacher = "王老师", dayOfWeek = 4, startPeriod = 3, endPeriod = 4)
        val firstMoved = second.copy(teacher = math.teacher)
        val secondMoved = math.copy(teacher = second.teacher)
        for (next in listOf(listOf(firstMoved, secondMoved), listOf(secondMoved, firstMoved))) {
            val diff = plan(listOf(local, second), next)
            assertFalse(diff.needsChoice)
            val edited = diff.merged(emptySet()).single { it.room == local.room }
            assertEquals(math.teacher, edited.teacher)
            assertEquals(4, edited.dayOfWeek)
        }
    }

    @Test fun tiedRowsRequireAnExplicitMatchOrAnIndependentNewClass() {
        val tue = math.copy(dayOfWeek = 2)
        val fri = math.copy(dayOfWeek = 5)
        for (rows in listOf(listOf(tue, fri), listOf(fri, tue))) {
            val old = listOf(local)
            val diff = plan(old, rows)
            assertTrue(diff.needsChoice)
            assertEquals(setOf(0, 1), diff.ambiguities.single().candidates.keys)
            assertTrue(plan(old, rows, mapOf(1 to 99)).needsChoice)
            val fixed = plan(old, rows, mapOf(1 to rows.indexOf(tue)))
            assertFalse(fixed.needsChoice)
            assertEquals(1, fixed.ambiguities.size)
            val merged = fixed.merged(emptySet()).saved()
            assertEquals(2, merged.single { it.room == local.room }.dayOfWeek)
            assertTrue(plan(merged, rows).changes.isEmpty())
            val independent = plan(old, rows, mapOf(1 to -1))
            assertFalse(independent.needsChoice)
            assertEquals(3, independent.merged(emptySet()).size)
            assertTrue(independent.merged(emptySet()).contains(local.copy(source = MANUAL)))
        }
    }

    @Test fun twoOldSectionsCannotClaimTheSameNewSection() {
        val second = math.copy(id = 2, dayOfWeek = 6)
        val next = listOf(math.copy(dayOfWeek = 4), math.copy(dayOfWeek = 5))
        val old = listOf(local, second)
        assertTrue(plan(old, next, mapOf(1 to 0, 2 to 0)).needsChoice)
        val fixed = plan(old, next, mapOf(1 to 0, 2 to 1))
        assertFalse(fixed.needsChoice)
        assertEquals(2, fixed.merged(emptySet()).size)
    }

    @Test fun protectedPartialResponsePreservesFullAndPartialMissingRowsAndTheirSources() {
        val other = math.copy(id = 2, name = "程序设计")
        val old = listOf(local, other)
        val partial = listOf(math.copy(weeks = weeks(1, 4)))
        val plan = plan(old, partial)
        assertEquals(1, plan.merged(emptySet()).size)
        val kept = plan.merged(emptySet(), keepMissing = true)
        assertEquals(old.toSet(), kept.toSet())
        assertTrue(plan(kept, listOf(math, other)).changes.isEmpty())
    }

    @Test fun protectedPartialMoveRetainsTheMissingWeeksAtTheirFormerTime() {
        val partial = listOf(math.copy(dayOfWeek = 4, weeks = weeks(1, 4)))
        val result = plan(listOf(local), partial).merged(emptySet(), keepMissing = true)
        val cal = ScheduleCalendar(monday, result, emptyList())
        for (week in 1..16) {
            assertEquals(1, cal.weekCount(week))
            assertEquals(local.room, cal[cal.term.day(week, if (week <= 4) 4 else 3)].single().room)
        }
    }

    @Test fun splitAndRoomChangeOfSeparateWeeklySlotCanOccurTogether() {
        val friday = math.copy(id = 2, dayOfWeek = 5)
        val first = math.copy(weeks = weeks(1, 8))
        val last = math.copy(dayOfWeek = 4, weeks = weeks(9, 16))
        val changed = friday.copy(room = "其他教室")
        val mine = local.copy(weeks = weeks(1, 15))
        val next = listOf(first, last, changed)
        val diff = plan(listOf(mine, friday), next)
        assertFalse(diff.needsChoice)
        val rows = diff.merged(emptySet(), keepMissing = true).saved()
        val calendar = ScheduleCalendar(monday, rows, emptyList())
        assertEquals(2, calendar.weekCount(15))
        assertEquals(1, calendar.weekCount(16))
        assertEquals(mine.room, calendar[calendar.term.day(15, 4)].single().room)
        assertEquals(changed.room, calendar[calendar.term.day(16, 5)].single().room)
        assertTrue(plan(rows, next).changes.isEmpty())
    }

    @Test fun protectedPartialResponseOnlyContainingSuppressedWeeksDoesNotDuplicateTheOldSlot() {
        val mine = local.copy(weeks = weeks(1, 8))
        val next = listOf(math.copy(dayOfWeek = 4, weeks = weeks(9, 16)))
        val kept = plan(listOf(mine), next).merged(emptySet(), keepMissing = true)
        assertEquals(1, kept.size)
        assertEquals(mine.weeks, kept.single().weeks)
        assertEquals(mine.dayOfWeek, kept.single().dayOfWeek)
        val complete = plan(kept, listOf(math.copy(dayOfWeek = 4))).merged(emptySet()).single()
        assertEquals(4, complete.dayOfWeek)
        assertEquals(mine.weeks, complete.weeks)
    }

    @Test fun missingSuppressedWeeksDoNotReturnOnTheFollowingFullImport() {
        val mine = local.copy(weeks = weeks(1, 8))
        for (day in listOf(3,4)) {
            val partial = math.copy(dayOfWeek = day, weeks = weeks(1, 8))
            val kept = plan(listOf(mine), listOf(partial)).merged(emptySet(), keepMissing = true)
            assertTrue(kept.single().hasValidSource())
            val complete = plan(kept, listOf(math.copy(dayOfWeek = 5))).merged(emptySet()).single()
            assertEquals(weeks(1,8), complete.weeks)
            assertEquals(5, complete.dayOfWeek)
        }
    }

    @Test fun separateNewWeeksDoNotPreventRecognitionOfASplit() {
        val mine = local.copy(weeks = weeks(1,15))
        val changed = listOf(math.copy(weeks = weeks(1,8)),
            math.copy(dayOfWeek = 4, weeks = weeks(9,16)), math.copy(dayOfWeek = 5, weeks = weeks(17,18)))
        val result = plan(listOf(mine), changed).merged(emptySet()).saved()
        val calendar = ScheduleCalendar(monday, result, emptyList())
        for (w in 1..18) assertEquals(if (w == 16) 0 else 1, calendar.weekCount(w))
        assertEquals(mine.room, result.single { it.dayOfWeek == 4 }.room)
        assertEquals(math.room, result.single { it.dayOfWeek == 5 }.room)
        assertTrue(plan(result, changed.reversed()).changes.isEmpty())
    }
}
