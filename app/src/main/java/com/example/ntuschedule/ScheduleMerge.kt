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

    fun valid() = name.isNotBlank() && name.length <= 512 && teacher.length <= 1024 && room.length <= 1024 &&
        day in 0..7 && from in 0..PERIODS && to in from..PERIODS &&
        (day == 0 || from > 0) && weeks.split(',').all { it.toIntOrNull() in 1..MAX_WEEKS }
}

private fun Iterable<Int>.weekText() = distinct().sorted().joinToString(",")
private fun Course.key() = Baseline(name, teacher, room, dayOfWeek, startPeriod, endPeriod, weekNumbers().weekText())
private fun Course.fields() = key().copy(weeks = "")

// Preview and replacement must agree on duplicates. Only existing local rows may retain IDs or manual provenance.
internal fun ParsedSchedule.replacementRows(before: List<Course>, keepManual: Boolean): List<Course> {
    val kept = if (keepManual) before.filter { it.source == MANUAL } else emptyList()
    val seen = kept.mapTo(hashSetOf()) { it.key() }
    return kept + courses.mapNotNull { row ->
        if (seen.add(row.key())) row.copy(id = 0, source = IMPORTED) else null
    }
}

// A split may move *only* locally suppressed weeks to a new slot. Keep its baseline on a
// visible sibling, never a fake empty course. Single-object 2.3.0 baselines remain readable.
private fun String.baselines(): List<Baseline> =
    if (startsWith("[")) Json.decodeFromString<List<Baseline>>(this)
    else listOf(Json.decodeFromString<Baseline>(this))

internal fun Course.original(): Course = when (source) {
    null, MANUAL, IMPORTED -> this
    else -> source.baselines().first().asCourse()
}

internal fun Course.originalParts(): List<Course> =
    if (source?.startsWith("[") == true) source.baselines().map { it.asCourse() } else listOf(original())

internal fun Course.hasValidSource(): Boolean = when (source) {
    null, IMPORTED, MANUAL -> true
    else -> runCatching {
        val parts = requireNotNull(source).baselines()
        parts.size in 1..MAX_WEEKS && parts.all { it.valid() && it.name == parts.first().name } &&
            parts.flatMap { it.asCourse().weekNumbers() }.let { it.size == it.distinct().size }
    }.getOrDefault(false)
}

internal fun Course.sourceForEdit(): String = when (source) {
    null, MANUAL -> MANUAL
    IMPORTED -> Json.encodeToString(key())
    else -> source
}

private fun Course.withOrigin(incoming: Course, hidden: List<Baseline> = emptyList()): Course {
    val origin = incoming.key()
    return copy(source = when {
        hidden.isNotEmpty() -> Json.encodeToString(listOf(origin) + hidden)
        key() == origin -> IMPORTED
        else -> Json.encodeToString(origin)
    })
}

private data class Prior(val local: Course) {
    val parts = local.originalParts()
    val origin = parts.first()
    val weeks = parts.flatMap { it.weekNumbers() }.toSet()
    val added = local.weekNumbers().toSet() - weeks
    val removed = weeks - local.weekNumbers().toSet()
    val edited = local.key() != origin.key() || parts.size > 1

    fun project(incoming: Course): Course {
        val old = origin
        val keepTime = local.startPeriod != old.startPeriod || local.endPeriod != old.endPeriod ||
            local.unscheduled != old.unscheduled
        return local.copy(
            name = if (local.name == old.name) incoming.name else local.name,
            teacher = if (local.teacher == old.teacher) incoming.teacher else local.teacher,
            room = if (local.room == old.room) incoming.room else local.room,
            dayOfWeek = if (local.dayOfWeek == old.dayOfWeek && local.unscheduled == old.unscheduled)
                incoming.dayOfWeek else local.dayOfWeek,
            startPeriod = if (keepTime) local.startPeriod else incoming.startPeriod,
            endPeriod = if (keepTime) local.endPeriod else incoming.endPeriod
        )
    }

    fun apply(incoming: Course): Course {
        val dates = (incoming.weekNumbers().toSet() - removed + added).weekText()
        // A response containing only personally suppressed weeks says nothing about the
        // time of the surviving local slot. Do not turn its old time into a personal override.
        if (dates.isEmpty()) return local
        return project(incoming).copy(weeks = dates).withOrigin(incoming)
    }
}

internal data class CourseChange(
    val previous: Course?, val incoming: Course?, val applied: Course?,
    val alsoPrevious: List<Course> = emptyList()
) {
    val legacy get() = previous != null && previous.source == null
    val adjusted get() = incoming != null && previous != null
    val protectedEdit get() = applied != null && (incoming == null || applied.key() != incoming.key() ||
        applied.source?.startsWith("[") == true)
}

internal data class MergeAmbiguity(val previous: Course, val candidates: Map<Int, Course>)

class ScheduleMerge internal constructor(
    val target: ScheduleProfile,
    val previousMonday: LocalDate,
    val before: List<Course>,
    private val unchanged: List<Course>,
    internal val changes: List<CourseChange>,
    internal val ambiguities: List<MergeAmbiguity>,
    internal val needsChoice: Boolean,
    private val missingParts: List<Course>,
    private val missingExceptions: Map<Int, List<Course>>
) {
    internal val additions = changes.count { it.previous == null }
    internal val adjustments = changes.count { it.adjusted }
    internal val removals = changes.count { it.incoming == null }
    internal val manualCount = before.count { it.source == MANUAL }
    internal val hasLegacy = before.any { it.source == null }
    internal val legacyCount = changes.count { it.legacy }
    internal val editedCount = before.count { it.source != MANUAL && Prior(it).edited }

    // Even exact legacy matches need their import source recorded for future updates.
    internal fun needsUpdate(monday: LocalDate) = changes.isNotEmpty() || hasLegacy || previousMonday != monday

    internal fun merged(acceptedLegacy: Set<Int>, keepMissing: Boolean = false): List<Course> = buildList {
        addAll(unchanged)
        for (change in changes) {
            val old = change.previous
            when {
                old != null && change.legacy && old.id !in acceptedLegacy -> {
                    add(if (keepMissing && change.incoming == null) old else old.copy(source = MANUAL))
                    change.applied?.let { add(it.copy(id = 0)) }
                }
                keepMissing && old != null && change.incoming == null && !change.legacy -> add(old)
                else -> change.applied?.let { add(it) }
            }
        }
        if (keepMissing) {
            val byId = indices.filter { get(it).id > 0 }.associateBy { get(it).id }
            for (part in missingParts) {
                val index = byId[part.id]
                if (index == null) {
                    add(part)
                    continue
                }
                val c = get(index)
                if (c.fields() == part.fields() && c.source != MANUAL && c.source?.startsWith("[") != true &&
                    c.original().fields() == part.original().fields()) {
                    val dates = (c.weekNumbers() + part.weekNumbers()).weekText()
                    val origin = c.original()
                    val originalDates = (origin.weekNumbers() + part.original().weekNumbers()).weekText()
                    set(index, c.copy(weeks = dates).withOrigin(origin.copy(weeks = originalDates)))
                } else if (c.fields() != part.fields() || !c.weekNumbers().containsAll(part.weekNumbers())) {
                    add(part.copy(id = 0))
                }
            }
            for ((id, suppressed) in missingExceptions) {
                val index = byId[id] ?: changes.firstOrNull { change ->
                    change.alsoPrevious.any { it.id == id }
                }?.applied?.id?.let { byId[it] } ?: continue
                val row = get(index)
                val origins = row.originalParts()
                val known = origins.flatMap { it.weekNumbers() }.toSet()
                val extra = suppressed.mapNotNull { c ->
                    val weeks = c.weekNumbers().toSet() - known
                    if (weeks.isEmpty()) null else c.copy(weeks = weeks.weekText())
                }
                if (extra.isNotEmpty()) set(index, row.withOrigin(origins.first(), (origins.drop(1) + extra).map { it.key() }))
            }
        }
    }

    companion object {
        fun compare(
            target: ScheduleProfile, monday: LocalDate, before: List<Course>, schedule: ParsedSchedule,
            choices: Map<Int, Int> = emptyMap()
        ): ScheduleMerge {
            require(schedule.canReplace && before.all { it.profileId == target.id })
            return Matcher(target, before, choices).compare(monday, schedule.courses)
        }
    }
}

private class Matcher(
    val target: ScheduleProfile, val before: List<Course>, val choices: Map<Int, Int>
) {
    val unchanged = mutableListOf<Course>()
    val changes = mutableListOf<CourseChange>()
    val missing = mutableListOf<Course>()
    val exceptions = mutableMapOf<Int, List<Course>>()
    val ambiguities = mutableListOf<MergeAmbiguity>()
    var needsChoice = false

    fun compare(monday: LocalDate, incoming: List<Course>): ScheduleMerge {
        val colors = before.associateTo(mutableMapOf()) { it.name to it.colorIndex }
        val rows = incoming.mapIndexed { i, c ->
            IndexedValue(i, c.copy(profileId = target.id, id = 0,
                colorIndex = colors.getOrPut(c.name) { colors.size }, source = IMPORTED))
        }.distinctBy { it.value.key() }
        val pending = rows.associateByTo(linkedMapOf()) { it.value.key() }
        val unmatched = mutableListOf<Prior>()
        // Reserve exact matches before pairing moved slots of the same subject.
        for (local in before.sortedBy { when (it.source) { MANUAL -> 2; null -> 1; else -> 0 } }) {
            if (local.source == MANUAL) {
                unchanged += local
                pending.remove(local.key())
                continue
            }
            val old = Prior(local)
            if (old.parts.all { it.key() in pending }) {
                old.parts.forEach { pending.remove(it.key()) }
                unchanged += if (local.source == null) local.copy(source = IMPORTED) else local
            } else unmatched += old
        }
        val next = pending.values.groupBy { it.value.name to it.value.unscheduled }.toMutableMap()
        for ((subject, old) in unmatched.groupBy { it.origin.name to it.origin.unscheduled }) {
            matchSubject(old, next.remove(subject).orEmpty())
        }
        next.values.forEach { list -> list.forEach { addNew(it.value) } }
        return ScheduleMerge(target, monday, before.sortedBy { it.id }, unchanged, changes, ambiguities, needsChoice, missing, exceptions)
    }

    fun addNew(c: Course) { changes += CourseChange(null, c, c) }
    fun cancel(old: Prior) {
        val kept = if (old.edited) old.local.copy(source = MANUAL) else null
        changes += CourseChange(old.local, null, kept)
    }

    // Keep partially missing weeks in their *old* slot when the caller protects a partial response.
    fun keepAbsent(old: Prior, covered: Set<Int>) {
        if (old.local.source == null) return
        val absent = old.origin.weekNumbers().toSet() - covered
        val visible = absent - old.removed
        if (visible.isNotEmpty()) {
            missing += old.local.copy(weeks = visible.weekText()).withOrigin(old.origin.copy(weeks = absent.weekText()))
        }
        // Hidden occurrences have no database row of their own. A partial response must
        // not erase the baseline that prevents them coming back on the next full import.
        val parts = if (visible.isEmpty()) old.parts else old.parts.drop(1)
        val suppressed = parts.mapNotNull { c ->
            val weeks = (c.weekNumbers().toSet() - covered).intersect(old.removed)
            if (weeks.isEmpty()) null else c.copy(weeks = weeks.weekText())
        }
        if (suppressed.isNotEmpty()) exceptions[old.local.id] = suppressed
    }

    fun adjust(old: Prior, next: Course) {
        changes += CourseChange(old.local, next, old.apply(next))
        keepAbsent(old, next.weekNumbers().toSet())
    }

    fun matchSubject(old: List<Prior>, next: List<IndexedValue<Course>>) {
        if (next.isEmpty()) { old.forEach(::cancel); return }
        val remaining = old.toMutableList()
        val pending = next.associateTo(linkedMapOf()) { it.index to it.value }
        // A room-only change on another weekly slot must not hide a split in this slot.
        // Reserve a time/teacher match only if it is unique on both sides.
        if (old.size > 1 && next.size > 1) {
            val slots = next.groupBy { it.value.key().copy(room = "") }
            val priorSlots = old.groupBy { it.origin.key().copy(room = "") }
            val matched = mutableSetOf<Prior>()
            for ((slot, prior) in priorSlots) {
                val single = prior.singleOrNull() ?: continue
                if (single.parts.size > 1) continue
                val found = slots[slot]?.singleOrNull() ?: continue
                adjust(single, found.value)
                matched += single
                pending.remove(found.index)
            }
            remaining.removeAll(matched)
        }
        val sections = next.filter { it.index in pending }.groupBy { it.value.teacher }
        for ((teacher, previous) in remaining.groupBy { it.origin.teacher }) {
            val section = sections[teacher] ?: continue
            val priorWeeks = previous.flatMapTo(hashSetOf()) { it.weeks }
            val related = section.filter { c -> c.value.weekNumbers().any { it in priorWeeks } }
            if (related.isNotEmpty() && partition(previous, related.map { it.value })) {
                remaining.removeAll(previous.toSet())
                related.forEach { pending.remove(it.index) }
            }
        }
        if (remaining.isEmpty()) { pending.values.forEach(::addNew); return }
        if (pending.isEmpty()) { remaining.forEach(::cancel); return }

        // Repeated lessons with identical names need an unambiguous match in *both*
        // directions. Neither Room row order nor a portal's response order breaks ties.
        val edges = if (pending.size > 128) emptyMap() else remaining.associateWith { prior ->
            pending.mapValues { (_, c) -> prior.origin.similarity(c) }
        }
        val top = mutableMapOf<Int, Int>()
        val ties = mutableSetOf<Int>()
        for (scores in edges.values) for ((index, score) in scores) {
            val high = top[index] ?: -1
            if (score == high) ties += index
            if (score > high) {
                top[index] = score
                ties -= index
            }
        }
        val waiting = if (edges.isEmpty()) remaining else mutableListOf<Prior>()
        for ((prior, scores) in edges) {
            val best = scores.maxOfOrNull { it.value } ?: continue
            val index = scores.entries.singleOrNull { it.value == best }?.key
            if (index != null && index !in ties && best == top[index]) {
                adjust(prior, pending.remove(index)!!)
            } else waiting += prior
        }
        val candidates = pending.toMap()
        val duplicates = waiting.mapNotNull { choices[it.local.id] }.filter { it >= 0 }
            .groupingBy { it }.eachCount()
        for (prior in waiting) {
            if (candidates.isEmpty()) { cancel(prior); continue }
            ambiguities += MergeAmbiguity(prior.local, candidates)
            val choice = choices[prior.local.id]
            when {
                choice == -1 -> cancel(prior)
                choice != null && choice in candidates && duplicates[choice] == 1 ->
                    adjust(prior, pending.remove(choice)!!)
                else -> {
                    needsChoice = true
                    // Never attach an edit to an arbitrary candidate in an undecided preview.
                    unchanged += prior.local
                }
            }
        }
        pending.values.forEach(::addNew)
    }

    // Split/merge only within a single teacher's section where each week has a
    // unique predecessor and successor. Overlapping sections use the matcher above.
    fun partition(old: List<Prior>, incoming: List<Course>): Boolean {
        if (old.size > MAX_WEEKS || incoming.size > MAX_WEEKS || old.any { it.local.source == null }) return false
        if (old.size == 1 && incoming.size == 1 && old.first().parts.size == 1) return false
        val owners = mutableMapOf<Int, Prior>()
        for (row in old) for (week in row.weeks) {
            if (owners.put(week, row) != null) return false
        }
        val covered = mutableSetOf<Int>()
        for (row in incoming) for (week in row.weekNumbers()) if (!covered.add(week)) return false
        if (old.any { prior -> prior.weeks.none { it in covered } } ||
            incoming.any { row -> row.weekNumbers().none { it in owners } }) return false

        // If only the representation changed, e.g. two local overrides of one school
        // slot, keep both local rows without advertising the same adjustment again.
        fun occurrences(rows: List<Course>) = rows.flatMap { row ->
            val key = row.fields()
            row.weekNumbers().map { it to key }
        }.toMap()
        if (occurrences(old.flatMap { it.parts }) == occurrences(incoming)) {
            unchanged += old.map { it.local }
            return true
        }

        val removed = old.flatMap { it.removed }.toSet()
        val used = mutableSetOf<Prior>()
        val hidden = mutableListOf<Baseline>()
        val results = mutableListOf<CourseChange>()
        val sorted = incoming.sortedWith(compareByDescending<Course> { item ->
            old.maxOf { it.origin.similarity(item) }
        }.thenBy { it.weekNumbers().minOrNull() })
        val additions = old.associateWith { prior ->
            sorted.filter { c -> c.weekNumbers().any { it in prior.weeks } }.maxBy { prior.origin.similarity(it) }
        }
        for (row in sorted) {
            val weeks = row.weekNumbers()
            val default = weeks.mapNotNull { owners[it] }.groupingBy { it }.eachCount()
                .maxBy { it.value }.key
            // A merged slot can retain different personal rooms for different weeks.
            val segments = weeks.groupBy { week -> (owners[week] ?: default).project(row).fields() }
            for ((_, part) in segments) {
                val from = part.map { owners[it] ?: default }.distinct()
                val prior = from.firstOrNull { it !in used }
                val base = prior ?: from.first()
                val projected = base.project(row)
                val extra = from.filter { additions[it] == row }.flatMap { it.added }.filterNot { it in covered }
                val dates = (part.filterNot { it in removed } + extra).weekText()
                val school = row.copy(weeks = part.weekText())
                if (dates.isEmpty()) {
                    hidden += school.key()
                    continue
                }
                if (prior != null) used += prior
                val applied = projected.copy(id = prior?.local?.id ?: 0, weeks = dates).withOrigin(school)
                results += CourseChange(prior?.local, school, applied)
            }
        }
        if (results.isEmpty()) return false
        if (hidden.isNotEmpty()) {
            val first = results.first()
            results[0] = first.copy(applied = first.applied!!.withOrigin(first.incoming!!, hidden))
        }
        // Several old slots may have become a single school row. Those old IDs are
        // consumed, not independent cancellations, but still belong in the review.
        val joined = old.filterNot { it in used }
        if (joined.isNotEmpty()) {
            results[0] = results.first().copy(alsoPrevious = joined.map { it.local })
        }
        changes += results
        old.forEach { keepAbsent(it, covered) }
        return true
    }
}

private fun Course.similarity(other: Course): Int {
    var score = 0
    // A known teacher is a stronger section identifier than a time slot or room.
    if (teacher == other.teacher && teacher.isNotBlank() && teacher != "未知教师") score += 32
    if (dayOfWeek == other.dayOfWeek) score += 8
    if (startPeriod == other.startPeriod && endPeriod == other.endPeriod) score += 6
    if (weekNumbers().toSet() == other.weekNumbers().toSet()) score += 5
    if (room == other.room) score += 2
    return score
}
