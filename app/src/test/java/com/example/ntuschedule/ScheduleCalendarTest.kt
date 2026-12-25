package com.example.ntuschedule

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ScheduleCalendarTest {
    private val start = LocalDate.of(2026, 9, 7)
    private val term = Term(start)
    private val course = Course(name = "课程", teacher = "老师", room = "101", dayOfWeek = 1,
        startPeriod = 1, endPeriod = 2, weeks = "1,2,3", colorIndex = 0)

    @Test fun mondayAtMidnightDoesNotWaitForUtcOrFirstClass() {
        val picked = LocalDate.of(2026, 9, 7).pickerMillis()
        val selected = Term(picked.pickerDate())
        val shanghai = ZoneId.of("Asia/Shanghai")
        val monday = start.plusWeeks(1).atStartOfDay(shanghai)
        assertEquals(1, selected.week(monday.minusNanos(1).toLocalDate()))
        for (minute in listOf(0L, 1L, 469L, 470L, 479L, 480L)) {
            assertEquals(2, selected.week(monday.plusMinutes(minute).toLocalDate()))
        }
        assertEquals(monday.toLocalDate(), selected.day(2, 1))
    }

    @Test fun daylightSavingAndYearChangeUseLocalDates() {
        val base = LocalDate.of(2026, 3, 2)
        val midnight = base.atStartOfDay(ZoneId.of("America/New_York")).plusWeeks(1)
        assertEquals(2, Term(base).week(midnight.toLocalDate()))
        assertEquals(18, term.week(LocalDate.of(2027, 1, 4)))
        assertEquals(0, term.week(start.minusDays(1)))
        assertEquals(21, term.week(term.lastDay.plusDays(1)))
        assertEquals(start, start.plusDays(6).monday())
    }

    @Test fun moveFromMondayAcrossWeeksAndChainRetainOriginalRecord() {
        val saturday = start.plusDays(12)
        val moves = listOf(ScheduleAdjustment(start.plusWeeks(1), saturday),
            ScheduleAdjustment(saturday, start.plusDays(20)))
        val cal = ScheduleCalendar(start, listOf(course), readMoves(moves.toJson()))
        assertEquals(listOf(course), cal[start])
        assertTrue(cal[start.plusWeeks(1)].isEmpty())
        assertTrue(cal[saturday].isEmpty())
        assertEquals(listOf(course), cal[start.plusDays(20)])
    }

    @Test fun practiceIsNeverAnArtificialSundayClass() {
        val legacy = course.copy(dayOfWeek = 7, startPeriod = 10, endPeriod = 12, name = "[实践] 实习")
        val cal = ScheduleCalendar(start, listOf(legacy), emptyList())
        assertTrue(cal[start.plusDays(6)].isEmpty())
        assertEquals(listOf(legacy), cal.practices(1))
    }

    @Test fun partialConflictsAreGroupedAndRanked() {
        val longest = course.copy(startPeriod = 2, endPeriod = 5)
        val last = course.copy(startPeriod = 6, endPeriod = 7)
        val groups = ScheduleConflictResolver.resolveDay(listOf(course, longest, last))
        assertEquals(2, groups.size)
        assertEquals(longest, groups.first().mainCourse)
        assertEquals(1, groups.first().start)
        assertEquals(5, groups.first().end)
        assertFalse(groups.last().conflict)
    }

    @Test fun timetableSwitchesOnDateOfLesson() {
        assertEquals("14:00", LocalDate.of(2026, 5, 1).period(6).start.toString())
        assertEquals("13:30", LocalDate.of(2026, 10, 1).period(6).start.toString())
        assertEquals("07:50", start.period(1).start.toString())
    }

    @Test fun academicYearRollover() {
        assertEquals(AcademicTerm(2025, 3), AcademicTerm.at(LocalDate.of(2026, 1, 31)))
        assertEquals(AcademicTerm(2025, 12), AcademicTerm.at(LocalDate.of(2026, 2, 1)))
        assertEquals(AcademicTerm(2026, 3), AcademicTerm.at(LocalDate.of(2026, 8, 1)))
    }
}
