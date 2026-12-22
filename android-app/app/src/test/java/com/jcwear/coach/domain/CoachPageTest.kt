package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Coach on the sky (step 5): the hour's questions, the offline answer and your usual bedtime for the night read. */
class CoachPageTest {
    @Test fun partsOnTheRulesBoundaries() {
        assertEquals(listOf(CoachPage.Part.MORNING, CoachPage.Part.AFTERNOON, CoachPage.Part.DUSK, CoachPage.Part.NIGHT),
            listOf(11.99, 12.0, 18.0, 21.5).map(CoachPage::part))
        assertEquals(CoachPage.Part.MORNING, CoachPage.part(2.0))   // before sunrise is the morning's plan (PS1)
    }

    /** CO2: three questions before the first is asked, then the two not asked yet; PD1: an easy morning asks whether to train. */
    @Test fun chips() {
        assertEquals(listOf("Can I push hard today?", "What should I train?", "How was my deep sleep?"), CoachPage.chips(7.25, "am.ready", emptyList(), false))
        assertEquals(listOf("What should I train?", "How was my deep sleep?"), CoachPage.chips(7.25, "am.ready", listOf("Can I push hard today?"), false))
        assertEquals("Should I still train?", CoachPage.chips(7.25, "am.easy", emptyList(), false).first())
        assertEquals("Can I go for a run later?", CoachPage.chips(15.0, "pm.over", emptyList(), false).first())
        assertEquals(listOf("How should I wind down?", "When should I sleep?"), CoachPage.chips(19.75, "dusk.full", listOf("Will I recover by tomorrow?"), false))
        assertEquals(listOf("How did today go?", "Why does bedtime matter?", "What about tomorrow?"), CoachPage.chips(23.2, "night.usual", emptyList(), false))
        assertEquals(listOf(CoachPage.TRY_AGAIN), CoachPage.chips(9.0, "am.ready", listOf("x"), true))
    }

    /** UH1: the repository's fallback is said to be from this phone. */
    @Test fun offline() {
        assertTrue(CoachPage.isOffline("Coach is offline, so here are your numbers.\nHRV 57 ms"))
        assertTrue(CoachPage.isOffline("Coach is offline. Your data is safe; try again later."))
        assertFalse(CoachPage.isOffline("Yes. Your HRV is above your normal."))
        assertEquals("From this phone · nothing was sent", CoachPage.foot("Coach is offline. Your data is safe; try again later."))
        assertEquals("From your last 14 days", CoachPage.foot("Keep it easy."))
    }

    private val today = LocalDate.of(2026, 11, 23)
    private fun night(daysAgo: Int, h: Int, m: Int): DayMetrics {
        val d = today.minusDays(daysAgo.toLong())
        val start = (if (h < 12) d else d.minusDays(1)).atTime(h, m)
        return DayMetrics(date = d, readiness = 80, sleep = SleepAndReadinessEngine.StitchedSleepSession(d.toString(), start, start.plusHours(7), 400, 80, 240, 80, 20, 92, emptyList()))
    }

    /** FW1: no usual bedtime under 5 nights; then the median onset of the last 14, and Coach's night read uses it (CR1). */
    @Test fun usualBedtime() {
        val four = (3 downTo 0).map { night(it, 23, 10) }
        assertNull(TodayModels.usualOnset(four, today))
        assertEquals(4, TodayModels.bodyInputs(four).nights)
        assertEquals("Aim for seven and a half hours.", CoachRules.read(TodayModels.bodyInputs(four), 23.0).line)
        // 23:00, 23:10, 23:20, 23:30, 00:40 (after midnight counts as late, not early): median 23:20 = 680 min from noon
        val five = listOf(night(4, 23, 0), night(3, 0, 40), night(2, 23, 30), night(1, 23, 10), night(0, 23, 20))
        assertEquals(680.0, TodayModels.usualOnset(five, today)!!, 0.0)
        assertEquals("Bed by 23:20 tonight.", CoachRules.read(TodayModels.bodyInputs(five), 23.0).line)
        // only the last 14 nights count; an even count takes the middle two
        val many = (19 downTo 6).map { night(it, 22, 0) } + (5 downTo 0).map { night(it, 23, 0) }
        assertEquals(600.0, TodayModels.usualOnset(many, today)!!, 0.0)   // last 14: 8 at 22:00, 6 at 23:00
    }
}
