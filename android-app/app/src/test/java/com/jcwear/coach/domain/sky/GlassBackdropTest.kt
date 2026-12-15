package com.jcwear.coach.domain.sky

import org.junit.Assert.assertEquals
import org.junit.Test

/** Android 8–9's stand-in for the glass image under the nav and sheets (A26): the mean in linear light, saturated as the glass. */
class GlassBackdropTest {
    @Test fun backdrop() {
        val half = GlassRule.Frame(IntArray(412 * 10) { i -> if (i % 412 < 206) 0x000000 else 0xFFFFFF }, 412, 10)
        assertEquals("half black, half white: linear 0.5", 0xBCBCBC, GlassRule.backdrop(half, GlassRule.Rect(0, 0, 412, 10), 1.0))
        val blue = GlassRule.Frame(IntArray(412 * 10) { 0x4080C0 }, 412, 10)
        assertEquals(0x4080C0, GlassRule.backdrop(blue, GlassRule.Rect(0, 0, 412, 10), 1.0))
        assertEquals("no saturation: grey", 0x7D7D7D, GlassRule.backdrop(blue, GlassRule.Rect(0, 0, 412, 10), 0.0))
    }
}
