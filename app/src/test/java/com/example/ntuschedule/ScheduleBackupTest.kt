package com.example.ntuschedule

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ScheduleBackupTest {
    private val first = LocalDate.of(2026, 8, 31)
    private val profile = ScheduleProfile(id = "temporary-profile", name = "测试课表")
    private val course = Course(22, profile.id, "高等数学", "测试教师", "A座 201", 1, 1, 2, "1,3,5", 6)
    private fun archive(): ScheduleBackup {
        val src = mutablePreferencesOf(
            Prefs.startFor(profile.id) to first.pickerMillis(),
            Prefs.layoutFor(profile.id) to GridLayout.clear.encode(),
            Prefs.movesFor(profile.id) to listOf(ScheduleAdjustment(first, first.plusDays(2))).toJson(),
            Prefs.bellsFor(profile.id) to BellSchedule(ClockMode.SUMMER).encode(),
            Prefs.presets to LayoutPresets().keep("大字", GridLayout.clear).keep("自习", GridLayout.compact).encode(),
            Prefs.options to ViewOptions(agenda = AgendaStyle.spacious, keepAwake = true).encode(),
            Prefs.wallpaper to "content://private/should-not-leave",
            stringPreferencesKey("school_login_encrypted_v1") to "private_login",
            stringPreferencesKey("user_password") to "private_password"
        )
        src.setShortName(profile.id, course.name, "高数")
        return ScheduleBackup.from(ScheduleData(listOf(profile), listOf(course), src))
    }

    @Test fun includesOnlyAllowedFieldsAndNeverExportsLocalIdentifiers() {
        val text = archive().encode()
        listOf("content://", "private_login", "private_password", "school_login", "keepAwake", profile.id).forEach {
            assertFalse(text.contains(it))
        }
        val saved = ScheduleBackup.read(text)
        assertEquals(0, saved.courses.single().id)
        assertEquals("", saved.courses.single().profileId)
        assertEquals(6, saved.courses.single().colorIndex)
        val prefs = mutablePreferencesOf(Prefs.layout to GridLayout.outline.encode())
        val new = ScheduleProfile(name = "副本")
        saved.applyTo(prefs, new.id, false)
        val data = ScheduleData(listOf(profile, new), saved.courses.map { it.copy(profileId = new.id) }, prefs)
        assertEquals(new, data.current)
        assertEquals(GridLayout.clear, data.grid)
        assertEquals(GridLayout.outline, data.layout)
        assertEquals(ClockMode.SUMMER, data.bells.mode)
        assertTrue(data.calendar[first].isEmpty())
        assertEquals("高数", data.gridTitle(data.calendar[first.plusDays(2)].single()))
        assertEquals(AgendaStyle(), data.options.agenda)
        assertTrue(data.presets.items.isEmpty())
    }

    @Test fun optionalAppearanceNeverChangesOtherOptionsOrSameNamedPresets() {
        val prefs = mutablePreferencesOf(
            Prefs.options to ViewOptions(haptic = false, reduceMotion = true).encode(),
            Prefs.presets to LayoutPresets().keep("大字", GridLayout.outline).encode()
        )
        archive().applyTo(prefs, "copy", true)
        val display = ViewOptions.read(prefs[Prefs.options])
        assertEquals(AgendaStyle.spacious, display.agenda)
        assertFalse(display.keepAwake)
        assertFalse(display.haptic)
        assertTrue(display.reduceMotion)
        val presets = LayoutPresets.read(prefs[Prefs.presets])
        assertEquals(2, presets.items.size)
        assertEquals(GridLayout.outline, presets.items.single { it.name == "大字" }.style)
    }

    @Test fun refusesBadDatePeriodVersionOrIdentifiers() {
        val save = archive()
        val item = save.courses.single()
        listOf(save.copy(version = 999), save.copy(start = "2026-09-01"),
            save.copy(courses = listOf(item.copy(startPeriod = -1))),
            save.copy(courses = listOf(item.copy(profileId = "existing"))),
            save.copy(grid = GridLayout(width = 10000)),
            save.copy(bells = BellSchedule(ClockMode.CUSTOM)))
            .forEach { assertTrue(runCatching { ScheduleBackup.read(it.encode()) }.isFailure) }
        assertTrue(runCatching { ScheduleBackup.read("""{"kbList":[]}""") }.isFailure)
    }
}
