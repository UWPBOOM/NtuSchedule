package com.example.ntuschedule

import androidx.datastore.preferences.core.mutablePreferencesOf
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ImportDateTest {
    private val autumn = AcademicTerm(2026, 3)
    private val spring = AcademicTerm(2026, 12)
    private val august = LocalDate.of(2026, 8, 31)
    private val february = LocalDate.of(2027, 2, 22)

    @Test fun changingSemesterOrYearNeverReusesAnUnrelatedMonday() {
        assertNull(spring.importStart(august))
        assertNull(autumn.importStart(august, february))
        assertFalse(LocalDate.of(1900, 1, 1) in spring)
        assertTrue(LocalDate.of(2027, 1, 31) in autumn)
        assertFalse(LocalDate.of(2027, 2, 1) in autumn)
        assertTrue(LocalDate.of(2027, 2, 1) in spring)
        assertNull(AcademicTerm(2027, 3).importStart(august))
        assertEquals(august, autumn.importStart(february))
        assertEquals(february, spring.importStart(null, february))
        assertNull(spring.importStart(null, february.plusDays(1)))
        assertEquals(august.plusWeeks(1), autumn.importStart(august.plusWeeks(1)))
        assertEquals(august, autumn.importStart(august.plusWeeks(1), august))
        assertEquals(2027, spring.pickerMonth.year)
    }

    @Test fun profileDateIsPinnedAndDoesNotFollowGlobalDefaults() {
        val a = ScheduleProfile(name = "A", startMillis = february.pickerMillis())
        val b = ScheduleProfile(name = "B")
        val prefs = mutablePreferencesOf(Prefs.start to august.pickerMillis(), Prefs.startFor(a.id) to august.pickerMillis())
        val data = ScheduleData(listOf(a,b), emptyList(), prefs)
        assertEquals(february, data.calendar(a.id).term.start)
        assertEquals(august, data.calendar(b.id).term.start)
        assertEquals(february, data.importStart(a.id))
        assertNull(data.importStart(b.id))
        prefs[Prefs.explicitDefault] = true
        assertEquals(august, data.importStart(b.id))
    }
}
