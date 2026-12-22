package com.jcwear.coach.ui

import com.jcwear.coach.ui.sky.nextBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** PF8: a live sky is drawn in bands sized by what the last one cost, so the page keeps the GPU. */
class LiveBandTest {
    @Test fun followsTheCost() {
        assertEquals(50, nextBand(100, 100, 24.0, 12.0))
        assertEquals("grows at most twofold", 200, nextBand(100, 100, 1.0, 12.0))
        assertEquals("never under 8 rows", 8, nextBand(32, 32, 900.0, 12.0))
    }

    @Test fun aSlicesShortLastBandKeepsTheHeight() {
        for (tail in 1..31) assertEquals(32, nextBand(32, tail, .1, 12.0)) // 2 rows crashed the sky thread on the S21
    }

    @Test fun everySliceIsCoveredWhateverTheCost() {
        val rnd = java.util.Random(7)
        repeat(200) {
            val sh = 1 + rnd.nextInt(2000); var h = 32; var y = 0; var n = 0
            while (y < sh) { val hh = minOf(h, sh - y); h = nextBand(h, hh, rnd.nextDouble() * 60, 12.0); y += hh; n++; assertTrue(h >= 8) }
            assertTrue(y == sh && n <= sh)
        }
    }
}
