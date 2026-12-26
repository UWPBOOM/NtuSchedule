package com.example.ntuschedule

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CourseParserTest {
    private val sample = """
        <table><tr><td id="0-3" rowspan="3"><div class="timetable_con">
        <u class="title">【调】微积分◆</u>
        <p><i title="上课教师"></i>张老师</p>
        <p><i title="上课地点"></i>啬园校区 主楼203</p>
        <p><i title="节/周"></i>（3－5节）1-7周(单)，8～10周</p></div>
        <div class="timetable_con"><span class="title">物理</span>
        <p><span title="节/周">(4节)2-16周（双）</span></p></div></td></tr></table>
        <span>其它课程：</span><span>工程训练◆李老师(共1周)/17周/实训楼；</span>
    """.trimIndent()

    @Test fun parsesSundayDetailsParitySinglePeriodsAndPractice() {
        val parsed = CourseParser.parse(sample)
        assertEquals(3, parsed.courses.size)
        assertEquals(0, parsed.skipped)
        with(parsed.courses[0]) {
            assertEquals("微积分", name)
            assertEquals("张老师", teacher)
            assertEquals("主楼203", room)
            assertEquals(7, dayOfWeek)
            assertEquals(5, endPeriod)
            assertEquals("1,3,5,7,8,9,10", weeks)
        }
        with(parsed.courses[1]) {
            assertEquals(4, startPeriod)
            assertEquals(4, endPeriod)
            assertEquals("2,4,6,8,10,12,14,16", weeks)
        }
        assertTrue(parsed.courses[2].unscheduled)
        assertEquals("李老师", parsed.courses[2].teacher)
    }

    @Test fun fontGridWithoutTitleAttributesAndASeparateDesignCourse() {
        val html = """
            <table id="kbgrid_table_0"><tr><td id="2-3" rowspan="3" class="td_wrap">
              <div class="timetable_con text-left">
                <span class="title"><font color="red">数据库</font><font>原理◆</font></span>
                <p><font color="gray">节/周：</font><font color="blue">(3-5节)1-15周(单),16周</font></p>
                <p><font color="green">啬园校区 主楼304</font></p><p><font>李老师</font></p>
              </div>
              <div class="timetable_con1"><u class="title">算法</u>
                <p>(3-4节)2-14周（双）</p><p>教室：西楼201</p><p>教师：张老师</p>
              </div>
            </td></tr></table><span>其它课程：</span><span>课程设计◆孙老师/17周/机房;</span>
        """
        val parsed = CourseParser.parse(html)
        assertEquals(3, parsed.courses.size)
        assertTrue(parsed.canReplace)
        with(parsed.courses.first()) {
            assertEquals("数据库原理", name)
            assertEquals("1,3,5,7,9,11,13,15,16", weeks)
            assertEquals(5, endPeriod)
            assertEquals("李老师", teacher)
            assertEquals("主楼304", room)
        }
        assertEquals("算法", parsed.courses[1].title)
        assertEquals("张老师", parsed.courses[1].teacher)
        assertTrue(parsed.courses.last().unscheduled)
        assertFalse(CourseParser.parse(html.substringAfter("</table>")).canReplace)
    }

    @Test fun listTableRetainsSectionsAcrossRowspanAndIgnoresMirrors() {
        val html = """
            <table id="kblist_table"><tbody>
            <tr><th>周三</th></tr>
            <tr><td rowspan="2">第3-4节</td><td><b class="title">甲</b>
              <p><font>周次：1-8周(共8周)</font></p><p>地点：东楼204</p><p>教师：李老师</p></td></tr>
            <tr><td><b class="title">乙</b><p>9-16周</p><p>西楼</p><p>许老师</p></td></tr>
            </tbody></table>
        """
        val parsed = CourseParser.parse(html)
        assertEquals(2, parsed.courses.size)
        assertEquals("东楼204", parsed.courses.first().room)
        assertEquals(3, parsed.courses.last().dayOfWeek)
        assertEquals(4, parsed.courses.last().endPeriod)
        assertEquals("9,10,11,12,13,14,15,16", parsed.courses.last().weeks)
    }

    @Test fun nestedPersonalRowsSupportSectionLabelsAndPracticeText() {
        val payload = """{"data":{"kbList":[
            {"kcmc":"中文","xqjmc":"星期三","jcs":"(第3-4节)","zcd":"第1-9周（单）"},
            {"kcmc":"数学","xqj":3,"jcs":"待定","jc":"第5节","zcd":"10-16(双)周"}],
            "practiceText":"课程设计◆甲/18周/实验室"}}"""
        val parsed = CourseParser.parse(payload)
        assertEquals(3, parsed.courses.size)
        assertTrue(parsed.canReplace)
        assertEquals("1,3,5,7,9", parsed.courses.first().weeks)
        assertEquals(3, parsed.courses.first().dayOfWeek)
        assertEquals("10,12,14,16", parsed.courses[1].weeks)
        assertEquals(5, parsed.courses[1].startPeriod)
    }

    @Test fun noGuessedWeekOrFabricatedTimeOnInvalidInput() {
        assertTrue(CourseParser.parseHtml("<form>统一身份认证</form>").isEmpty())
        assertEquals(1, CourseParser.parse(sample.replace("1-7周(单)，8～10周", "待定")).skipped)
        assertEquals("", CourseParser.parseWeeks("1-999999周"))
        assertEquals("", CourseParser.parseWeeks("6-3周"))
        assertEquals("1,2,4,6", CourseParser.parseWeeks("1、2,4,6周"))
    }

    @Test fun deduplicatesMirroredTablesAndDecodesWebViewStrings() {
        val courses = CourseParser.parseHtml(JSONObject.quote(sample + sample))
        assertEquals(3, courses.size)
        assertEquals("微积分", courses.first().name)
    }

    @Test fun malformedRowsCannotSilentlyEnableOverwrite() {
        val input = """{"datas":{"rows":[null, false, {"kcmc":null,"xqj":1,"jc":"1","zcd":"1周"},
            {"kcmc":"英语","xqj":1,"jc":"1","xm":null,"cdmc":null,"zcd":"1周"}],"sjkList":[null]}}"""
        val result = CourseParser.parse("\uFEFF  " + input)
        assertEquals(4, result.skipped)
        assertFalse(result.canReplace)
        assertEquals("未知教师", result.courses.single().teacher)
        assertEquals("未排地点", result.courses.single().room)
    }

    @Test fun parsesZhengfangRecordsWithoutLosingRoomConflicts() {
        val text = """{"kbList":[
            {"kcmc":"数学","xm":"甲","cdmc":"A","xqj":"1","jcs":"1-2","zcd":"1-16周"},
            {"kcmc":"数学","xm":"乙","cdmc":"B","xqj":1,"jc":"1-2节","zcd":"1-16周"},
            {"kcmc":"无效","xqj":1,"jcs":"1-25","zcd":"1-16周"}]}"""
        val result = CourseParser.parse(text)
        assertEquals(2, result.courses.size)
        assertEquals(1, result.skipped)
        assertEquals(1, result.subjects)
    }
}
