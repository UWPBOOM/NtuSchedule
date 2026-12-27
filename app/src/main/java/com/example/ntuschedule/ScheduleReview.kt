package com.example.ntuschedule

import java.time.LocalDate

internal data class ScheduleLoss(
    val beforeCount: Int,
    val incomingCount: Int,
    val beforeLessons: Int,
    val incomingLessons: Int,
    val summary: String
)

/** Compare school data, not locally edited or manually added lessons. Splitting one
 * row across two week ranges (or the inverse) must not look like a deletion. */
internal fun detectScheduleLoss(before: List<Course>, incoming: List<Course>): ScheduleLoss? {
    val rows = before.filterNot { it.source == MANUAL }
    val old = rows.flatMap { it.originalParts() }
    if (old.isEmpty()) return null
    val oldNames = old.mapTo(hashSetOf()) { it.name }
    val names = incoming.mapTo(hashSetOf()) { it.name }
    val previousLessons = old.sumOf { it.weekNumbers().size }
    val lessons = incoming.sumOf { it.weekNumbers().size }
    fun dropped(from: Int, to: Int) = from > to &&
        (to * 2L <= from || (from - to >= 3 && to * 4L <= from * 3L))
    val reason = when {
        dropped(oldNames.size, names.size) || dropped(previousLessons, lessons) ->
            "可能只读取了部分课表，请确认教务页面已加载完整。"
        names.none { it in oldNames } -> "课程名称全部不同，请核对账号、学期和导入目标。"
        else -> return null
    }
    return ScheduleLoss(rows.size, incoming.size, previousLessons, lessons,
        "原课表 ${rows.size} 条记录（$previousLessons 课次），本次 ${incoming.size} 条（$lessons 课次）。$reason")
}

internal data class ScheduleConflict(val firstDate: LocalDate, val weeks: List<Int>, val summary: String)

private const val MAX_CONFLICTS = 100

private data class Subjects(val first: String, val second: String)
private data class ConflictSlot(val pair: Subjects, val day: Int, val periods: Int)

private fun Int.periodsLabel(): String {
    val slots = (1..PERIODS).filter { this and (1 shl it) != 0 }
    return if (slots.last() - slots.first() + 1 == slots.size && slots.size > 1) {
        "第 ${slots.first()}–${slots.last()} 节"
    } else "第 ${slots.joinToString("、")} 节"
}

// Compare actual occupied periods instead of row IDs (new rows often share id 0).
// A room change on its own does not create a new time conflict.
private fun newOverlaps(old: List<Course>, current: List<Course>): Map<Subjects, Int> {
    val overlaps = linkedMapOf<Subjects, Int>()
    for (period in 1..PERIODS) {
        fun counts(rows: List<Course>) = rows.asSequence()
            .filter { period in it.startPeriod..it.endPeriod }.groupingBy { it.name }.eachCount()
        val now = counts(current)
        if (now.isEmpty()) continue
        val previous = counts(old)
        for ((name, count) in now) {
            // Every new pair must involve at least one new occupant.
            if (count <= previous.getOrDefault(name, 0)) continue
            for (other in now.keys) {
                if (name == other && count < 2) continue
                val pair = if (name <= other) Subjects(name, other) else Subjects(other, name)
                if (overlaps.size >= MAX_CONFLICTS && pair !in overlaps) break
                overlaps[pair] = overlaps.getOrDefault(pair, 0) or (1 shl period)
            }
        }
    }
    return overlaps
}

internal fun newScheduleConflicts(
    before: List<Course>,
    after: List<Course>,
    previousMonday: LocalDate,
    monday: LocalDate,
    moves: List<ScheduleAdjustment> = emptyList()
): List<ScheduleConflict> {
    val previous = ScheduleCalendar(previousMonday, before, moves)
    val current = ScheduleCalendar(monday, after, moves)
    val dates = linkedMapOf<ConflictSlot, MutableList<Int>>()
    for (week in 1..current.term.weeks) {
        for (day in 1..7) {
            val date = current.term.day(week, day)
            val rows = current[date]
            if (rows.size < 2) continue
            for ((pair, periods) in newOverlaps(previous[date], rows)) {
                val slot = ConflictSlot(pair, day, periods)
                if (dates.size < MAX_CONFLICTS || slot in dates) dates.getOrPut(slot) { mutableListOf() }.add(week)
            }
        }
    }
    return dates.map { (slot, weeks) ->
        val date = current.term.day(weeks.first(), slot.day)
        val names = slot.pair
        val label = if (names.first == names.second) "${names.first}（同名课程重叠）"
            else "${names.first} 与 ${names.second}"
        ScheduleConflict(date, weeks,
            "$label\n第 ${weeks.weekLabel()} · 周${date.dayLabel} · ${slot.periods.periodsLabel()}")
    }
}
