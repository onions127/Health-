package com.jcwear.coach.ui.sky

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Feeds [Tilt] the phone's tilt from the game rotation vector (gyro + accelerometer, no compass: no magnetic jumps). Angles are
 * taken about the phone's own axes relative to a base orientation, so they hold at any grip (Euler angles flip near upright,
 * where a phone is read); the base is the first sample, and again after a large turn (> 45 degrees). [Tilt] re-centres the rest.
 */
class TiltSensor(ctx: Context, private val tilt: Tilt) : SensorEventListener {
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private var thread: android.os.HandlerThread? = null
    private val rn = FloatArray(9); private val rb = FloatArray(9); private var hasBase = false

    /** Events arrive on their own thread (50 Hz), not the page's. */
    fun start() {
        val s = sensor ?: return; hasBase = false
        val t = thread ?: android.os.HandlerThread("sky-tilt").also { it.start(); thread = it }
        sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME, android.os.Handler(t.looper))
    }
    fun stop() { sm.unregisterListener(this); tilt.neutral(); thread?.quitSafely(); thread = null }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rn, e.values)
        if (!hasBase) { rn.copyInto(rb); hasBase = true; tilt.neutral() }
        // M = Rb^T Rn: the phone now, in the base phone's frame. A small turn about the phone's y axis puts sin(angle) in M[0][2],
        // about its x axis in M[2][1] (right-handed: gamma and beta as the browser gives them, which the prototype's tilt used)
        fun m(i: Int, j: Int) = rb[i] * rn[j] + rb[3 + i] * rn[3 + j] + rb[6 + i] * rn[6 + j]
        val gamma = Math.toDegrees(atan2(m(0, 2), m(2, 2)).toDouble()); val beta = Math.toDegrees(atan2(m(2, 1), m(1, 1)).toDouble())
        if (abs(gamma) > 45 || abs(beta) > 45) { hasBase = false; return }
        tilt.onAngles(gamma, beta, e.timestamp / 1e9)
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
}
