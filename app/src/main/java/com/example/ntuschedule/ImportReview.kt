package com.example.ntuschedule

import java.time.LocalDate

internal data class OverwriteReview(val count: Int, val manualCount: Int, val conflicts: List<ScheduleConflict>)

internal data class ImportReview(
    val ignored: List<IgnoredCourse>,
    val filtered: ParsedSchedule,
    val uncertain: Int,
    val loss: ScheduleLoss?,
    val overwrite: OverwriteReview,
    val keepingManual: OverwriteReview?
)

// Use the old school fields even for rows whose local teacher, day or name was edited.
// Never suppress a different section simply because the subject has the same name.
internal fun reviewImport(
    before: List<Course>, result: ParsedSchedule, ignored: List<IgnoredCourse>,
    previousMonday: LocalDate, monday: LocalDate, moves: List<ScheduleAdjustment>, sameTerm: Boolean
): ImportReview {
    var uncertain = 0
    val filtered = if (ignored.isEmpty()) result else {
        fun Course.key() = Triple(name, teacher, unscheduled)
        fun Course.slot(c: Course) = dayOfWeek == c.dayOfWeek && startPeriod == c.startPeriod && endPeriod == c.endPeriod
        val hidden = ignored.flatMap { it.course.originalParts() }.groupBy { it.key() }
        val visible = before.filter { it.source != MANUAL }.flatMap { it.originalParts() }.groupBy { it.key() }
        val incoming = result.courses.groupBy { it.key() }
        val kept = result.courses.mapNotNull { row ->
            val key = row.key()
            val skipped = hidden[key] ?: return@mapNotNull row
            val active = visible[key].orEmpty()
            // A single new row may combine a hidden segment and a still-visible segment.
            // Decide per occurrence, never discard a whole row on a partial overlap.
            var review = false
            val remaining = row.weekNumbers().filter { week ->
                fun Course.occurs() = week in weekNumbers()
                fun Course.matches() = slot(row) && room == row.room && occurs()
                when {
                    skipped.none { it.occurs() } -> true
                    active.any { it.matches() } -> true
                    skipped.any { it.matches() } -> false
                    active.any { it.slot(row) && it.occurs() } -> true
                    skipped.any { it.slot(row) && it.occurs() } -> false
                    active.none { it.occurs() } && incoming.getValue(key).none {
                        it !== row && it.occurs()
                    } -> false
                    else -> { review = true; true }
                }
            }
            if (review) uncertain++
            if (remaining.isEmpty()) null else row.copy(weeks = remaining.joinToString(","))
        }
        result.copy(courses = kept)
    }
    val loss = if (sameTerm && filtered.canReplace) detectScheduleLoss(before, filtered.courses) else null
    fun overwrite(keepManual: Boolean): OverwriteReview {
        val rows = result.replacementRows(before, keepManual)
        val conflicts = if (result.canReplace)
            newScheduleConflicts(before, rows, previousMonday, monday, moves) else emptyList()
        return OverwriteReview(rows.size, rows.count { it.source == MANUAL }, conflicts)
    }
    val keepingManual = if (sameTerm && result.canReplace && before.any { it.source == MANUAL }) overwrite(true) else null
    return ImportReview(ignored, filtered, uncertain, loss, overwrite(false), keepingManual)
}
