package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Sleep on the sky (step 5; S1–S4): the night's words, the stages against your normal, and the 30 nights' charts. */
class SleepPageTest {
    private val today = LocalDate.of(2026, 11, 28)
    /** A night ending on [daysAgo] days before today, asleep at [h]:[m] for [min] minutes; deep/REM/light from [deep]. */
    private fun night(daysAgo: Int, h: Int = 23, m: Int = 10, min: Int = 440, deep: Int = 90, score: Int? = 82): DayMetrics {
        val d = today.minusDays(daysAgo.toLong())
        val start = (if (h < 12) d else d.minusDays(1)).atTime(h, m)
        val s = SleepAndReadinessEngine.StitchedSleepSession(d.toString(), start, start.plusMinutes(min + 20L), min, deep, min - deep - 100, 100, 20, 92, emptyList())
        return DayMetrics(date = d, sleep = s, sleepScore = score)
    }

    @Test fun words() {
        assertEquals(listOf("Restful night", "Good night", "Light night", "Short night"), listOf(85, 70, 55, 54).map(SleepPage::word))
        assertEquals("7h 05m", SleepPage.hm(425)); assertEquals("45m", SleepPage.hm(45))
    }

    /** S2: last night's title, the date and times; an older night says how long ago; stages against the 30 nights before. */
    @Test fun nightShown() {
        val days = (40 downTo 1).map { night(it) } + night(0, min = 500, deep = 120, score = 90)
        val ns = SleepPage.nights(days)
        val last = SleepPage.night(ns, ns.lastIndex, days)
        assertEquals("Last night", last.title)
        assertEquals("Sat 28 Nov · 23:10 – 07:50", last.subtitle)
        assertEquals(SleepPage.Hero(500, "Restful night", "Score 90 · 60 min more than usual"), last.hero)
        assertEquals(listOf("↑ 30m vs normal", "Within normal", "↑ 30m vs normal", "Within normal"), last.stages.map { it.vsNormal })
        val older = SleepPage.night(ns, ns.lastIndex - 2, days)
        assertEquals("Thu 26 Nov", older.title)
        assertTrue(older.subtitle.startsWith("2 nights ago · "))
        assertEquals("The night before · 23:10 – 06:50", SleepPage.night(ns, ns.lastIndex - 1, days).subtitle)
        assertNull(last.labelStatus)
    }

    /** S3/S4: the 30 nights up to last night; bedtimes on the evening's clock; asleep after midnight counted as late. */
    @Test fun trends() {
        val days = (40 downTo 1).map { night(it, h = if (it % 5 == 0) 0 else 23, m = 40) } + night(0)
        val t = SleepPage.trends(SleepPage.nights(days))
        assertEquals(30, t.nights.size)
        assertEquals(today, t.nights.last().date)
        assertEquals(23 * 60 + 10, t.bed.last())
        assertEquals(23 * 60 + 10 + 460, t.wake.last())
        assertEquals(24 * 60 + 40, t.bed[t.nights.indexOfFirst { it.date == today.minusDays(5) }])
        assertEquals(5, t.late.count { it })
        assertEquals("hollow = asleep after midnight (5)", t.bedHeader)
        assertEquals("usual 7h 20m · band = your normal", t.sleepHeader)
        assertEquals("usual 82", t.scoreHeader)
        assertEquals(4, t.weeks.size)
        assertEquals("Week to 28 Nov", t.weeks.last().label)
        assertEquals("Deep 20% · REM 23% · Light 57%", t.weeks.last().text)
        assertEquals(4 + 3, SleepPage.summaries(t).size)
        // every night 7h 20m: the scale is widened to 3 h around it; the clock stays 22:00 → 09:00
        assertEquals(listOf(330, 510), listOf(t.sleepLo, t.sleepHi))   // S4's own 5h30 → 8h30
        assertEquals(listOf(22 * 60, 33 * 60), listOf(t.clockLo, t.clockHi))
    }

    /** Real nights reach past 8h30 and wake after 09:00 (the S21's): the scales widen to hold them. */
    @Test fun scalesFollowTheNights() {
        val days = (29 downTo 0).map { night(it, h = 0, m = 37, min = if (it % 3 == 0) 340 else 540) }
        val t = SleepPage.trends(SleepPage.nights(days))
        assertEquals(listOf(330, 570), listOf(t.sleepLo, t.sleepHi))
        assertEquals(listOf(22 * 60, 34 * 60), listOf(t.clockLo, t.clockHi))   // waking 09:57 → the clock runs to 10:00
    }
}
