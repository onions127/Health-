package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The Today range (MD2, MD4): readings of the day, the asleep span, steps against your usual day by the hour. */
class DayReadingsTest {
    private val d = LocalDate.of(2026, 11, 12)

    @Test fun readingsOfTheDayAndAsleep() {
        val recs = listOf(d.minusDays(1).atTime(23, 30) to 70.0, d.atTime(3, 30) to 66.0, d.atTime(14, 0) to 50.0)
        val s = SleepAndReadinessEngine.StitchedSleepSession(d.toString(), d.minusDays(1).atTime(23, 10), d.atTime(6, 52), 440, 90, 250, 80, 20, 92, emptyList())
        val day = DayReadings.readings(recs, d, DayMetrics(date = d, sleep = s))
        assertEquals(listOf(DayReadings.Point(210, 66.0), DayReadings.Point(840, 50.0)), day.points)
        assertEquals(0 until 412, day.asleep)
        assertEquals(58.0, day.average!!, 1e-9)
    }

    /** Seven days before: 1,000 by 10:00, 5,000 more by 18:00 (StepsPace's curve); today 3,000 by 10:00. */
    @Test fun stepsAgainstYourUsualDay() {
        val curve = StepsPace.byHour(listOf(9 to 1000, 17 to 5000))
        val before = (1..7).map { k -> DayMetrics(date = d.minusDays(k.toLong()), steps = 6000, stepsByHour = curve) }
        val day = DayReadings.steps(listOf(d.atTime(9, 0) to 1000.0, d.atTime(9, 45) to 2000.0), d, before.reversed())
        assertEquals(3000.0, day.points.last().v, 1e-9)
        assertEquals(1000.0, day.usual!![10], 1e-9); assertEquals(6000.0, day.usual!![24], 1e-9)
        assertEquals(1000.0, DayReadings.usualAt(day, 600)!!, 1e-9)
        assertEquals(8000.0, DayReadings.projection(day, 600)!!, 1e-9)
        assertNull(DayReadings.steps(emptyList(), d, before.take(4)).usual)
    }

    /** The user (2026-11-28): one "usual by now", the measured day; the straight line only before it exists; never under 5%. */
    @Test fun usualByNow() {
        val curve = StepsPace.byHour(listOf(9 to 1000, 17 to 5000)).map { it.toDouble() }
        assertEquals(1000.0, StepsPace.usualBy(curve, 15.0, 6000.0), 1e-9)   // the line would say 6000 × 8/14 = 3,429
        assertEquals(3500.0, StepsPace.usualBy(curve, 17.5, 6000.0), 1e-9)
        assertEquals(300.0, StepsPace.usualBy(curve, 7.0, 6000.0), 1e-9)     // 5% floor
        assertEquals(6000.0 * 8 / 14, StepsPace.usualBy(null, 15.0, 6000.0), 1e-9)
    }
}
