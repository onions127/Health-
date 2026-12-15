package com.jcwear.coach.domain

import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Usual by now" for steps, one rule for every screen (the user, 2026-11-28: the truer one): your own day by the hour, the mean
 * running total at each hour of the 30 days before with steps (the days your steps normal is built from). Until 7 such days
 * exist, a straight line from 07:00 to 21:00 stands in (the rule before, BD4). Never under 5% of your full day, so a few
 * early steps are not "ahead".
 */
object StepsPace {
    /** The straight line it replaces: the usual day accrues 07:00 → 21:00. */
    fun line(hour: Double) = min(1.0, max(.05, (hour - 7) / 14))

    /** The day's running total before each hour 0..24 (index 24 = the whole day). */
    fun byHour(epochs: List<Pair<Int, Int>>): List<Int> = (0..24).map { h -> epochs.filter { it.first < h }.sumOf { it.second } }

    /** Your usual running total at each hour 0..24; null under [MIN_BASELINE_DAYS] days with steps. */
    fun usualCurve(days: List<DayMetrics>, date: LocalDate): List<Double>? {
        val prior = days.filter { it.date.isBefore(date) && !it.date.isBefore(date.minusDays(30)) }.mapNotNull { d -> d.stepsByHour?.takeIf { it[24] > 0 } }
        if (prior.size < MIN_BASELINE_DAYS) return null
        return (0..24).map { h -> prior.map { it[h].toDouble() }.average() }
    }

    /** The spread of most of your days at each hour (25th and 75th percentile), for the Today chart's band. */
    fun spread(days: List<DayMetrics>, date: LocalDate, q: Double): List<Double>? {
        val prior = days.filter { it.date.isBefore(date) && !it.date.isBefore(date.minusDays(30)) }.mapNotNull { d -> d.stepsByHour?.takeIf { it[24] > 0 } }
        if (prior.size < MIN_BASELINE_DAYS) return null
        return (0..24).map { h -> prior.map { it[h].toDouble() }.sorted().let { s -> s[((s.size - 1) * q).roundToInt()] } }
    }

    /** The curve at [hour], between the hours, at least 5% of the full day. */
    fun at(curve: List<Double>, hour: Double): Double {
        val m = (hour * 60).coerceIn(0.0, 24 * 60.0); val h = (m / 60).toInt().coerceIn(0, 23)
        return max(curve[h] + (curve[h + 1] - curve[h]) * (m - h * 60) / 60, curve[24] * .05)
    }

    /** Your usual steps by [hour]: the curve, or the straight line on [fullDay] before the curve exists. */
    fun usualBy(curve: List<Double>?, hour: Double, fullDay: Double) = curve?.let { at(it, hour) } ?: fullDay * line(hour)
}
