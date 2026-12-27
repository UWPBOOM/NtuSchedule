package com.example.ntuschedule

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val IMPORTED = "school"
internal const val MANUAL = "manual"
class StaleSchedule : IllegalStateException()

// Only the previous imported fields needed for three-way comparison, never raw web content or IDs.
@Serializable
private data class Baseline(
    val name: String, val teacher: String, val room: String,
    val day: Int, val from: Int, val to: Int, val weeks: String
) {
    fun asCourse() = Course(name = name, teacher = teacher, room = room, dayOfWeek = day,
        startPeriod = from, endPeriod = to, weeks = weeks, colorIndex = 0)
}

private fun Course.baseline() = Baseline(name, teacher, room, dayOfWeek, startPeriod, endPeriod, weeks)
private fun Course.key() = baseline().copy(weeks = weekNumbers().sorted().joinToString(","))
private fun Course.original() = when (source) {
    null, MANUAL, IMPORTED -> this
    else -> Json.decodeFromString<Baseline>(source).asCourse()
}

internal fun Course.hasValidSource(): Boolean = when (source) {
    null, IMPORTED, MANUAL -> true
    else -> runCatching {
        val c = original()
        c.name.isNotBlank() && c.name.length <= 512 && c.teacher.length <= 1024 && c.room.length <= 1024 &&
            c.dayOfWeek in 0..7 && c.startPeriod in 0..PERIODS && c.endPeriod in c.startPeriod..PERIODS &&
            (c.dayOfWeek == 0 || c.startPeriod > 0) && c.weeks.split(',').all { it.toIntOrNull() in 1..MAX_WEEKS }
    }.getOrDefault(false)
}

internal fun Course.sourceForEdit(): String = when (source) {
    null, MANUAL -> MANUAL
    IMPORTED -> Json.encodeToString(baseline())
    else -> source
}

private fun Course.applyChanges(old: Course, incoming: Course): Course {
    // A time range belongs together. Mixing the start and end of two ranges can make it invalid.
    val keepTime = startPeriod != old.startPeriod || endPeriod != old.endPeriod || unscheduled != old.unscheduled
    val next = copy(
        name = if (name == old.name) incoming.name else name,
        teacher = if (teacher == old.teacher) incoming.teacher else teacher,
        room = if (room == old.room) incoming.room else room,
        dayOfWeek = if (dayOfWeek == old.dayOfWeek && unscheduled == old.unscheduled) incoming.dayOfWeek else dayOfWeek,
        startPeriod = if (keepTime) startPeriod else incoming.startPeriod,
        endPeriod = if (keepTime) endPeriod else incoming.endPeriod,
        weeks = if (weekNumbers().toSet() == old.weekNumbers().toSet()) incoming.weeks else weeks
    )
    return next.copy(source = if (next.key() == incoming.key()) IMPORTED else Json.encodeToString(incoming.baseline()))
}

internal data class CourseChange(val previous: Course?, val incoming: Course?, val applied: Course?) {
    val legacy get() = previous != null && previous.source == null
    val adjusted get() = incoming != null && previous != null
    val protectedEdit get() = applied != null && (incoming == null || applied.key() != incoming.key())
}

class ScheduleMerge internal constructor(
    val target: ScheduleProfile,
    val previousMonday: LocalDate,
    val before: List<Course>,
    private val unchanged: List<Course>,
    internal val changes: List<CourseChange>
) {
    internal val additions = changes.count { it.previous == null }
    internal val adjustments = changes.count { it.adjusted }
    internal val removals = changes.count { it.incoming == null }
    internal val manualCount = before.count { it.source == MANUAL }
    internal val legacyCount = changes.count { it.legacy }
    internal val editedCount = before.count { it.source != MANUAL && it.original().key() != it.key() }

    internal fun merged(acceptedLegacy: Set<Int>): List<Course> = buildList {
        addAll(unchanged)
        for (change in changes) {
            val old = change.previous
            if (old != null && change.legacy && old.id !in acceptedLegacy) {
                add(old.copy(source = MANUAL))
                change.applied?.let { add(it.copy(id = 0)) }
            } else change.applied?.let { add(it) }
        }
    }

    companion object {
        fun compare(target: ScheduleProfile, monday: LocalDate, before: List<Course>, schedule: ParsedSchedule): ScheduleMerge {
            require(schedule.canReplace && before.all { it.profileId == target.id })
            val unchanged = mutableListOf<Course>()
            val changes = mutableListOf<CourseChange>()
            val colors = before.associateTo(mutableMapOf()) { it.name to it.colorIndex }
            val pending = linkedMapOf<Baseline, Course>()
            for (c in schedule.courses) {
                val color = colors.getOrPut(c.name) { colors.size }
                pending[c.key()] = c.copy(profileId = target.id, id = 0, colorIndex = color, source = IMPORTED)
            }
            val unmatched = mutableListOf<Pair<Course, Course>>()
            // Reserve exact matches before pairing moved slots of a repeated subject.
            // Prefer known imported rows over a legacy or manual duplicate.
            for (local in before.sortedBy { when (it.source) { MANUAL -> 2; null -> 1; else -> 0 } }) {
                if (local.source == MANUAL) {
                    unchanged.add(local)
                    pending.remove(local.key())
                    continue
                }
                val old = local.original()
                val exact = pending.remove(old.key())
                if (exact != null) unchanged.add(local.applyChanges(old, exact))
                else unmatched.add(local to old)
            }
            val bySubject = pending.values.groupBy { it.name to it.unscheduled }
                .mapValues { it.value.toMutableSet() }
            // With several sections and a cancellation, give the strongest match first pick.
            // Otherwise the first row in the database could steal another section's new slot.
            val ranked = unmatched.map { pair ->
                val old = pair.second
                val score = bySubject[old.name to old.unscheduled]?.take(128)
                    ?.maxOfOrNull { old.similarity(it) } ?: -1
                pair to score
            }.sortedByDescending { it.second }
            for ((pair, _) in ranked) {
                val (local, old) = pair
                val candidates = bySubject[old.name to old.unscheduled]
                // Limit work for pathological input with thousands of rows named alike.
                val incoming = candidates?.take(128)?.maxByOrNull { old.similarity(it) }
                if (incoming != null) {
                    candidates.remove(incoming)
                    pending.remove(incoming.key())
                    changes.add(CourseChange(local, incoming, local.applyChanges(old, incoming)))
                } else {
                    val kept = if (old.key() != local.key()) local.copy(source = MANUAL) else null
                    changes.add(CourseChange(local, null, kept))
                }
            }
            for (c in pending.values) changes.add(CourseChange(null, c, c))
            return ScheduleMerge(target, monday, before.sortedBy { it.id }, unchanged, changes)
        }
    }
}

private fun Course.similarity(other: Course): Int {
    var score = 0
    if (dayOfWeek == other.dayOfWeek) score += 8
    if (startPeriod == other.startPeriod && endPeriod == other.endPeriod) score += 6
    if (weeks == other.weeks) score += 5
    if (teacher == other.teacher) score += 4
    if (room == other.room) score += 2
    return score
}
