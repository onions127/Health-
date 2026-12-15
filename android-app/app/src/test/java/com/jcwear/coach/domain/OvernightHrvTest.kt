package com.jcwear.coach.domain

import com.jcwear.coach.ble.J2208Protocol.HrvRecord
import com.jcwear.coach.ble.J2208Protocol.SleepBlockRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The day's HRV is the night's (the user, 2026-11-28): daytime readings no longer move it, or the readiness built on it. */
class OvernightHrvTest {
    private val today = LocalDate.of(2026, 11, 28)
    private fun hrv(t: String, ms: Int) = HrvRecord(t, ms, 1, 52, 30, 0, 0, "test")
    private fun night(start: String, minutes: Int = 420) = SleepBlockRecord(start, 1, minutes, 100, minutes - 180, 80, 0, List(minutes) { i -> when (i % 90) { in 15..35 -> 1; in 65..85 -> 3; else -> 2 } }, "test")
    private fun day(sleep: List<SleepBlockRecord>, hrv: List<HrvRecord>) = buildDaySeries(sleep, hrv, emptyList(), emptyList(), emptyList(), emptyList(), today).last()

    @Test fun onlyReadingsInsideTheNightCount() {
        val d = day(listOf(night("2026-11-27T23:00:00")), listOf(hrv("2026-11-28T01:00:00", 60), hrv("2026-11-28T04:00:00", 64),
            hrv("2026-11-28T14:00:00", 40), hrv("2026-11-28T16:30:00", 42)))
        assertEquals(62.0, d.hrvMs!!, 1e-9)
    }

    @Test fun withoutASleepTheEveningToNineCounts() {
        val d = day(emptyList(), listOf(hrv("2026-11-27T22:30:00", 58), hrv("2026-11-28T08:00:00", 62), hrv("2026-11-28T12:00:00", 30)))
        assertEquals(60.0, d.hrvMs!!, 1e-9)
    }

    @Test fun daytimeOnlyIsNoNightHrv() {
        assertNull(day(listOf(night("2026-11-27T23:00:00")), listOf(hrv("2026-11-28T15:00:00", 50))).hrvMs)
    }
}
