package com.jcwear.coach.domain

/**
 * CK1 (2026-12-14, the user picked B and "feed the scores"): felt answers once a morning, each an index into its words,
 * [SKIPPED] when skipped, null while not asked yet. Overall can be Sick, which asks "How sick?" ([sick]).
 * Same values as design-prototype/scores.js `CHECKIN`.
 */
data class CheckIn(val sleep: Int? = null, val sore: Int? = null, val feel: Int? = null, val atMs: Long = 0, val sick: Int? = null) {
    val isSick: Boolean get() = feel == SICK

    /** Every question answered or skipped (and "How sick?" when Sick): the card folds to its summary. */
    val done: Boolean get() = sleep != null && sore != null && feel != null && (!isSick || sick != null)

    /** 0-100 for the sleep score's "How you slept" part; null when not answered. */
    val sleepValue: Double? get() = sleep?.let { SLEEP_VALUES.getOrNull(it) }

    /** 0-100 for readiness's "How you feel" part: overall 60%, soreness 40%, whichever were answered; null for neither. */
    val feelValue: Double? get() {
        val f = feel?.let { FEEL_VALUES.getOrNull(it) }; val s = sore?.let { SORE_VALUES.getOrNull(it) }
        return when { f != null && s != null -> .6 * f + .4 * s; else -> f ?: s }
    }

    /** Sick caps readiness: Mild 64 (Take it easy), Moderate 49 (Rest), Bad 34; Sick before "How sick?" counts as Mild. */
    val readinessCap: Int? get() = if (isSick) SICK_CAPS[(sick ?: 0).coerceIn(0, 2)] else null

    /** "Not sore · Sick (moderate)": soreness and overall, the answers behind readiness's part; skipped ones left out. */
    fun feelSummary(): String = listOfNotNull(
        word(SORE_WORDS, sore)?.let { mapOf("None" to "Not sore", "A little" to "A little sore")[it] ?: it },
        word(FEEL_WORDS, feel)?.let { if (isSick) "Sick" + (word(SICK_WORDS, sick)?.let { s -> " (${s.lowercase()})" } ?: "") else "Feeling ${it.lowercase()}" }
    ).joinToString(" · ")

    /** "Slept: Good · A little sore · Feeling OK"; skipped answers left out. */
    fun summary(): String = listOfNotNull(word(SLEEP_WORDS, sleep)?.let { "Slept: $it" }, feelSummary().takeIf { it.isNotEmpty() })
        .joinToString(" · ").ifEmpty { "All skipped" }

    companion object {
        const val SKIPPED = -1
        val SLEEP_WORDS = listOf("Poor", "Restless", "OK", "Good", "Great")
        val SORE_WORDS = listOf("None", "A little", "Sore", "Very sore")
        val FEEL_WORDS = listOf("Drained", "Low", "OK", "Good", "Great", "Sick")
        val SICK_WORDS = listOf("Mild", "Moderate", "Bad")
        const val SICK = 5
        private val SLEEP_VALUES = listOf(0.0, 25.0, 55.0, 80.0, 100.0)
        private val SORE_VALUES = listOf(100.0, 75.0, 40.0, 10.0)
        private val FEEL_VALUES = listOf(0.0, 25.0, 55.0, 80.0, 100.0, 0.0)
        private val SICK_CAPS = listOf(64, 49, 34)
        fun word(words: List<String>, i: Int?): String? = i?.let { words.getOrNull(it) }
    }
}
