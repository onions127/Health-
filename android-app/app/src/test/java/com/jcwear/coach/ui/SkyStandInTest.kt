package com.jcwear.coach.ui

import com.jcwear.coach.domain.sky.BodyInputs
import com.jcwear.coach.domain.sky.DaySky
import com.jcwear.coach.domain.sky.SceneParams
import com.jcwear.coach.ui.sky.SkyBakes
import com.jcwear.coach.ui.sky.aheadOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** PF9: a finished sky for the hour is on the phone while the day's own is not baked yet. */
class SkyStandInTest {
    @get:Rule val tmp = TemporaryFolder()
    private val all = SceneParams.KEYFRAMES
    private fun key(day: Int, sky: String) = SkyBakes.Key(sky, day, 824, 1830, "s")
    private fun set(k: SkyBakes.Key, hours: List<Double>, readiness: Double, at: Long): File {
        val d = File(tmp.root, k.id); d.mkdirs(); hours.forEach { SkyBakes.done(d, it, "") }
        File(d, "look.txt").writeText("824 1830 1\n" + DaySky.encode(BodyInputs(readiness = readiness))); d.setLastModified(at); return d
    }

    @Test fun yesterdaysFullSetStaysUntilTodaysIsComplete() {
        val old = set(key(98, "x"), all, 60.0, 1_000_000); val y = set(key(99, "a"), all, 70.0, 2_000_000)
        val partial = set(key(100, "b"), listOf(9.0, 11.0), 80.0, 3_000_000); val k = key(100, "c")
        SkyBakes.prune(tmp.root, k, 100)
        assertTrue(y.exists() && !old.exists() && !partial.exists())
        val s = SkyBakes.standIn(tmp.root, 824, 1830, 10.0)!!
        assertEquals(99, s.day); assertEquals(70.0, s.body.readiness!!, 0.0)
        val mine = set(k, all, 75.0, 4_000_000)
        SkyBakes.prune(tmp.root, k, 100)
        assertTrue(mine.exists() && !y.exists())
    }

    @Test fun onlyASetWithTheHourAndTheFrame() {
        set(key(99, "a"), listOf(21.0, 5.0), 70.0, 1_000_000)
        assertEquals(99, SkyBakes.standIn(tmp.root, 824, 1830, .1)!!.day)
        assertNull(SkyBakes.standIn(tmp.root, 824, 1830, 10.0)); assertNull(SkyBakes.standIn(tmp.root, 824, 1700, .1))
    }

    @Test fun aBackgroundBakeCoversTheNextHoursOnly() {
        assertEquals(setOf(21.0, 5.0), aheadOf(.2).toSet())
        for (m in 0 until 96) { val now = m / 4.0; val ks = aheadOf(now)
            val (a, b, _) = SceneParams.bracket((now + 3.5) % 24); assertTrue(a in ks && b in ks && ks.size <= 9) }
    }
}
