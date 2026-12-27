package com.example.ntuschedule

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

// Material DatePicker encodes a civil date as midnight UTC. Never subtract this
// instant from the wall clock to decide whether a teaching week has started.
fun Long.pickerDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
fun LocalDate.pickerMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
val LocalDate.dayLabel get() = "一二三四五六日"[dayOfWeek.value - 1]
val LocalDate.shortDate get() = "${monthValue}月${dayOfMonth}日"
val LocalDate.isSummer get() = monthValue in 5..9

data class ScheduleAdjustment(val fromDate: LocalDate, val toDate: LocalDate)

const val STANDARD_WEEKS = 20
const val MAX_WEEKS = 30
const val PERIODS = 12

data class Term(val start: LocalDate, val weeks: Int = STANDARD_WEEKS) {
    init { require(start == start.monday() && weeks in 1..MAX_WEEKS) }
    val lastDay: LocalDate = start.plusWeeks(weeks.toLong()).minusDays(1)
    fun week(date: LocalDate): Int = Math.floorDiv(ChronoUnit.DAYS.between(start, date), 7L).toInt() + 1
    fun day(week: Int, day: Int): LocalDate = start.plusDays((week - 1) * 7L + day - 1)
    fun clamp(date: LocalDate): LocalDate = date.coerceIn(start, lastDay)
    operator fun contains(date: LocalDate) = date in start..lastDay
}

data class Period(val start: LocalTime, val end: LocalTime)
private fun periods(vararg times: String) = times.map { Period(LocalTime.parse(it), LocalTime.parse(it).plusMinutes(40)) }
private val morning = periods("07:50", "08:40", "09:35", "10:30", "11:20")
internal val summer = morning + periods("14:00", "14:50", "15:50", "16:40", "19:00", "19:50", "20:40")
internal val winter = morning + periods("13:30", "14:20", "15:20", "16:10", "18:30", "19:20", "20:10")
fun LocalDate.period(number: Int) = (if (isSummer) summer else winter)[number - 1]
fun Course.weekNumbers() = weeks.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..MAX_WEEKS }.distinct()
val Course.periodLabel get() = if (startPeriod == endPeriod) "第 $startPeriod 节" else "第 $startPeriod–$endPeriod 节"
val Course.unscheduled get() = dayOfWeek == 0 || (name.startsWith("[实践] ") && dayOfWeek == 7 && startPeriod == 10 && endPeriod == 12)
val Course.title get() = name.removePrefix("[实践] ")

fun Collection<Int>.weekLabel(): String {
    val sorted = distinct().sorted()
    val spans = mutableListOf<String>()
    var i = 0
    while (i < sorted.size) {
        val first = sorted[i]
        while (i < sorted.lastIndex && sorted[i + 1] == sorted[i] + 1) i++
        spans += if (first == sorted[i]) "$first" else "$first–${sorted[i]}"
        i++
    }
    return spans.joinToString("、") + " 周"
}

/** Single calendar for the agenda, grid, date picker and rescheduling checks. */
class ScheduleCalendar(firstDay: LocalDate, val courses: List<Course>, moves: List<ScheduleAdjustment>) {
    val term = Term(firstDay.monday(), maxOf(STANDARD_WEEKS, courses.maxOfOrNull {
        it.weekNumbers().maxOrNull() ?: 0
    } ?: 0))
    private val dated = mutableMapOf<LocalDate, MutableList<Course>>()
    private val practices = mutableMapOf<Int, MutableList<Course>>()

    init {
        courses.forEach { course ->
            course.weekNumbers().forEach { week ->
                if (course.unscheduled) {
                    practices.getOrPut(week) { mutableListOf() }.add(course)
                } else if (course.dayOfWeek in 1..7 && course.startPeriod in 1..PERIODS &&
                    course.endPeriod in course.startPeriod..PERIODS) {
                    dated.getOrPut(term.day(week, course.dayOfWeek)) { mutableListOf() }.add(course)
                }
            }
        }
        for ((from, to) in moves) {
            if (from == to || from !in term || to !in term) continue
            val moving = dated.remove(from) ?: continue
            // Retain the original course so editing a moved lesson still edits the right record.
            dated.getOrPut(to) { mutableListOf() }.addAll(moving)
        }
        dated.values.forEach { it.sortBy(Course::startPeriod) }
    }

    operator fun get(date: LocalDate): List<Course> = dated[date].orEmpty()
    fun practices(week: Int): List<Course> = practices[week].orEmpty()
    fun weekCount(week: Int) = (1..7).sumOf { get(term.day(week, it)).size }

    // Preview an actual day after rescheduling, without moving the home screen.
    fun previewDate(today: LocalDate, grid: Boolean): LocalDate {
        val anchor = term.clamp(today)
        if (!grid) return dated.keys.minWithOrNull(compareBy<LocalDate> {
            kotlin.math.abs(ChronoUnit.DAYS.between(anchor, it))
        }.thenByDescending { it }) ?: anchor
        val current = term.week(anchor)
        val week = (1..term.weeks).filter { weekCount(it) > 0 }
            .minByOrNull { kotlin.math.abs(it - current) } ?: current
        return term.day(week, anchor.dayOfWeek.value)
    }

    fun previewLessons(today: LocalDate): List<Course> {
        val lessons = get(previewDate(today, grid = false))
        val first = lessons.firstOrNull() ?: return emptyList()
        val second = lessons.firstOrNull { it.startPeriod > first.endPeriod }
        return listOfNotNull(first, second)
    }
}

data class AcademicTerm(val year: Int, val semester: Int) {
    init { require(year in 1900..2200 && semester in setOf(3, 12)) }
    // Published NTU week one. Other semesters stay editable without projecting this year's date.
    val knownMonday: LocalDate? get() = when {
        year == 2026 && semester == 3 -> LocalDate.of(2026, 8, 31)
        else -> null
    }
    // Never treat an unrelated profile's first Monday as this term's start.
    fun importStart(profileStart: LocalDate?, reported: LocalDate? = null): LocalDate? {
        if (reported != null) return reported.takeIf { it == it.monday() && it in this }
        return profileStart?.takeIf { it == it.monday() && it in this } ?: knownMonday
    }

    operator fun contains(day: LocalDate): Boolean {
        val firstMonth = if (semester == 3) LocalDate.of(year, 8, 1) else LocalDate.of(year + 1, 2, 1)
        return day >= firstMonth && day < firstMonth.plusMonths(6)
    }

    val pickerMonth: LocalDate get() =
        if (semester == 3) LocalDate.of(year, 9, 1) else LocalDate.of(year + 1, 2, 1)

    val yearLabel get() = "$year–${year + 1}"
    val semesterLabel get() = if (semester == 3) "第一学期" else "第二学期"
    companion object {
        fun at(date: LocalDate) = AcademicTerm(
            if (date.monthValue >= 8) date.year else date.year - 1,
            if (date.monthValue in 2..7) 12 else 3
        )
    }
}
