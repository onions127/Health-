package com.jcwear.coach.domain.sky

/**
 * A day's sky from the body (BD1, lock plan "bakes: the likely sky only", round BL1): what the renderer draws at each hour and
 * what the bakes hold. Sleep's morning fog, HRV's high cloud, readiness's regime and the skin/resting-HR haze or rain are known
 * once the morning sync is in, so they are baked: each keyframe hour with BodySky's sky for that hour (the fog comes and goes
 * between keyframes as the renderer blends them). Activity is not known ahead of time, so the bakes leave it out; an hour whose
 * pace builds cumulus differs from the bake and renders live ([bakeable]).
 */
class DaySky(val body: BodyInputs) {
    private val bakeBody = body.copy(steps = null, strain = null)

    /** The sky at [hour] with everything the body says, activity included: what is drawn live. */
    fun liveSky(hour: Double): SkyState = BodySky.bodySky(body, hour).sky
    /** The sky the bakes hold at [hour] (no activity). */
    fun bakeSky(hour: Double): SkyState = BodySky.bodySky(bakeBody, hour).sky
    /** BodySky's full reading at [hour], for the tap-to-explain notes and TalkBack. */
    fun result(hour: Double): BodySkyResult = BodySky.bodySky(body, hour)

    /** Whether the bakes show this hour as it is: true unless the day's activity builds cloud the bakes do not have. */
    fun bakeable(hour: Double): Boolean = liveSky(hour) == bakeSky(hour)

    /** The bake set's identity: the baked sky at every keyframe hour (two bodies with the same skies share a set). */
    val id: String = SceneParams.KEYFRAMES.joinToString("|") { bakeSky(it).toString() }

    companion object {
        /**
         * Whether [next] changes the day's sky from [prev] enough to redraw and re-bake it (BL1). A sync during the day nudges HRV by
         * a ms or two and readiness by a point (the S21, 28 Nov: 61 -> 62 ms, 81 -> 82), and near the normal one ms moves the high
         * cloud visibly; the day's sky is set by the morning (lock plan), so only these count: data arriving that was missing,
         * another readiness regime, the haze / rain / storm signs, and the fog or the high cloud appearing or going.
         */
        fun material(prev: BodyInputs, next: BodyInputs): Boolean {
            fun arrived(a: Double?, b: Double?) = a == null && b != null
            if (arrived(prev.readiness, next.readiness) || arrived(prev.sleepScore, next.sleepScore) || arrived(prev.sleepMin, next.sleepMin) ||
                arrived(prev.hrv, next.hrv) || arrived(prev.hrvMin, next.hrvMin) || arrived(prev.skinTemp, next.skinTemp) || arrived(prev.rhrUsual, next.rhrUsual)) return true
            if (SkyRegime.of(prev.readiness) != SkyRegime.of(next.readiness)) return true
            val a = BodySky.bodySky(prev, 12.0); val b = BodySky.bodySky(next, 12.0)
            fun on(v: Double?, t: Double = .05) = (v ?: 0.0) > t
            if (on(a.load) != on(b.load) || on(a.ill) != on(b.ill) || on(a.storm) != on(b.storm) || on(a.hrv) != on(b.hrv)) return true
            return on(BodySky.bodySky(prev, 7.5).fog, .02) != on(BodySky.bodySky(next, 7.5).fog, .02)
        }
        private val FIELDS = 16
        /** One line for the preferences (the nightly bake bakes the last body shown). */
        fun encode(b: BodyInputs): String = listOf(b.readiness, b.readinessUsual, b.sleepScore, b.sleepMin, b.sleepUsual, b.hrv, b.hrvMin, b.hrvMax,
            b.steps, b.stepsUsual, b.strain, b.strainUsual, b.skinTemp, b.rhr, b.rhrUsual, b.onsetUsual).joinToString(",") { it?.toString() ?: "" } + "," + (b.nights ?: "")
        fun decode(s: String): BodyInputs? {
            val p = s.split(','); if (p.size != FIELDS + 1) return null
            val d = p.take(FIELDS).map { it.toDoubleOrNull() }
            return BodyInputs(d[0], d[1], d[2], d[3], d[4], d[5], d[6], d[7], d[8], d[9], d[10], d[11], d[12], d[13], d[14], d[15], p[FIELDS].toIntOrNull())
        }
    }
}
