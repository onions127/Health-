package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** The Calendar (md1, BD1, BD4): each day's sky from its body, the month grid, and a past day's words. */
class CalendarPageTest {
    private val today = LocalDate.of(2026, 11, 12)
    private fun days(last: (DayMetrics) -> DayMetrics = { it }) = (0 until 40).map { i ->
        DayMetrics(date = today.minusDays((39 - i).toLong()), rhrBpm = 54.0, skinTempDeltaC = 0.0, readiness = 80, hrvMs = 60.0, steps = 8000)
    }.let { it.dropLast(1) + last(it.last()) }

    @Test fun skyFromReadiness() {
        assertEquals(listOf(CalendarPage.Sky.SUN, CalendarPage.Sky.PARTLY, CalendarPage.Sky.CLOUD, CalendarPage.Sky.GREY), listOf(80, 65, 50, 49).map(CalendarPage::sky))
        assertEquals(CalendarPage.Glyph(CalendarPage.Sky.SUN), CalendarPage.glyph(days(), today))
        assertNull(CalendarPage.glyph(days { it.copy(readiness = null) }, today))
    }

    /** BD1, BD4: haze at +0.3 °C and +3 bpm, rain at +0.5 and +5, a bolt when readiness is also under 35. */
    @Test fun weatherFromTheBody() {
        assertEquals(CalendarPage.Wx.HAZE, CalendarPage.glyph(days { it.copy(skinTempDeltaC = 0.4, rhrBpm = 57.0, readiness = 67) }, today)!!.wx)
        assertEquals(CalendarPage.Glyph(CalendarPage.Sky.GREY, CalendarPage.Wx.RAIN), CalendarPage.glyph(days { it.copy(skinTempDeltaC = 0.8, rhrBpm = 60.0, readiness = 49) }, today))
        assertEquals(CalendarPage.Wx.STORM, CalendarPage.glyph(days { it.copy(skinTempDeltaC = 1.1, rhrBpm = 64.0, readiness = 34) }, today)!!.wx)
    }

    /** Monday first: 1 Oct 2026 is a Thursday (3 blank), 1 Nov a Sunday (6). */
    @Test fun month() {
        assertEquals(CalendarPage.Month(YearMonth.of(2026, 10), 3, 31, "October 2026"), CalendarPage.month(YearMonth.of(2026, 10)))
        assertEquals(6, CalendarPage.month(YearMonth.of(2026, 11)).lead)
    }

    /** BD4: a past day in Today's layout, in the past tense; no check or sync card; full-day steps. */
    @Test fun aPastDay() {
        val d = days { it.copy(skinTempDeltaC = 0.8, rhrBpm = 60.0, readiness = 49) }
        val m = TodayModels.today(d, 15.0, null, "Band not found", lookingBackFrom = today.plusDays(37))
        assertEquals("Looking back · 37 days ago", m.headerLine)
        assertEquals("Skin temp and resting HR were up", m.lip!!.title)
        assertEquals("full day", m.steps.sub)
        assertNull(TodayModels.today(days(), 9.0, null, null, lookingBackFrom = today.plusDays(1)).lip)
        assertEquals("Looking back · yesterday", TodayModels.today(days(), 9.0, null, null, lookingBackFrom = today.plusDays(1)).headerLine)
        // a day long after the first week without a readiness says so, not "Getting to know you"
        assertEquals(TodayModel.Hero("—", "No readiness", "The band had no HRV or resting HR that night"),
            TodayModels.today(days { it.copy(readiness = null) }, 15.0, null, null, lookingBackFrom = today.plusDays(8)).hero)
    }
}
