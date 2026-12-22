package com.jcwear.coach.ui.sky

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * The sky's tilt parallax (3.10, M2: a third of the first shift), as the prototype's: the phone's tilt from where it is held,
 * re-centred slowly (about 3 s) so any angle becomes neutral; 12 degrees reaches full parallax; a critically damped spring
 * follows, so motion eases in and out and never overshoots. Pure: the page feeds angles, the renderer steps it per frame.
 */
class Tilt {
    @Volatile var tx = 0.0; private set
    @Volatile var ty = 0.0; private set
    var x = 0.0; private set
    var y = 0.0; private set
    private var vx = 0.0; private var vy = 0.0
    private var bx = Double.NaN; private var by = 0.0; private var lastT = Double.NaN

    /** The phone's tilt in degrees about its own y axis (left-right, as the browser's gamma) and x axis (front-back, beta), at [tSec]. */
    fun onAngles(gamma: Double, beta: Double, tSec: Double) {
        if (bx.isNaN()) { bx = gamma; by = beta; lastT = tSec }
        val k = 1 - exp(-max(0.0, tSec - lastT) / RECENTRE_S); lastT = tSec   // the prototype's 0.005 per event at 60 Hz
        bx += (gamma - bx) * k; by += (beta - by) * k
        tx = clamp1((gamma - bx) / FULL_DEG); ty = clamp1((beta - by) / FULL_DEG)
    }
    /** Back to neutral (reduced motion, or the sensor stopped). */
    fun neutral() { tx = 0.0; ty = 0.0; bx = Double.NaN }

    /** Advances the spring by [dtSec] (capped at 50 ms, as the prototype); true while it still moves. */
    fun step(dtSec: Double): Boolean {
        val dt = min(.05, max(0.0, dtSec)); val w = 9.0; val gx = tx; val gy = ty
        vx += (w * w * (gx - x) - 2 * w * vx) * dt; x += vx * dt
        vy += (w * w * (gy - y) - 2 * w * vy) * dt; y += vy * dt
        val moving = abs(gx - x) > 1e-3 || abs(gy - y) > 1e-3 || abs(vx) + abs(vy) > 1e-3
        if (!moving) { x = gx; y = gy; vx = 0.0; vy = 0.0 }
        return moving
    }

    companion object {
        /** CSS px each slice slides at full tilt (sky, near clouds, mid land, near land): M2, 2026-11-22. */
        val AMP = floatArrayOf(1f, 3f, 5f, 7f)
        const val FULL_DEG = 12.0
        const val RECENTRE_S = 1 / (.005 * 60)
        private fun clamp1(v: Double) = max(-1.0, min(1.0, v))
    }
}
