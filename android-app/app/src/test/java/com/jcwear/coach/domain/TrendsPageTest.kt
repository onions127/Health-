package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Trends on the sky (step 5; tr2, BD1, BD2): the count, the words and good / bad per metric, from the app's data. */
class TrendsPageTest {
    private val today = LocalDate.of(2026, 11, 23)
    /** [n] days ending today with steady numbers (a little spread so the normals are the floors); [last] edits today. */
    private fun days(n: Int = 40, last: (DayMetrics) -> DayMetrics = { it }) = (0 until n).map { i ->
        val w = if (i % 2 == 0) 1.0 else -1.0
        DayMetrics(date = today.minusDays((n - 1 - i).toLong()), hrvMs = 60.0 + w, rhrBpm = 54.0,
            readiness = 80, steps = 9000, spo2Pct = 97.0, skinTempDeltaC = 0.0).slept(450 + (w * 5).toInt()).strained(50)
    }.let { it.dropLast(1) + last(it.last()) }

    /** A night of [min] minutes asleep ending on [d]. */
    private fun sl(d: LocalDate, min: Int) = d.minusDays(1).atTime(23, 0).let { st ->
        SleepAndReadinessEngine.StitchedSleepSession(d.toString(), st, st.plusMinutes(min + 20L), min, 90, min - 190, 100, 20, 92, emptyList()) }
    private fun DayMetrics.slept(min: Int) = copy(sleep = sl(date, min))
    /** Strain on the 0–100 scale the page shows (the band's 0–21 × 100 / 21). */
    private fun DayMetrics.strained(s100: Int) = copy(strain = s100 * 21.0 / 100.0)

    private fun row(p: TrendsPage.Page, id: String) = p.rows.first { it.id == id }

    @Test fun allWithin() {
        val p = TrendsPage.page(days(), 21.5)
        assertEquals(TrendsPage.Hero("8", "of 8", "within your normal", "Everything is where it usually is"), p.hero)
        assertEquals(listOf("HRV", "Resting HR", "Sleep", "Readiness", "Steps", "Strain", "Blood oxygen", "Skin temp"), p.rows.map { it.label })
        assertTrue(p.rows.all { it.dir == 0 && it.tone == null && it.word.isEmpty() && it.series.size == 30 })
    }

    /** TR2: good = HRV up, resting HR down, more sleep; the hero names them. */
    @Test fun goodChanges() {
        val p = TrendsPage.page(days { it.copy(hrvMs = 72.0, rhrBpm = 49.0).slept(520) }, 21.5)
        assertEquals("5", p.hero.number)
        assertEquals("HRV, Resting HR and Sleep are better than usual", p.hero.detail)
        assertEquals(TrendsPage.Tone.GOOD, row(p, "hrv").tone); assertEquals("Above normal", row(p, "hrv").word)
        assertEquals(-1, row(p, "rhr").dir); assertEquals(TrendsPage.Tone.GOOD, row(p, "rhr").tone); assertEquals("Below normal", row(p, "rhr").word)
        assertEquals("72 ms", row(p, "hrv").text)
    }

    /** More than three bad: a count; strain stays neither; skin temp below normal and blood oxygen above are neither. */
    @Test fun badChangesAndNeither() {
        val p = TrendsPage.page(days { it.copy(hrvMs = 45.0, rhrBpm = 58.0, readiness = 50).slept(300).strained(90) }, 21.5)
        assertEquals("4 numbers need a look today", p.hero.detail)
        assertEquals(TrendsPage.Tone.FLAT, row(p, "strain").tone)
        val cold = TrendsPage.page(days { it.copy(skinTempDeltaC = -0.8, spo2Pct = 100.0) }, 21.5)
        assertEquals(TrendsPage.Tone.FLAT, row(cold, "skinTemp").tone); assertEquals("Below normal", row(cold, "skinTemp").word)
        assertEquals(TrendsPage.Tone.FLAT, row(cold, "spo2").tone)
        assertEquals("Blood oxygen is higher than usual. Skin temp is lower than usual", cold.hero.detail)
        val warm = TrendsPage.page(days { it.copy(skinTempDeltaC = 0.4) }, 21.5)
        assertEquals(TrendsPage.Tone.BAD, row(warm, "skinTemp").tone); assertEquals("Skin temp needs a look", warm.hero.detail)
    }

    /** Steps against the usual pace for the hour: 1.15 × ahead, under 0.85 × behind; "so far" before 21:00; projected in the line. */
    @Test fun stepsPace() {
        // 15:10: the usual day is 8.17/14 done, so 9000 × 0.583 = 5250 is the pace
        val ahead = row(TrendsPage.page(days { it.copy(steps = 6400) }, 15 + 10 / 60.0), "steps")
        assertEquals(1, ahead.dir); assertEquals("Ahead of your pace", ahead.word); assertEquals("6,400 so far", ahead.text)
        // the user (TS1): ahead or above is drawn exactly like behind, in green (same bar, arrow, word and ring)
        assertEquals(TrendsPage.Tone.GOOD, ahead.tone)
        assertEquals(TrendsPage.Tone.BAD, row(TrendsPage.page(days { it.copy(steps = 4000) }, 15 + 10 / 60.0), "steps").tone)
        // the line ends on the day as it would go on as usual: done + the rest of your usual day (the straight line here: no hourly steps)
        assertEquals(6400 + 9000 - 9000 * (15 + 10 / 60.0 - 7) / 14, ahead.series.last()!!, 1e-6)
        assertEquals("Behind your pace", row(TrendsPage.page(days { it.copy(steps = 4000) }, 15 + 10 / 60.0), "steps").word)
        assertEquals(0, row(TrendsPage.page(days { it.copy(steps = 5300) }, 15 + 10 / 60.0), "steps").dir)
        val evening = row(TrendsPage.page(days { it.copy(steps = 12000) }, 22.0), "steps")
        assertEquals("Above your usual", evening.word); assertEquals("12,000", evening.text); assertEquals(TrendsPage.Tone.GOOD, evening.tone)
    }

    /** BD1 / BD2: the pattern is named instead of a count. */
    @Test fun bodyPatterns() {
        assertEquals(TrendsPage.ILL, TrendsPage.page(days { it.copy(skinTempDeltaC = 0.8, rhrBpm = 60.0) }, 15.0).hero.detail)
        assertEquals(TrendsPage.HAZE, TrendsPage.page(days { it.copy(skinTempDeltaC = 0.4, rhrBpm = 57.0) }, 15.0).hero.detail)
    }

    /** HRV is the score's: the morning check when done, as Today's tile. */
    @Test fun hrvFromTheCheck() {
        val check = MorningCheck(rmssdMs = 75.0, measuredAtMs = 0L, source = MorningCheck.SOURCE_HRV)
        assertEquals("75 ms", row(TrendsPage.page(days { it.copy(morningCheck = check) }, 9.0), "hrv").text)
    }

    /** FW1: no normal yet says the day; numbers without a normal are not counted and say when it comes. */
    @Test fun firstWeek() {
        val p = TrendsPage.page(days(4), 15.0)
        assertEquals(TrendsPage.Hero("Day 4", null, "Learning your normal", "Each number gets its normal after 7 days"), p.hero)
        assertEquals("Learning · 3 of 7 days", row(p, "hrv").learning)
        assertNull(row(p, "hrv").band)
        val partial = TrendsPage.page(days(10) { it.copy(spo2Pct = null) }, 21.5)
        assertEquals("of 7", partial.hero.of)
        assertEquals("—", row(partial, "spo2").text)
    }

    @Test fun spoken() {
        val p = TrendsPage.page(days { it.copy(hrvMs = 72.0) }, 21.5)
        assertEquals("HRV, 72 ms, above normal, good for you", TrendsPage.spoken(row(p, "hrv")))
        assertEquals("Resting HR, 54 bpm, within your normal", TrendsPage.spoken(row(p, "rhr")))
    }
}
