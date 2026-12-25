package com.example.ntuschedule

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class BellScheduleTest {
    private val april = LocalDate.of(2026, 4, 30)
    private val may = april.plusDays(1)
    private val auto = BellSchedule()

    @Test fun autoUsesTheLessonDateAndFixedModesIgnoreSeason() {
        assertEquals(LocalTime.of(13, 30), auto.period(april, 6).start)
        assertEquals(LocalTime.of(14, 0), auto.period(may, 6).start)
        assertEquals(auto.period(april, 6), auto.withMode(ClockMode.WINTER, april).period(may, 6))
        assertEquals(auto.period(may, 6), auto.withMode(ClockMode.SUMMER, may).period(april, 6))
    }

    @Test fun customTimesSurviveModeChangesAndDriveCourseProgress() {
        val defaults = auto.withMode(ClockMode.CUSTOM, april)
        val custom = defaults.copy(custom = listOf(Slot(480, 510)) + defaults.custom.drop(1))
        assertTrue(custom.valid)
        assertEquals(custom, BellSchedule.read(custom.withMode(ClockMode.SUMMER, may).encode()).withMode(ClockMode.CUSTOM, may))
        val course = Course(name = "数学", teacher = "教师", room = "309", dayOfWeek = 1,
            startPeriod = 1, endPeriod = 2, weeks = "1,2", colorIndex = 2)
        assertEquals(LocalTime.of(8, 0), custom.start(course, may))
        assertEquals(LocalTime.of(9, 20), custom.end(course, may))
        assertEquals(0f, custom.fraction(may, 1, LocalTime.of(7, 55)), 0f)
        assertEquals(.5f, custom.fraction(may, 1, LocalTime.of(8, 15)), 0f)
        assertEquals(1f, custom.fraction(may, 1, LocalTime.of(8, 59)), 0f)
    }

    @Test fun progressPausesDuringBreaksAndEndsOnTheBell() {
        val lesson = Course(name = "数学", teacher = "教师", room = "A", dayOfWeek = 5,
            startPeriod = 1, endPeriod = 2, weeks = "1", colorIndex = 0)
        fun at(h: Int, m: Int) = auto.progress(lesson, may, LocalTime.of(h, m))
        assertNull(at(7, 49))
        assertEquals(LessonProgress(0f), at(7, 50))
        assertEquals(LessonProgress(.5f, 10), at(8, 30))
        assertEquals(LessonProgress(.5f, 1), at(8, 39))
        assertEquals(LessonProgress(.5f), at(8, 40))
        assertEquals(LessonProgress(.75f), at(9, 0))
        assertNull(at(9, 20))
        assertNull(auto.progress(lesson.copy(dayOfWeek = 0), may, LocalTime.NOON))
    }

    @Test fun rejectsZeroLengthOverlapMissingAndOutOfDaySlots() {
        val slots = auto.withMode(ClockMode.CUSTOM, april).custom
        for (first in listOf(Slot(-1, 500), Slot(480, 480), Slot(480, 521), Slot(480, 1440), Slot(1441, 1442))) {
            val bad = BellSchedule(ClockMode.CUSTOM, listOf(first) + slots.drop(1))
            assertFalse(bad.valid)
            assertEquals(auto, BellSchedule.read(bad.encode()))
        }
        assertFalse(BellSchedule(ClockMode.CUSTOM).valid)
        assertFalse(BellSchedule(ClockMode.CUSTOM, slots.dropLast(1)).valid)
        assertTrue(BellSchedule(ClockMode.CUSTOM, listOf(Slot(480, 520)) + slots.drop(1)).valid)
        assertEquals(auto, BellSchedule.read("invalid"))
    }
}
