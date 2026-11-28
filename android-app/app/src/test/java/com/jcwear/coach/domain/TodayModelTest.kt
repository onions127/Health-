package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Today on the sky (step 5): the words and numbers the boards showed, from the app's own data. */
class TodayModelTest {
    private val today = LocalDate.of(2026, 11, 23)
    /** [n] days ending today, each with HRV, resting HR and steps; readiness from [readyFrom] days in. */
    private fun days(n: Int, readyFrom: Int = 3, ready: (Int) -> Int? = { 80 }, last: (DayMetrics) -> DayMetrics = { it }) =
        (0 until n).map { i ->
            DayMetrics(date = today.minusDays((n - 1 - i).toLong()), hrvMs = 58.0, rhrBpm = 52.0, steps = 8000, skinTempDeltaC = 0.0,
                readiness = if (i >= readyFrom) ready(i) else null, daily = 70)
        }.let { it.dropLast(1) + last(it.last()) }

    @Test fun words() {
        assertEquals(listOf("Ready", "Steady", "Take it easy", "Rest"), listOf(80, 65, 50, 49).map(TodayModels::word))
        assertEquals("2 above your normal 81", TodayModels.vsNormal(83, 81))
        assertEquals("9 below your normal 81", TodayModels.vsNormal(72, 81))
        assertEquals("at your normal 81", TodayModels.vsNormal(81, 81))
    }

    @Test fun heroAgainstTheNormal() {
        val m = TodayModels.today(days(40, ready = { 81 }, last = { it.copy(readiness = 90) }), 9.0, null, null)
        assertEquals(TodayModel.Hero("90", "Ready", "Readiness · 9 above your normal 81"), m.hero)
        assertEquals("Morning check not done", m.headerLine)
        assertEquals(TodayModel.LipKind.CHECK, m.lip?.kind)
        assertEquals(listOf("Tue", "Wed", "Thu", "Fri", "Sat", "Sun", "Today"), m.week.map { it.first })
        assertEquals("90", m.week.last().second)
    }

    /** FW1 A: no readiness yet says the day; readiness before its normal says when the normal comes. */
    @Test fun firstWeek() {
        val d1 = TodayModels.today(days(1), 9.0, null, null)
        assertEquals(TodayModel.Hero("Day 1", "Getting to know you", "Readiness from day 4 · after 3 nights"), d1.hero)
        assertEquals("Day 1 with your band", d1.headerLine)
        assertEquals(List(6) { "—" } + "—", d1.week.map { it.second })
        val d5 = TodayModels.today(days(5), 9.0, null, null)
        assertEquals("Readiness · your normal from day 11", d5.hero.detail)
        assertEquals("learning your day", d5.steps.sub)
    }

    /** One card on the lip: a failed sync first, then likely illness, then the morning check (mornings only). */
    @Test fun lipCard() {
        val ill = days(40) { it.copy(skinTempDeltaC = 0.8, rhrBpm = 58.0) }
        assertEquals(TodayModel.LipKind.SYNC, TodayModels.today(ill, 9.0, null, "Band not found")?.lip?.kind)
        val m = TodayModels.today(ill, 9.0, null, null)
        assertEquals(TodayModel.Lip(TodayModel.LipKind.ILLNESS, "Your body may be fighting something", "Skin +0.8 °C · resting HR 6 above usual", "Why"), m.lip)
        assertNull(TodayModels.today(days(40), 15.0, null, null).lip)
        val check = MorningCheck(64.0, today.atTime(7, 10).toInstant(ZoneOffset.UTC).toEpochMilli(), MorningCheck.SOURCE_HRV)
        val done = TodayModels.today(days(40) { it.copy(morningCheck = check) }, 9.0, check, null, ZoneOffset.UTC)
        assertNull(done.lip)
        assertEquals("Morning check 07:10 · HRV 64 ms", done.headerLine)
        assertEquals(TodayModel.Tile("HRV", "64 ms", "above normal", tone = 1), done.hrv)   // normal 58 (55-61): above it, green
    }

    /** HRV against your normal: green above it, red below it, no colour inside it (the word always there). */
    @Test fun hrvTone() {
        val check = { ms: Double -> MorningCheck(ms, today.atTime(7, 10).toInstant(ZoneOffset.UTC).toEpochMilli(), MorningCheck.SOURCE_HRV) }
        val at = { ms: Double -> TodayModels.today(days(40) { it.copy(morningCheck = check(ms)) }, 9.0, check(ms), null, ZoneOffset.UTC).hrv }
        assertEquals(TodayModel.Tile("HRV", "60 ms", "morning check", tone = 0), at(60.0))
        assertEquals(TodayModel.Tile("HRV", "50 ms", "below normal", tone = -1), at(50.0))
        assertEquals(TodayModel.Tile("HRV", "66 ms", "above normal", tone = 1), at(66.0))
        assertEquals(TodayModel.Tile("HRV", "58 ms", "overnight", tone = 0), TodayModels.today(days(40), 9.0, null, null).hrv)
    }

    @Test fun stepsPace() {
        // usual 8,000 a day; at 14:00 half the usual day has passed
        assertEquals("on pace", TodayModels.today(days(40) { it.copy(steps = 4000) }, 14.0, null, null).steps.sub)
        assertEquals("ahead of pace", TodayModels.today(days(40) { it.copy(steps = 6000) }, 14.0, null, null).steps.sub)
        assertEquals("behind pace", TodayModels.today(days(40) { it.copy(steps = 2000) }, 14.0, null, null).steps.sub)
        assertEquals("4,000", TodayModels.today(days(40) { it.copy(steps = 4000) }, 14.0, null, null).steps.value)
    }
}
