package com.jcwear.coach.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The morning check as a sheet over Today (MC1 B, MC2, BD6): what each step says, as plain values. Readiness and the sky change
 * only when a check is saved; a failed or unsaved check says readiness has not moved.
 */
object CheckSheet {
    data class Row(val label: String, val value: String, val sub: String?)
    /** [quiet]: the way out under the primary button; [outlined]: the primary is the outlined button (Stop). */
    data class Sheet(val title: String, val right: String? = null, val para: String? = null, val rows: List<Row> = emptyList(),
                     val note: String? = null, val primary: String, val quiet: String? = null, val outlined: Boolean = false)

    private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private fun hm(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).format(HM)

    /** The intro: what it does, the last check before today, Begin / Not now. */
    fun intro(days: List<DayMetrics>, zone: ZoneId = ZoneId.systemDefault()): Sheet {
        val today = days.last().date
        val last = days.lastOrNull { it.date < today && it.morningCheck != null }
        val note = last?.morningCheck?.let { c ->
            val d = last.date
            val day = if (d == today.minusDays(1)) "yesterday" else d.format(DAY)
            "Last check · $day ${hm(c.measuredAtMs, zone)} · ${c.rmssdMs.roundToInt()} ms"
        }
        return Sheet("Morning check", para = "Lie still for 60 seconds, arm flat, breathing as usual. This morning’s HRV updates today’s readiness.",
            note = note, primary = "Begin 60-second check", quiet = "Not now")
    }

    fun measuring(secondsLeft: Int) = Sheet("Keep still", right = "${secondsLeft.coerceAtLeast(0)} s left", primary = "Stop", outlined = true)

    /**
     * The result. [before]: readiness when the check began (null when the result is reopened from the header line); readiness now is
     * the day's, with the check in it.
     */
    fun result(days: List<DayMetrics>, check: MorningCheck, before: Int?, reopened: Boolean, zone: ZoneId = ZoneId.systemDefault()): Sheet {
        val day = days.last(); val date = day.date
        val hrv = check.rmssdMs.roundToInt()
        val rows = mutableListOf(Row("HRV", "$hrv ms",
            listOfNotNull(against(Metrics.hrv, hrv.toDouble(), days, date), "estimated from heart rate".takeIf { check.estimated }).joinToString(" · ").ifEmpty { null }))
        day.rhrBpm?.let { Row("Resting heart rate", "${it.roundToInt()} bpm", against(Metrics.rhr, it, days, date)) }?.let(rows::add)
        val now = day.readiness
        // the day is reloaded with the check a moment after it is saved
        val loaded = day.morningCheck?.measuredAtMs == check.measuredAtMs
        if (!loaded) rows += Row("Readiness", "…", "Updating with this check")
        else if (now != null) rows += if (before != null && before != now) Row("Readiness", "$before → $now", sky(before, now))
            else Row("Readiness", "$now", if (before != null) "No change" else "With this morning’s check")
        return Sheet("Check done · ${hm(check.measuredAtMs, zone)}", rows = rows, primary = "Done", quiet = if (reopened) "Redo" else null)
    }

    /** "Above your normal (54–64 ms)" against the band as shown; null before the normal exists. */
    private fun against(def: MetricDef, v: Double, days: List<DayMetrics>, date: LocalDate): String? {
        val b = MetricInsights.baseline(def, days, date) ?: return null
        val pos = when { MetricInsights.status(def, v, b) == Status.NORMAL -> "Within"; v > b.mean -> "Above"; else -> "Below" }
        return "$pos your normal (${MetricPage.band(def, b.band(def), UnitSystem.SI)})"
    }

    /** What the sky did: readiness's low-cloud regime (PLAN-sky D1: 80, 65, 50). */
    private fun sky(before: Int, now: Int): String {
        fun regime(r: Int) = when { r >= 80 -> 3; r >= 65 -> 2; r >= 50 -> 1; else -> 0 }
        return when (regime(now).compareTo(regime(before))) { 1 -> "The sky cleared with it"; -1 -> "More cloud with it"; else -> "The sky stays as it was" }
    }

    /** No clean reading: the cause, how to wear the band, readiness has not moved ([redo]: it holds an earlier check of today's). */
    fun failed(before: Int?, redo: Boolean = false) = Sheet("No clean reading",
        para = "The band lost your pulse for part of the minute. Wear it snug, a finger above the wrist bone, and keep your arm still.",
        note = before?.let { "Readiness stays at $it, from ${if (redo) "your earlier check" else "last night"}, until a check works." } ?: "Readiness stays as it is until a check works.",
        primary = "Try again", quiet = "Not now")

    /** Measured, not saved: the number is kept, so there is no need to lie still again. */
    fun unsaved(check: MorningCheck) = Sheet("Measured, not saved",
        rows = listOf(Row("HRV this morning", "${check.rmssdMs.roundToInt()} ms", "On this phone, not stored yet")),
        para = "No need to measure again. Readiness and the sky update once it is saved.",
        primary = "Retry save", quiet = "Later: retry on the next sync")

    /** The band did not answer before the check could start. */
    fun noBand() = Sheet("Band not found", para = "Put the band on and keep the phone near you, then try again.", primary = "Try again", quiet = "Not now")
}
