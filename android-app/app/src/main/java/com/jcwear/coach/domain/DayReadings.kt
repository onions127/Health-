package com.jcwear.coach.domain

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToInt

/**
 * The Today range of a metric's page (MD2, MD4): the band's readings through the day (HRV, heart rate, blood oxygen, skin
 * temperature every ~30 min) or the steps adding up, against your usual day by the hour. Times are minutes from 00:00.
 */
object DayReadings {
    /** The metrics the band measures through the day; the scores and weight have no Today range. */
    val METRICS = setOf("hrv", "rhr", "spo2", "skinTemp", "steps")

    data class Point(val min: Int, val v: Double)
    data class Day(
        val points: List<Point>,
        /** Asleep this morning (the night that ended today), clamped to the day. */
        val asleep: IntRange? = null,
        /** HRV: the morning check, the value readiness used. */
        val check: Point? = null,
        /** Steps: your usual running total by the hour (0..24), and the spread of most of your days (25th–75th percentile). */
        val usual: List<Double>? = null, val usualLo: List<Double>? = null, val usualHi: List<Double>? = null,
    ) {
        val average get() = points.takeIf { it.isNotEmpty() }?.map { it.v }?.average()
    }

    private fun minOf(t: LocalDateTime) = t.hour * 60 + t.minute

    /** HRV / heart rate / blood oxygen / skin temp: the readings dated [date], in time order. */
    fun readings(records: List<Pair<LocalDateTime, Double>>, date: LocalDate, day: DayMetrics?): Day {
        val pts = records.filter { it.first.toLocalDate() == date }.sortedBy { it.first }.map { Point(minOf(it.first), it.second) }
        val asleep = day?.sleep?.let { s ->
            val a = if (s.startTime.toLocalDate() == date) minOf(s.startTime) else 0
            val b = if (s.endTime.toLocalDate() == date) minOf(s.endTime) else 24 * 60
            (a until b).takeIf { b > a } }
        val check = day?.morningCheck?.let { c ->
            Point(minOf(java.time.Instant.ofEpochMilli(c.measuredAtMs).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()), c.rmssdMs) }
        return Day(pts, asleep, check)
    }


    /**
     * Steps today: the running total at each epoch, and your usual day from the 30 days before (days with steps only; from
     * [MIN_BASELINE_DAYS] of them, else no usual line).
     */
    fun steps(epochs: List<Pair<LocalDateTime, Double>>, date: LocalDate, days: List<DayMetrics>): Day {
        var run = 0.0
        val today = epochs.filter { it.first.toLocalDate() == date }.sortedBy { it.first }
        val pts = listOf(Point(0, 0.0)) + today.map { run += it.second; Point(minOf(it.first), run) }
        val usual = StepsPace.usualCurve(days, date) ?: return Day(pts)
        return Day(pts, usual = usual, usualLo = StepsPace.spread(days, date, .25), usualHi = StepsPace.spread(days, date, .75))
    }

    /** Your usual running total at [min] minutes, between the hours. */
    fun usualAt(d: Day, min: Int): Double? = d.usual?.let { StepsPace.at(it, min / 60.0) }

    /** "If the rest goes as usual": what is done plus what your usual day adds from now on. */
    fun projection(d: Day, nowMin: Int): Double? = d.usual?.let { u -> (d.points.lastOrNull()?.v ?: 0.0) + u[24] - usualAt(d, nowMin)!! }
}
