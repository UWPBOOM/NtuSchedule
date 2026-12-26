package com.example.ntuschedule

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val Context.dataStore by preferencesDataStore(name = "settings")

object Prefs {
    internal fun examTerm(term: AcademicTerm) = stringPreferencesKey("campus_exams_${term.year}_${term.semester}")
    val start = longPreferencesKey("start_date_millis")
    val palette = intPreferencesKey("theme_index")
    val wallpaper = stringPreferencesKey("wallpaper_uri")
    val accent = intPreferencesKey("global_color_index")
    val selected = stringPreferencesKey("selected_profile")
    val weekly = booleanPreferencesKey("week_view")
    val layout = stringPreferencesKey("grid_layout")
    val favorite = stringPreferencesKey("favorite_layout")
    val presets = stringPreferencesKey("layout_presets")
    val options = stringPreferencesKey("view_options")
    val updateSource = stringPreferencesKey("update_source")
    fun nicknamesFor(id: String) = stringPreferencesKey("${id}_short_names")
    fun bellsFor(id: String) = stringPreferencesKey("${id}_bells")
    fun layoutFor(id: String) = stringPreferencesKey("${id}_grid_layout")
    fun startFor(id: String) = longPreferencesKey("${id}_start_date_millis")
    fun movesFor(id: String) = stringPreferencesKey("${id}_schedule_adjustments")
}

/** Import the last preview's local snapshot, without modifying courses or overwriting a newer term. */
internal fun MutablePreferences.migrateExamCache() {
    for ((key, value) in asMap().toMap()) {
        if (!key.name.endsWith("_exam_schedule") || value !is String) continue
        val old = ExamList.read(value) ?: continue
        val target = Prefs.examTerm(old.term)
        val saved = ExamList.read(this[target])
        if (saved == null || old.updated > saved.updated) this[target] = value
        remove(stringPreferencesKey(key.name))
    }
}

internal fun MutablePreferences.clearExamCache() {
    for (key in asMap().keys.toList()) {
        if (key.name.startsWith("campus_exams_") || key.name.endsWith("_exam_schedule"))
            remove(stringPreferencesKey(key.name))
    }
}

fun List<ScheduleAdjustment>.toJson(): String = JSONArray().also { array ->
    forEach { move ->
        array.put(JSONObject().put("fromDate", move.fromDate.toString()).put("toDate", move.toDate.toString()))
    }
}.toString()

fun readMoves(raw: String?): List<ScheduleAdjustment> {
    val array = runCatching { JSONArray(raw ?: "[]") }.getOrNull() ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        val obj = array.optJSONObject(i) ?: return@mapNotNull null
        runCatching {
            ScheduleAdjustment(LocalDate.parse(obj.getString("fromDate")), LocalDate.parse(obj.getString("toDate")))
        }.getOrNull()
    }
}

internal fun Preferences.shortNames(id: String): Map<String, String> {
    val raw = this[Prefs.nicknamesFor(id)] ?: return emptyMap()
    return runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
}

internal fun MutablePreferences.setShortName(id: String, name: String, label: String) {
    val labels = shortNames(id).toMutableMap()
    val text = label.trim()
    if (text.isBlank() || text == name) labels.remove(name) else labels[name] = text
    if (labels.isEmpty()) remove(Prefs.nicknamesFor(id))
    else this[Prefs.nicknamesFor(id)] = Json.encodeToString(labels)
}

class ScheduleData(
    val profiles: List<ScheduleProfile>,
    val all: List<Course>,
    private val prefs: Preferences
) {
    val current = profiles.find { it.id == prefs[Prefs.selected] } ?: profiles.first()
    internal fun exams(term: AcademicTerm) = ExamList.read(prefs[Prefs.examTerm(term)])?.takeIf { it.term == term }
    val accent = prefs[Prefs.accent] ?: 0
    val palette = prefs[Prefs.palette] ?: 2
    val wallpaper = prefs[Prefs.wallpaper].orEmpty()
    val options = ViewOptions.read(prefs[Prefs.options])
    internal val updateSource = UpdateSource.fromHost(prefs[Prefs.updateSource])
    val weekly = when (options.startView) {
        1 -> false
        2 -> true
        else -> prefs[Prefs.weekly] ?: false
    }
    fun bellsFor(id: String) = BellSchedule.read(prefs[Prefs.bellsFor(id)])
    val bells = bellsFor(current.id)
    val shortNames = prefs.shortNames(current.id)
    fun gridTitle(course: Course) = shortNames[course.name] ?: course.title
    fun previewAgenda(style: AgendaStyle): ScheduleData {
        val draft = prefs.toMutablePreferences()
        draft[Prefs.options] = options.copy(agenda = style).encode()
        return ScheduleData(profiles, all, draft)
    }
    fun preview(id: String, style: GridLayout): ScheduleData {
        val draft = prefs.toMutablePreferences()
        draft[Prefs.selected] = id
        draft[Prefs.layoutFor(id)] = style.encode()
        return ScheduleData(profiles, all, draft)
    }
    val layout = GridLayout.read(prefs[Prefs.layout])
    val presets by lazy { LayoutPresets.read(prefs[Prefs.presets], prefs[Prefs.favorite]) }
    fun layoutFor(id: String) = prefs[Prefs.layoutFor(id)]?.let { GridLayout.read(it) }
    val grid = layoutFor(current.id) ?: layout
    val defaultStart = prefs[Prefs.start]?.takeIf { it > 0 }?.pickerDate()?.monday()
        ?: LocalDate.now().let { AcademicTerm.at(it).knownMonday ?: it.monday() }
    fun customStart(id: String) = prefs[Prefs.startFor(id)]?.takeIf { it > 0 }?.pickerDate()?.monday()
    fun moves(id: String) = readMoves(prefs[Prefs.movesFor(id)])
    fun calendar(id: String) = ScheduleCalendar(customStart(id) ?: defaultStart, all.filter { it.profileId == id }, moves(id))
    val calendar by lazy { calendar(current.id) }
}
