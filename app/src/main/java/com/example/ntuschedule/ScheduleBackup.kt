package com.example.ntuschedule

import androidx.datastore.preferences.core.MutablePreferences
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val BACKUP_TYPE = "ntu-schedule"
private const val BACKUP_VERSION = 1
private val archiveJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Serializable
internal data class BackupMove(val from: String, val to: String) {
    fun asMove(): ScheduleAdjustment {
        val move = ScheduleAdjustment(LocalDate.parse(from), LocalDate.parse(to))
        require(move.fromDate != move.toDate && move.fromDate.year in 1900..2100 && move.toDate.year in 1900..2100)
        return move
    }
}

/** Explicit allowlist. No DataStore dump, WebView state, document URIs, or local identifiers. */
@Serializable
internal data class ScheduleBackup(
    val type: String,
    val version: Int,
    val name: String,
    val start: String,
    val courses: List<Course>,
    val moves: List<BackupMove>,
    val grid: GridLayout,
    val bells: BellSchedule,
    val shortNames: Map<String, String>,
    val presets: LayoutPresets,
    val agenda: AgendaStyle,
    val accent: Int,
    val palette: Int
) {
    fun encode(): String {
        val output = archiveJson.encodeToString(this)
        require(output.toByteArray().size <= 4 * 1024 * 1024)
        return output
    }

    private fun checked(): ScheduleBackup {
        require(type == BACKUP_TYPE && version == BACKUP_VERSION && name.isNotBlank() && name.length <= 80)
        require(LocalDate.parse(start).let { it.year in 1900..2100 && it == it.monday() })
        require(bells.valid && grid == GridLayout.read(grid.encode()) && agenda == agenda.checked())
        require(accent in 0..8 && palette in 0..2 && presets == LayoutPresets.read(presets.encode()))
        moves.forEach { it.asMove() }
        require(shortNames.all { (key, value) -> key.isNotBlank() && value.isNotBlank() && value.length <= 24 })
        for (c in courses) {
            require(c.hasValidSource())
            require(c.id == 0 && c.profileId.isEmpty() && c.name.isNotBlank())
            require(c.name.length <= 512 && c.teacher.length <= 1024 && c.room.length <= 1024)
            require(c.dayOfWeek in 0..7 && c.startPeriod in 0..PERIODS && c.endPeriod in c.startPeriod..PERIODS)
            require(c.dayOfWeek == 0 || c.startPeriod >= 1)
            require(c.weeks.isNotBlank() && c.weeks.split(',').all { it.trim().toIntOrNull() in 1..MAX_WEEKS })
        }
        return this
    }

    fun newProfile(name: String) =
        ScheduleProfile(name = name.trim(), startMillis = LocalDate.parse(start).pickerMillis())

    fun applyTo(prefs: MutablePreferences, id: String, includeAppearance: Boolean) {
        prefs[Prefs.movesFor(id)] = moves.map(BackupMove::asMove).toJson()
        prefs[Prefs.layoutFor(id)] = grid.encode()
        prefs[Prefs.bellsFor(id)] = bells.encode()
        prefs[Prefs.nicknamesFor(id)] = Json.encodeToString(shortNames)
        if (includeAppearance) {
            val current = ViewOptions.read(prefs[Prefs.options])
            prefs[Prefs.options] = current.copy(agenda = agenda).encode()
            prefs[Prefs.accent] = accent
            prefs[Prefs.palette] = palette
            val existing = LayoutPresets.read(prefs[Prefs.presets], prefs[Prefs.favorite])
            prefs[Prefs.presets] = LayoutPresets((existing.items + presets.items).distinctBy { it.name }).encode()
        }
        prefs[Prefs.selected] = id
    }

    companion object {
        fun from(data: ScheduleData): ScheduleBackup {
            val courses = data.calendar.courses
            val names = courses.mapTo(hashSetOf()) { it.name }
            return ScheduleBackup(
                BACKUP_TYPE, BACKUP_VERSION, data.current.name, data.calendar.term.start.toString(),
                courses.map { it.copy(id = 0, profileId = "") },
                data.moves(data.current.id).map { BackupMove(it.fromDate.toString(), it.toDate.toString()) },
                data.grid, data.bells, data.shortNames.filterKeys { it in names }, data.presets,
                data.options.agenda, data.accent, data.palette
            ).checked()
        }

        fun read(raw: String) = archiveJson.decodeFromString<ScheduleBackup>(raw.removePrefix("\uFEFF")).checked()
    }
}
