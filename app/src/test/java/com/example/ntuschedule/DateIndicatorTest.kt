package com.example.ntuschedule

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DateIndicatorTest {
    private val friday = LocalDate.of(2026, 12, 25)

    @Test fun returningToCurrentWeekNeverFlashesOrMovesOffFriday() {
        for (sign in listOf(-1, 1)) {
            var last = 0f
            for (frame in 0..100) {
                val oldWeek = frame < 50
                val date = friday.plusWeeks(if (oldWeek) sign.toLong() else 0L).minusDays(3)
                val offset = if (oldWeek) -sign * frame / 100f else sign * (100 - frame) / 100f
                val indicator = dateIndicator(date, friday, true, offset, 1f)
                assertTrue(indicator.opacity >= last)
                assertEquals(indicator.opacity, indicator.coverage(4), .0001f)
                assertEquals(0f, indicator.coverage(1), .0001f)
                last = indicator.opacity
            }
            assertEquals(1f, last, .0001f)
        }
    }

    @Test fun openingAgendaOnAnotherWeekOnlyHighlightsTheSelectedDay() {
        val wednesday = friday.minusWeeks(1).minusDays(2)
        for (frame in 0..100) {
            val progress = frame / 100f
            val indicator = dateIndicator(wednesday, friday, false, 0f, 1f - progress)
            assertEquals(0f, indicator.coverage(4), .0001f)
            assertEquals(progress, indicator.coverage(2), .0001f)
        }
    }

    @Test fun crossingSundayDoesNotSweepAcrossTheMiddleOfTheStrip() {
        val sunday = friday.plusDays(2)
        val monday = sunday.plusDays(1)
        assertEquals(0f, dateIndicator(sunday, friday, false, .5f, 0f).opacity, .001f)
        assertEquals(0f, dateIndicator(monday, friday, false, -.5f, 0f).opacity, .001f)
    }
}
