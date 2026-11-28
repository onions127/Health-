package com.jcwear.coach.ui.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TiltTest {
    @Test
    fun whereThePhoneIsHeldIsNeutral() {
        val t = Tilt(); t.onAngles(25.0, -60.0, 0.0)
        assertEquals(0.0, t.tx, 1e-9); assertEquals(0.0, t.ty, 1e-9)
    }

    @Test
    fun twelveDegreesIsFullTiltAndItReCentresInSeconds() {
        val t = Tilt(); t.onAngles(0.0, 0.0, 0.0)
        t.onAngles(12.0, -6.0, 0.02)
        assertEquals(1.0, t.tx, .01); assertEquals(-.5, t.ty, .01)
        for (i in 2..1000) t.onAngles(12.0, -6.0, i * .02)                 // held there 20 s: neutral again
        assertEquals(0.0, t.tx, .01)
        t.onAngles(60.0, 0.0, 20.04); assertEquals(1.0, t.tx, 0.0)          // clamped
    }

    @Test
    fun theSpringEasesInAndNeverOvershoots() {
        val t = Tilt(); t.onAngles(0.0, 0.0, 0.0); t.onAngles(12.0, 0.0, 0.0)
        var prev = 0.0; var steps = 0
        while (t.step(1 / 30.0)) { assertTrue(t.x >= prev && t.x <= 1.0); prev = t.x; steps++ }
        assertEquals(1.0, t.x, 0.0); assertTrue("settled in $steps steps", steps in 10..90)
        assertFalse(t.step(1 / 30.0))
    }
}
