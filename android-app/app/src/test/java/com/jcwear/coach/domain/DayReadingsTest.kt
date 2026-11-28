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

    @Test fun stepsAgainstYourUsualDay() {
        // seven days before: 1,000 by 10:00, 5,000 more by 18:00; today 3,000 by 10:00
        val before = (1..7).flatMap { k -> val x = d.minusDays(k.toLong()); listOf(x.atTime(9, 30) to 1000.0, x.atTime(17, 30) to 5000.0) }
        val day = DayReadings.steps(before + listOf(d.atTime(9, 0) to 1000.0, d.atTime(9, 45) to 2000.0), d)
        assertEquals(3000.0, day.points.last().v, 1e-9)
        assertEquals(1000.0, day.usual!![10], 1e-9); assertEquals(6000.0, day.usual!![24], 1e-9)
        assertEquals(1000.0, DayReadings.usualAt(day, 600)!!, 1e-9)
        assertEquals(8000.0, DayReadings.projection(day, 600)!!, 1e-9)
        assertNull(DayReadings.steps(before.take(4), d).usual)
    }
}
