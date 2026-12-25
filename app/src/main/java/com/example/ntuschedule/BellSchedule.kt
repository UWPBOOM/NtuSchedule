package com.example.ntuschedule

import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class ClockMode(val label: String) { AUTO("自动"), WINTER("冬令"), SUMMER("夏令"), CUSTOM("自定") }

@Serializable
data class Slot(val start: Int, val end: Int) {
    val valid get() = start in 0..1438 && end in (start + 1)..1439
    fun asPeriod() = Period(LocalTime.ofSecondOfDay(start * 60L), LocalTime.ofSecondOfDay(end * 60L))
    companion object {
        fun from(period: Period) = Slot(period.start.toSecondOfDay() / 60, period.end.toSecondOfDay() / 60)
    }
}

data class LessonProgress(val fraction: Float, val breakMinutes: Int = 0)

@Serializable
data class BellSchedule(val mode: ClockMode = ClockMode.AUTO, val custom: List<Slot> = emptyList()) {
    val valid get() = (custom.isEmpty() && mode != ClockMode.CUSTOM) ||
        custom.size == PERIODS && custom.all { it.valid } && custom.zipWithNext().all { (a, b) -> a.end <= b.start }
    val description get() = when (mode) {
        ClockMode.AUTO -> "自动切换冬夏令时"
        ClockMode.SUMMER -> "固定夏令时"
        ClockMode.WINTER -> "固定冬令时"
        ClockMode.CUSTOM -> "自定义作息"
    }

    fun period(date: LocalDate, number: Int): Period = when (mode) {
        ClockMode.AUTO -> date.period(number)
        ClockMode.SUMMER -> summer[number - 1]
        ClockMode.WINTER -> winter[number - 1]
        ClockMode.CUSTOM -> custom[number - 1].asPeriod()
    }

    fun start(course: Course, date: LocalDate) = period(date, course.startPeriod).start
    fun end(course: Course, date: LocalDate) = period(date, course.endPeriod).end
    fun fraction(date: LocalDate, number: Int, now: LocalTime): Float {
        val period = period(date, number)
        val minutes = ChronoUnit.MINUTES.between(period.start, period.end)
        return (ChronoUnit.MINUTES.between(period.start, now).toFloat() / minutes).coerceIn(0f, 1f)
    }

    /** Teaching time, paused between periods, even if the user edits the bell times. */
    fun progress(course: Course, date: LocalDate, now: LocalTime): LessonProgress? {
        if (course.unscheduled || now < start(course, date) || now >= end(course, date)) return null
        var total = 0L
        var elapsed = 0L
        var resumeIn = 0
        for (i in course.startPeriod..course.endPeriod) {
            val slot = period(date, i)
            val length = ChronoUnit.MINUTES.between(slot.start, slot.end)
            total += length
            elapsed += ChronoUnit.MINUTES.between(slot.start, now).coerceIn(0L, length)
            if (now < slot.start && resumeIn == 0 && i > course.startPeriod &&
                now >= period(date, i - 1).end) {
                resumeIn = ChronoUnit.MINUTES.between(now, slot.start).toInt()
            }
        }
        return LessonProgress(elapsed.toFloat() / total, resumeIn)
    }

    fun withMode(newMode: ClockMode, today: LocalDate): BellSchedule {
        val values = if (newMode == ClockMode.CUSTOM && custom.isEmpty()) {
            (1..PERIODS).map { Slot.from(period(today, it)) }
        } else custom
        return BellSchedule(newMode, values)
    }

    fun encode() = Json.encodeToString(this)
    companion object {
        fun read(raw: String?): BellSchedule = raw?.let {
            runCatching { Json.decodeFromString<BellSchedule>(it) }.getOrNull()?.takeIf { v -> v.valid }
        } ?: BellSchedule()
    }
}
