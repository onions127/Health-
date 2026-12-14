package com.jcwear.coach.domain

/**
 * CK1 (2026-12-14, the user picked B and "feed the scores"): three felt answers once a morning, each an index into its
 * words, [SKIPPED] when skipped, null while not asked yet. Same values as design-prototype/scores.js `CHECKIN`.
 */
data class CheckIn(val sleep: Int? = null, val sore: Int? = null, val feel: Int? = null, val atMs: Long = 0) {
    /** All three answered or skipped: the card goes for the day. */
    val done: Boolean get() = sleep != null && sore != null && feel != null

    /** 0-100 for the sleep score's "How you slept" part; null when not answered. */
    val sleepValue: Double? get() = sleep?.let { SLEEP_VALUES.getOrNull(it) }

    /** 0-100 for readiness's "How you feel" part: overall 60%, soreness 40%, whichever were answered; null for neither. */
    val feelValue: Double? get() {
        val f = feel?.let { FEEL_VALUES.getOrNull(it) }; val s = sore?.let { SORE_VALUES.getOrNull(it) }
        return when { f != null && s != null -> .6 * f + .4 * s; else -> f ?: s }
    }

    companion object {
        const val SKIPPED = -1
        val SLEEP_WORDS = listOf("Poor", "Restless", "OK", "Good", "Great")
        val SORE_WORDS = listOf("None", "A little", "Sore", "Very sore")
        val FEEL_WORDS = listOf("Drained", "Low", "OK", "Good", "Great")
        private val SLEEP_VALUES = listOf(0.0, 25.0, 55.0, 80.0, 100.0)
        private val SORE_VALUES = listOf(100.0, 75.0, 40.0, 10.0)
        private val FEEL_VALUES = listOf(0.0, 25.0, 55.0, 80.0, 100.0)
    }
}
