package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CK1: the felt check-in and the parts it adds to the sleep score and readiness. */
class CheckInTest {
    @Test
    fun valuesAndDone() {
        val c = CheckIn(sleep = 3, sore = 1, feel = null)
        assertEquals(80.0, c.sleepValue!!, 0.0)
        assertEquals(75.0, c.feelValue!!, 0.0)                     // soreness alone
        assertFalse(c.done)
        val all = c.copy(feel = 4)
        assertEquals(.6 * 100 + .4 * 75, all.feelValue!!, 1e-9)
        assertTrue(all.done)
        val skipped = CheckIn(CheckIn.SKIPPED, CheckIn.SKIPPED, CheckIn.SKIPPED)
        assertTrue(skipped.done)
        assertNull(skipped.sleepValue); assertNull(skipped.feelValue)   // skipped answers leave the scores as they were
    }

    @Test
    fun sickAsksHowSickAndCapsReadiness() {
        val sick = CheckIn(sleep = 2, sore = 0, feel = CheckIn.SICK)
        assertFalse(sick.done)                                     // "How sick?" still to ask
        assertEquals(64, sick.readinessCap)                        // counts as Mild until answered
        val bad = sick.copy(sick = 2)
        assertTrue(bad.done)
        assertEquals(34, bad.readinessCap)
        assertEquals(.6 * 0 + .4 * 100, bad.feelValue!!, 1e-9)
        assertEquals("Slept: OK · Not sore · Sick (bad)", bad.summary())
        val b = readinessParts(70.0, 50.0, 60.0, 55.0, 95, 98.0, 0.0, feel = bad.feelValue, cap = bad.readinessCap)!!
        assertEquals(34, b.score)
        assertNull(CheckIn(feel = 3).readinessCap)
        assertEquals("Feeling good", CheckIn(feel = 3).feelSummary())
    }

    @Test
    fun feltSleepIsATwentyPercentPart() {
        val band = SleepAndReadinessEngine.sleepScoreParts(480.0, .40, 99.0, 0.0, 700, true, 14)
        assertEquals(band, band.withSleepFelt(null))
        val poor = band.withSleepFelt(0.0)
        assertEquals(1.0, poor.parts.sumOf { it.weight }, 1e-9)
        assertEquals("How you slept", poor.parts.last().label)
        assertEquals(Math.round(band.parts.sumOf { it.points } * .8).toInt(), poor.score)   // a poor night by feel takes a fifth off
    }

    @Test
    fun feelingIsAFifteenPercentPartOfReadiness() {
        val base = readinessParts(60.0, 55.0, 60.0, 55.0, 80, 97.0, 0.1)!!
        val low = readinessParts(60.0, 55.0, 60.0, 55.0, 80, 97.0, 0.1, feel = 0.0)!!
        assertEquals(1.15, low.divisor, 1e-9)
        assertEquals(Math.round(base.parts.sumOf { it.points } / 1.15).toInt(), low.score)   // feeling drained weighs as a 0 at 15%
        assertEquals(base.score, readinessParts(60.0, 55.0, 60.0, 55.0, 80, 97.0, 0.1, feel = null)!!.score)
    }
}
