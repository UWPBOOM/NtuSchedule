package com.example.ntuschedule

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val preferencesJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Serializable
data class GridLayout(
    val align: Int = 4,
    val autoHeight: Boolean = true,
    val height: Int = 58,
    val width: Int = 94,
    val spacing: Int = 4,
    val radius: Int = 12,
    val padding: Int = 3,
    val opacity: Int = 100,
    val cardStyle: Int = 0,
    val bold: Boolean = true,
    val autoFont: Boolean = true,
    val font: Int = 12,
    val detailFont: Int = 10,
    val titleLines: Int = 4,
    val room: Boolean = true,
    val roomFormat: Int = 0,
    val teacherFirst: Boolean = false,
    val textSpacing: Int = 3,
    val teacher: Boolean = false,
    val period: Boolean = false,
    val weeks: Boolean = false,
    val dots: Boolean = false,
    val weekdays: Int = 0,
    val trimEvening: Boolean = false,
    val rail: Int = 0,
    val lines: Int = 1,
    val highlight: Boolean = true,
    val showNow: Boolean = true,
    val breakSize: Int = 8,
    val showDates: Boolean = true
) {
    val railWidth get() = when (rail) { 2 -> 28; 3 -> 6; else -> 43 }
    fun encode() = preferencesJson.encodeToString(this)
    fun days(calendar: ScheduleCalendar, monday: LocalDate, today: LocalDate): Int {
        if (weekdays == 0) return 7
        val lastDay = if (weekdays == 1) 5 else 6
        return (7 downTo lastDay + 1).firstOrNull { n ->
            val date = monday.plusDays(n - 1L)
            date == today || calendar[date].isNotEmpty()
        } ?: lastDay
    }
    fun periods(calendar: ScheduleCalendar, monday: LocalDate): Int {
        if (!trimEvening) return PERIODS
        val last = (0L..6L).maxOf { d -> calendar[monday.plusDays(d)].maxOfOrNull { it.endPeriod } ?: 0 }
        return last.coerceIn(9, PERIODS)
    }

    companion object {
        val compact = GridLayout(align = 0, autoHeight = false, height = 45, width = 96, spacing = 2,
            radius = 6, padding = 3, autoFont = false, font = 10, detailFont = 9, rail = 1, breakSize = 4)
        val clear = GridLayout(align = 3, autoHeight = false, height = 76, width = 92, spacing = 6,
            radius = 16, cardStyle = 1, autoFont = false, font = 14, detailFont = 11, teacher = true,
            weekdays = 1, trimEvening = true, lines = 0, breakSize = 12)
        val outline = GridLayout(align = 1, autoHeight = false, height = 64, radius = 9, cardStyle = 2,
            padding = 5, spacing = 5, lines = 2, period = true, rail = 2, bold = false, dots = true)

        fun read(raw: String?): GridLayout {
            if (raw == null) return GridLayout()
            val style = runCatching { preferencesJson.decodeFromString<GridLayout>(raw) }.getOrNull() ?: return GridLayout()
            return with(style) {
                copy(align = align.coerceIn(0, 8), height = height.coerceIn(38, 110), width = width.coerceIn(70, 100),
                    spacing = spacing.coerceIn(0, 12), radius = radius.coerceIn(0, 26), padding = padding.coerceIn(0, 12),
                    opacity = opacity.coerceIn(30, 100), cardStyle = cardStyle.coerceIn(0, 2),
                    font = font.coerceIn(9, 18), detailFont = detailFont.coerceIn(8, 16), titleLines = titleLines.coerceIn(1, 8),
                    roomFormat = roomFormat.coerceIn(0, 2), textSpacing = textSpacing.coerceIn(0, 10),
                    weekdays = weekdays.coerceIn(0, 2), rail = rail.coerceIn(0, 3), lines = lines.coerceIn(0, 2),
                    breakSize = breakSize.coerceIn(0, 26))
            }
        }
    }
}

private val roomSuffix = Regex("""^(.+?)(?:\s+|(?<=[楼馆区栋室]))([a-zA-Z]?\d{2,5}(?:[-–]\d{1,4})?[a-zA-Z]?)室?$""")

/** A short room label is purely presentational. If unsure, retain the original text. */
internal fun GridLayout.roomLabel(value: String, narrow: Boolean) = formatRoom(value, roomFormat, narrow)

internal fun formatRoom(value: String, roomFormat: Int, narrow: Boolean = false): String {
    val name = value.trim()
    if (roomFormat == 1 || name.any { it in "/、，,；;" }) return name
    val match = roomSuffix.matchEntire(name) ?: return name
    val (building, number) = match.destructured
    return when {
        roomFormat == 2 -> number
        narrow -> "$building\n$number"
        else -> name
    }
}

@Serializable
data class LayoutPreset(val name: String, val style: GridLayout)

@Serializable
data class LayoutPresets(val items: List<LayoutPreset> = emptyList()) {
    fun encode() = preferencesJson.encodeToString(this)
    fun keep(name: String, style: GridLayout): LayoutPresets {
        val title = name.trim()
        require(title.isNotEmpty() && title.length <= 18)
        return LayoutPresets(listOf(LayoutPreset(title, style)) + items.filterNot { it.name == title })
    }
    fun drop(name: String) = LayoutPresets(items.filterNot { it.name == name })

    companion object {
        fun read(raw: String?, legacy: String? = null): LayoutPresets {
            val saved = raw?.let { runCatching { preferencesJson.decodeFromString<LayoutPresets>(it) }.getOrNull() }
            if (saved == null) return if (legacy != null) LayoutPresets().keep("我的预设", GridLayout.read(legacy))
                else LayoutPresets()
            return LayoutPresets(saved.items.filter { it.name.isNotBlank() && it.name.length <= 18 }
                .distinctBy { it.name }.map { it.copy(style = GridLayout.read(it.style.encode())) })
        }
    }
}

@Serializable
data class AgendaStyle(
    val alignment: Int = 0,
    val height: Int = 82,
    val gap: Int = 9,
    val radius: Int = 24,
    val titleSize: Int = 17,
    val timeAxis: Int = 0,
    val bold: Boolean = true,
    val showWeeks: Boolean = false,
    val markAtStart: Boolean = false,
    val separateFields: Boolean = false,
    val vertical: Int = 1,
    val detailSize: Int = 14,
    val textSpacing: Int = 6,
    val cardStyle: Int = 0,
    val opacity: Int = 100,
    val teacherFirst: Boolean = false,
    val roomNumber: Boolean = false,
    val shortTitle: Boolean = false
) {
    val position get() = vertical * 3 + alignment
    fun aligned(position: Int) = copy(alignment = position % 3, vertical = position / 3)
    fun checked() = copy(alignment = alignment.coerceIn(0, 2), height = height.coerceIn(54, 128),
        gap = gap.coerceIn(0, 22), radius = radius.coerceIn(0, 40), titleSize = titleSize.coerceIn(13, 24),
        timeAxis = timeAxis.coerceIn(0, 2), vertical = vertical.coerceIn(0, 2),
        detailSize = detailSize.coerceIn(10, 20), textSpacing = textSpacing.coerceIn(0, 14),
        cardStyle = cardStyle.coerceIn(0, 2), opacity = opacity.coerceIn(30, 100))

    companion object {
        val compact = AgendaStyle(height = 57, gap = 5, radius = 12, titleSize = 15, bold = false,
            detailSize = 12, textSpacing = 2)
        val spacious = AgendaStyle(height = 110, gap = 14, radius = 32, titleSize = 21, markAtStart = true,
            detailSize = 15, textSpacing = 8, cardStyle = 1)
    }
}

@Serializable
data class ViewOptions(
    val startView: Int = 0,
    val night: Int = 0,
    val wallpaperOpacity: Int = 28,
    val showFocus: Boolean = true,
    val showMarks: Boolean = true,
    val showDots: Boolean = true,
    val showRoom: Boolean = true,
    val showTeacher: Boolean = true,
    val showPeriod: Boolean = false,
    val hideFinished: Boolean = false,
    val keepAwake: Boolean = false,
    val reduceMotion: Boolean = false,
    val haptic: Boolean = true,
    val agenda: AgendaStyle = AgendaStyle()
) {
    fun encode() = preferencesJson.encodeToString(this)
    companion object {
        fun read(raw: String?): ViewOptions {
            val options = runCatching { preferencesJson.decodeFromString<ViewOptions>(raw.orEmpty()) }
                .getOrNull() ?: return ViewOptions()
            return options.copy(startView = options.startView.coerceIn(0, 2), night = options.night.coerceIn(0, 2),
                wallpaperOpacity = options.wallpaperOpacity.coerceIn(0, 75), agenda = options.agenda.checked())
        }
    }
}
