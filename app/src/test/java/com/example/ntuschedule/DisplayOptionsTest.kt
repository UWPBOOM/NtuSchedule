package com.example.ntuschedule

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DisplayOptionsTest {
    private val monday = LocalDate.of(2026, 8, 31)
    private val course = Course(name = "数学", teacher = "周老师", room = "301",
        dayOfWeek = 1, startPeriod = 1, endPeriod = 2, weeks = "1", colorIndex = 0)

    @Test fun roundTripsEveryAlignmentAndStyle() {
        for (preset in listOf(GridLayout(), GridLayout.compact, GridLayout.outline, GridLayout.clear)) {
            for (position in 0..8) {
                val custom = preset.copy(align = position, weeks = true, opacity = 65, width = 85)
                assertEquals(custom, GridLayout.read(custom.encode()))
            }
        }
        val options = ViewOptions(night = 2, startView = 2, keepAwake = true, hideFinished = true)
        assertEquals(options, ViewOptions.read(options.encode()))
    }

    @Test fun layoutLibraryUpgradesOldFavoriteAndReusesMultipleIndependentCopies() {
        val saved = LayoutPresets.read(null, GridLayout.compact.encode())
        assertEquals(GridLayout.compact, saved.items.single().style)
        val many = saved.keep("晚自习", GridLayout.clear).keep("考试周", GridLayout.outline)
        val updated = many.keep("  晚自习 ", GridLayout(align = 2, roomFormat = 2))
        assertEquals(3, updated.items.size)
        assertEquals(GridLayout.clear, many.items.first { it.name == "晚自习" }.style)
        assertEquals(2, updated.items.first().style.align)
        assertEquals(updated, LayoutPresets.read(updated.encode()))
        assertEquals(2, updated.drop("考试周").items.size)
        assertTrue(runCatching { updated.keep("  ", GridLayout()) }.isFailure)
    }

    @Test fun roomNumberModeNeverInventsANumber() {
        val auto = GridLayout()
        assertEquals("主教学楼\n205", auto.roomLabel("主教学楼 205", true))
        assertEquals("实验楼\nB302", auto.roomLabel("实验楼B302", true))
        assertEquals("综合楼 205", auto.roomLabel("综合楼 205", false))
        assertEquals("实验楼 201", auto.copy(roomFormat = 1).roomLabel("实验楼 201", true))
        val number = auto.copy(roomFormat = 2)
        assertEquals("B205", number.roomLabel("理科楼 B205室", true))
        assertEquals("操场南区", number.roomLabel("操场南区", false))
        assertEquals("A-303", number.roomLabel("A-303", true))
        assertEquals("实验楼 207 / 210", number.roomLabel("实验楼 207 / 210", true))
    }

    @Test fun dailyCardStyleRoundTripsAndKeepsOldOptions() {
        val style = AgendaStyle.spacious.copy(alignment = 2, showWeeks = true, timeAxis = 2)
        val v = ViewOptions(hideFinished = true, agenda = style)
        assertEquals(v, ViewOptions.read(v.encode()))
        assertEquals(AgendaStyle(), ViewOptions.read("""{"night":2,"showRoom":false}""").agenda)
        val clamped = ViewOptions.read("""{"agenda":{"height":-5, "alignment":4,"titleSize":900}}""").agenda
        assertEquals(54, clamped.height)
        assertEquals(2, clamped.alignment)
        assertEquals(24, clamped.titleSize)
    }

    @Test fun agendaPreservesNinePositionsAndPreviousHorizontalPreferences() {
        val old = ViewOptions.read("""{"agenda":{"alignment":2,"height":92}}""")
        assertEquals(5, old.agenda.position)
        assertEquals(92, old.agenda.height)
        for (pos in 0..8) {
            val style = AgendaStyle().aligned(pos).copy(detailSize = 13, textSpacing = 10, opacity = 70,
                cardStyle = 2, teacherFirst = true, roomNumber = true, shortTitle = true)
            assertEquals(pos, style.position)
            assertEquals(style, ViewOptions.read(ViewOptions(agenda = style).encode()).agenda)
        }
        val safe = ViewOptions.read("""{"agenda":{"vertical":51, "detailSize":1,"opacity":999,"cardStyle":-1}}""")
        assertEquals(6, safe.agenda.position) // 左下，未指定水平位置时默认靠左
        assertEquals(10, safe.agenda.detailSize)
        assertEquals(100, safe.agenda.opacity)
        assertEquals(0, safe.agenda.cardStyle)
    }

    @Test fun agendaPreviewPicksRealDatesAndDistinctTimesEvenAfterRescheduling() {
        val thu = monday.plusDays(3)
        val tue = monday.plusDays(1)
        val third = course.copy(name = "英语", startPeriod = 3, endPeriod = 4)
        val overlapping = course.copy(name = "物理", startPeriod = 2, endPeriod = 3)
        val calendar = ScheduleCalendar(monday, listOf(course, third, overlapping,
            course.copy(name = "周四", dayOfWeek = 4)), listOf(ScheduleAdjustment(monday, tue)))
        assertEquals(tue, calendar.previewDate(monday, false))
        assertEquals(listOf(course, third), calendar.previewLessons(monday))
        assertEquals(thu, calendar.previewDate(monday.plusDays(2), false))
        assertEquals(monday.plusDays(4), calendar.previewDate(monday.plusWeeks(6).plusDays(4), true))
        assertTrue(ScheduleCalendar(monday, emptyList(), emptyList()).previewLessons(monday).isEmpty())
    }

    @Test fun protectsAgainstInvalidSettings() {
        assertEquals(GridLayout(), GridLayout.read("bad json"))
        assertEquals(ViewOptions(), ViewOptions.read(null))
        val safe = GridLayout.read("""{"align":-1,"height":5000,"width":1,"unknown":true}""")
        assertEquals(0, safe.align)
        assertEquals(110, safe.height)
        assertEquals(70, safe.width)
    }

    @Test fun smartWeekNeverHidesMovedCourseOrToday() {
        val style = GridLayout(weekdays = 1, trimEvening = true)
        val ordinary = ScheduleCalendar(monday, listOf(course), emptyList())
        assertEquals(5, style.days(ordinary, monday, monday))
        assertEquals(7, style.days(ordinary, monday, monday.plusDays(6)))
        assertEquals(9, style.periods(ordinary, monday))
        val moved = ScheduleCalendar(monday, listOf(course.copy(startPeriod = 10, endPeriod = 11)),
            listOf(ScheduleAdjustment(monday, monday.plusDays(5))))
        assertEquals(6, style.days(moved, monday, monday))
        assertEquals(11, style.periods(moved, monday))
    }

    @Test fun termAndDateAreReadOnlyFromValidData() {
        val date = """{"monday":"2026-08-31","datas":{"kbList":[{"kcmc":"数学","xqj":"1","jcs":"1,2,3","zcd":"1-9周(单)"}]}}"""
        val result = CourseParser.parse(date)
        assertEquals(monday, result.firstMonday)
        assertEquals(3, result.courses.single().endPeriod)
        assertNull(CourseParser.parse(date.replace("08-31","09-01")).firstMonday)
        assertEquals(1, CourseParser.parse(date.replace("1,2,3","1,3,5")).skipped)
    }
}
