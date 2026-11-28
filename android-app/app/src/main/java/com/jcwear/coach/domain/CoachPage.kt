package com.jcwear.coach.domain

/**
 * Coach on the sky (CO1 A, CO2, PD1, UH1; lock plan step 5): what the page shows besides the read ([CoachRules]) and the chat
 * itself. Pure, so it is tested without a device.
 */
object CoachPage {
    enum class Part { MORNING, AFTERNOON, DUSK, NIGHT }

    /** The part of the day, on [CoachRules.read]'s own boundaries. */
    fun part(hour: Double) = when { hour < 12 -> Part.MORNING; hour < 18 -> Part.AFTERNOON; hour < 21.5 -> Part.DUSK; else -> Part.NIGHT }

    /** Mornings that say rest or take it easy (illness and the storm included): the questions ask whether to train at all (PD1). */
    private val EASY = setOf("am.storm", "am.ill", "am.rest", "am.easy")
    /** Afternoons that say ease off (a low day ahead of pace is "pm.over"). */
    private val EASY_PM = setOf("pm.storm", "pm.ill", "pm.rest", "pm.easy", "pm.over")

    /** The hour's questions (CO2): its opening question, then its two chips. */
    fun questions(hour: Double, rule: String): List<String> = when (part(hour)) {
        Part.MORNING -> if (rule in EASY) listOf("Should I still train?", "What helps most today?", "How was my deep sleep?")
            else listOf("Can I push hard today?", "What should I train?", "How was my deep sleep?")
        Part.AFTERNOON -> if (rule in EASY_PM)
            listOf("Can I go for a run later?", "How easy is easy?", "How was my deep sleep?")
            else listOf("Can I push hard today?", "Is it too late for a run?", "How was my deep sleep?")
        Part.DUSK -> listOf("Will I recover by tomorrow?", "How should I wind down?", "When should I sleep?")
        Part.NIGHT -> listOf("How did today go?", "Why does bedtime matter?", "What about tomorrow?")
    }

    /**
     * The chips under the chat: all three of the hour's questions before the first one is asked; after that the two not asked
     * yet (CO2 shows two after the opening exchange); after an offline answer only "Try again" (UH1).
     */
    fun chips(hour: Double, rule: String, asked: List<String>, offline: Boolean): List<String> {
        if (offline) return listOf(TRY_AGAIN)
        val qs = questions(hour, rule)
        return if (asked.isEmpty()) qs else qs.filter { it !in asked }.take(2)
    }

    const val TRY_AGAIN = "Try again"

    /** The repository's own fallback (no proxy, no key, or no connection) starts this way (UH1). */
    fun isOffline(reply: String) = reply.startsWith("Coach is offline")

    /** The line under each Coach answer naming where it came from (CO1). An answer from Claude saw the last 14 days only. */
    fun foot(reply: String) = if (isOffline(reply)) "From this phone · nothing was sent" else "From your last 14 days"
}
