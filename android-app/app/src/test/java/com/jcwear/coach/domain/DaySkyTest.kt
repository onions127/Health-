package com.jcwear.coach.domain

import com.jcwear.coach.domain.sky.BodyInputs
import com.jcwear.coach.domain.sky.DaySky
import com.jcwear.coach.domain.sky.SkyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** BL1: the day's body sky, as baked per keyframe hour and drawn live. */
class DaySkyTest {
    private val body = BodyInputs(readiness = 72.0, readinessUsual = 78.0, sleepScore = 60.0, sleepMin = 330.0, sleepUsual = 440.0,
        hrv = 49.0, hrvMin = 54.0, hrvMax = 62.0, steps = 2000.0, stepsUsual = 9000.0, strain = 20.0, strainUsual = 40.0,
        skinTemp = 0.1, rhr = 53.0, rhrUsual = 52.0, nights = 30)

    @Test fun storedBodyRoundTrips() {
        assertEquals(body, DaySky.decode(DaySky.encode(body)))
        assertEquals(BodyInputs(), DaySky.decode(DaySky.encode(BodyInputs())))
    }

    /** A short night: valley fog in the morning keyframes, gone by the afternoon; the high cloud stays all day. */
    @Test fun theBakesCarryTheHourDependentLayers() {
        val d = DaySky(body)
        assertTrue(d.bakeSky(7.5).fog > d.bakeSky(15.0).fog + .3)
        assertTrue(d.bakeSky(15.0).cirrus > SkyState.weather(72.0).cirrus)
        assertTrue((5..21).all { d.bakeable(it.toDouble()) })        // behind pace: the bakes show every hour as it is
    }

    /** Ahead of the usual pace in the afternoon: cumulus the bakes do not have, so that hour renders live. */
    @Test fun activityAheadOfPaceIsLive() {
        val d = DaySky(body.copy(steps = 12000.0))
        assertFalse(d.bakeable(16.5))
        assertTrue(d.bakeable(7.5))
        assertEquals(DaySky(body).id, d.id)                          // steps never change the bake set
    }

    @Test fun differentBodiesDifferentSets() {
        assertNotEquals(DaySky(body).id, DaySky(body.copy(sleepScore = 90.0, sleepMin = 450.0)).id)
        assertEquals(DaySky(BodyInputs(readiness = 85.0)).bakeSky(13.0), SkyState.weather(85.0))   // the preview's readiness-only sky is RP3's
    }

    /** The S21, 28 Nov: an afternoon sync moved readiness 81 -> 82, HRV 61 -> 62, skin +0.23 -> +0.21: not material, the day's sky stays. */
    @Test fun smallDriftsAreNotMaterial() {
        val am = BodyInputs(readiness = 81.0, readinessUsual = 80.76, sleepScore = 100.0, sleepMin = 524.0, sleepUsual = 469.07, hrv = 61.0, hrvMin = 63.0,
            hrvMax = 71.0, steps = 1284.0, stepsUsual = 8863.8, strain = 27.0, strainUsual = 71.2, skinTemp = 0.23, rhr = 51.6, rhrUsual = 53.14)
        assertFalse(DaySky.material(am, am.copy(readiness = 82.0, hrv = 62.0, steps = 2122.0, strain = 36.0, skinTemp = 0.21)))
        assertTrue(DaySky.material(am, am.copy(readiness = 78.0)))                       // fair -> partly cloudy
        assertTrue(DaySky.material(am, am.copy(hrv = 66.0)))                             // back within the normal: the high cloud goes
        assertTrue(DaySky.material(am, am.copy(skinTemp = 0.6, rhr = 59.0)))             // likely illness: rain
        assertTrue(DaySky.material(BodyInputs(), am))                                    // the morning sync brings the night
        assertTrue(DaySky.material(am, am.copy(sleepScore = 55.0, sleepMin = 330.0)))    // a short night: fog
    }
}
