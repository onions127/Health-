package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** A metric's page on the sky (md2–md4): the hero's number, word and detail, the average card. */
class MetricPageTest {
    private val today = LocalDate.of(2026, 11, 23)
    private fun days(n: Int = 40, last: (DayMetrics) -> DayMetrics = { it }) = (0 until n).map { i ->
        val w = if (i % 2 == 0) 1.0 else -1.0
        DayMetrics(date = today.minusDays((n - 1 - i).toLong()), hrvMs = 60.0 + w, rhrBpm = 54.0, readiness = 80, steps = 8400,
            spo2Pct = 97.0, skinTempDeltaC = 0.0)
    }.let { it.dropLast(1) + last(it.last()) }

    @Test fun parts() {
        assertEquals("64" to "ms", MetricPage.parts(Metrics.hrv, 64.0, UnitSystem.SI))
        assertEquals("5,370" to "steps", MetricPage.parts(Metrics.steps, 5370.0, UnitSystem.SI))
        assertEquals("+0.1" to "°C", MetricPage.parts(Metrics.skinTemp, 0.1, UnitSystem.SI))
        assertEquals("98" to "%", MetricPage.parts(Metrics.spo2, 98.0, UnitSystem.SI))
        assertEquals("90" to null, MetricPage.parts(Metrics.readiness, 90.0, UnitSystem.SI))
        assertEquals("57–63 ms", MetricPage.band(Metrics.hrv, 57.0 to 63.0, UnitSystem.SI))
        assertEquals("96–98%", MetricPage.band(Metrics.spo2, 96.0 to 98.0, UnitSystem.SI))
    }

    /** The word is the Trends word with its arrow (in the sky ink on the page, BD2); within says so. */
    @Test fun heroWords() {
        val within = MetricPage.hero(Metrics.hrv, days(), 15.0)
        assertEquals(MetricPage.Hero("59", "ms", "Within normal", "Today · your normal 57–63 ms"), within)
        assertEquals("↑ Above normal", MetricPage.hero(Metrics.hrv, days { it.copy(hrvMs = 72.0) }, 15.0).word)
        assertEquals("↓ Below normal", MetricPage.hero(Metrics.spo2, days { it.copy(spo2Pct = 93.0) }, 15.0).word)
        assertEquals("Last night · your normal 96–98%", MetricPage.hero(Metrics.spo2, days(), 15.0).detail)
        assertEquals("Learning your normal", MetricPage.hero(Metrics.hrv, days(4), 15.0).word)
    }

    /** MD4: steps against the usual for the hour, in hundreds. */
    @Test fun stepsPace() {
        // 15:10: 8,400 × 8.17 / 14 = 4,900
        val h = MetricPage.hero(Metrics.steps, days { it.copy(steps = 6000) }, 15 + 10 / 60.0)
        assertEquals("↑ Ahead of your pace", h.word)
        assertEquals("Usually 4,900 by now · 1,100 ahead", h.detail)
        assertEquals("Your day is starting · A full day is usually 8,400", MetricPage.hero(Metrics.steps, days { it.copy(steps = 100) }, 7.2).detail)
        assertEquals("Your usual day 8,400", MetricPage.hero(Metrics.steps, days(), 22.0).detail)
    }

    @Test fun weight() {
        val d = days().mapIndexed { i, x -> if (i == 20) x.copy(weightLog = WeightLog(64.8, 0L)) else if (i == 39) x.copy(weightLog = WeightLog(63.9, 0L)) else x }
        assertEquals(MetricPage.Hero("63.9", "kg", "-0.9 kg since 4 Nov", "Latest · today"), MetricPage.hero(Metrics.weight, d, 9.0))
        assertEquals(Triple("30-day average", "2 entries · used for calories", "64.4 kg"), MetricPage.average(Metrics.weight, d, "Month"))
    }

    @Test fun average() {
        assertEquals(Triple("7-day average", "7 days with data", "60 ms"), MetricPage.average(Metrics.hrv, days(), "Week"))
    }
}
