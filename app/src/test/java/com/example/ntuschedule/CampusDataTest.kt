package com.example.ntuschedule

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey

class CampusDataTest {
    @Test fun drawerUsesTheActiveTermAcrossNewYearAndShowsItsBoundaries() {
        val term = Term(LocalDate.of(2026, 8, 31))
        assertEquals("尚未开学  ·  8 月 30 日", term.drawerDate(term.start.minusDays(1)))
        assertEquals("第 1 周  ·  8 月 31 日", term.drawerDate(term.start))
        assertEquals("第 17 周  ·  12 月 26 日", term.drawerDate(LocalDate.of(2026, 12, 26)))
        assertEquals("第 18 周  ·  1 月 1 日", term.drawerDate(LocalDate.of(2027, 1, 1)))
        assertEquals("第 20 周  ·  1 月 17 日", term.drawerDate(term.lastDay))
        assertEquals("学期已结束  ·  1 月 18 日", term.drawerDate(term.lastDay.plusDays(1)))
    }

    private val sample = """{"year":2026,"semester":3,"updated":100,"rows":[
        {"kcmc":"待定课程","kssj":"另行通知"},
        {"kcmc":"数学","kssj":"2026-12-25(10:30-12:30)","cdmc":"JX03-109","zwh":"13"},
        {"kcmc":"力学","kssj":"2026年12月24日（8：00～10：00）"}]}"""

    @Test fun simpleRoomQueries() {
        val room = CampusRoom("001", "JX03-109", "3号楼", "普通教室", 80, "")
        listOf("", "JX", "jx03", "jx03109", "jx3-109", "03109", "109", " jX 03 - 109 ",
            "ＪＸ０３－１０９", "JX03—109", "3号楼").forEach { assertTrue(it, room.matches(it)) }
        listOf("jx04109", "JX03-209", "jy").forEach { assertFalse(it, room.matches(it)) }
    }

    @Test fun searchWorksWithOtherBuildingsNamesAndCodes() {
        val rooms = listOf(
            CampusRoom("X-991", "SY12–408", "12号楼", "实验室", 40, ""),
            CampusRoom("B_810", "北区报告厅", "文科楼", "普通教室", 70, ""),
            CampusRoom("C-12", "A07-306", "7号楼", "语音教室", 40, "")
        )
        fun check(index: Int, vararg queries: String) = queries.forEach { text ->
            assertEquals(text, listOf(rooms[index]), rooms.filter { it.matches(text) })
        }
        check(0, "sy", "Sy12 408", "SY12408", "１２号楼４０８", "12号楼", "408", "x991")
        check(1, "北区", "报告厅", "文科楼", "文科 报告", "b810")
        check(2, "A7306", "A-07 306", "７号楼306室", "306", "c12")
        assertFalse(rooms[0].matches("2号楼"))
        assertFalse(rooms[1].matches("9号楼"))
        assertTrue(rooms.all { it.matches("") })
    }

    @Test fun roomWarningsAndNumbers() {
        val list = CampusRoom.read("""{"rows":[{"cdmc":"A","bz":"已被后勤收走2024.06"},
            {"cdmc":"B","zws":"60"},{"cdmc":"C","bz":"维修中"}]}""")
        assertEquals(60, list.first().seats)
        assertEquals(2, list.count { it.restricted })
    }

    @Test fun nextExamChangesAtBoundaries() {
        val exams = ExamList.read(sample)!!
        val first = exams.items.first()
        assertEquals("力学", first.course)
        val from = LocalDateTime.of(2026,12,24,8,0)
        assertEquals("1 天 1 小时 1 分钟", first.countdown(from.minusMinutes(1501)))
        assertEquals("1 分钟", first.countdown(from.minusSeconds(1)))
        assertEquals("考试中", first.countdown(from))
        assertEquals("已结束", first.countdown(from.plusHours(2)))
        assertEquals("数学", exams.next(from.plusHours(2))?.course)
        assertNull(exams.next(from.plusDays(2)))
        assertEquals("时间待确认", exams.items.last().countdown(from))
    }

    @Test fun malformedDatesDoNotGenerateCountdowns() {
        listOf("2027-2-29(8:00-10:00)", "2026-1-1(13:30-10:30)", "待定", "2026-5-5 9:20").forEach {
            assertNull(parseExamTime(it))
        }
        assertNull(ExamList.read("x"))
    }

    @Test fun sessionScopeIgnoresUnrelatedCookiesAndRejectsAmbiguousOwners() {
        val first = requireNotNull(examSessionKey("route=one; JSESSIONID=private-session; theme=dark"))
        assertEquals(first, examSessionKey("JSESSIONID=private-session; route=two"))
        assertNotEquals(first, examSessionKey("JSESSIONID=another-session"))
        assertFalse(first.contains("private-session"))
        for (cookies in listOf(null, "", "other=1", "JSESSIONID=", "JSESSIONID=A; JSESSIONID=B"))
            assertNull(examSessionKey(cookies))
    }

    @Test fun switchedSessionCannotSeeAnyOfThePreviousTerms() {
        val profile = ScheduleProfile(name = "A")
        val term = AcademicTerm(2026, 3)
        val other = AcademicTerm(2026, 12)
        val prefs = mutablePreferencesOf(Prefs.examTerm(term) to sample)
        prefs.migrateExamCache()
        assertNull(prefs[Prefs.examTerm(term)])
        prefs.storeExams("A", term, sample)
        prefs.migrateExamCache()
        val data = ScheduleData(listOf(profile), emptyList(), prefs)
        assertNotNull(data.exams(term, "A"))
        assertNull(data.exams(term, null))
        assertNull(data.exams(term, "B"))
        prefs.storeExams("B", other, sample.replace("\"semester\":3", "\"semester\":12"))
        assertNull(prefs[Prefs.examTerm(term)])
        assertNull(data.exams(other, "A"))
        assertNotNull(data.exams(other, "B"))
        prefs.clearExamCache()
        assertNull(prefs[Prefs.examSession])
        assertNull(data.exams(other, "B"))
    }

    @Test fun examsStayIndependentOfProfilesAndOfOtherTerms() {
        val a = ScheduleProfile(name = "A")
        val b = ScheduleProfile(name = "B")
        val term = AcademicTerm(2026, 3)
        val other = AcademicTerm(2026, 12)
        val old = stringPreferencesKey("${a.id}_exam_schedule")
        val prefs = mutablePreferencesOf(old to sample)
        prefs.migrateExamCache()
        assertNull(prefs[old])
        assertNull(ScheduleData(listOf(a,b), emptyList(), prefs).exams(term, "user1"))
        prefs.storeExams("user1", term, sample)
        assertEquals(3, ScheduleData(listOf(a,b), emptyList(), prefs).exams(term, "user1")?.items?.size)
        prefs[Prefs.selected] = b.id
        val data = ScheduleData(listOf(a,b), emptyList(), prefs)
        assertEquals(3, data.exams(term, "user1")?.items?.size)
        assertNull(data.exams(other, "user1"))
        prefs[Prefs.examTerm(other)] = sample.replace("\"semester\":3", "\"semester\":12")
        prefs.remove(Prefs.examTerm(term))
        assertEquals(3, data.exams(other, "user1")?.items?.size)
        assertNull(data.exams(term, "user1"))
        prefs.clearExamCache()
        assertNull(data.exams(other, "user1"))
        assertEquals(b.id, prefs[Prefs.selected])
    }
}
