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

    /** Running total at each hour 0..24 from the day's step epochs. */
    private fun byHour(epochs: List<Pair<LocalDateTime, Double>>): List<Double> {
        val sorted = epochs.sortedBy { it.first }
        return (0..24).map { h -> sorted.filter { it.first.hour < h || h == 24 }.sumOf { it.second } }
    }

    private fun pct(xs: List<Double>, q: Double): Double { val s = xs.sorted(); return s[((s.size - 1) * q).roundToInt()] }

    /**
     * Steps today: the running total at each epoch, and your usual day from the 30 days before (days with steps only; from
     * [MIN_BASELINE_DAYS] of them, else no usual line).
     */
    fun steps(epochs: List<Pair<LocalDateTime, Double>>, date: LocalDate): Day {
        var run = 0.0
        val today = epochs.filter { it.first.toLocalDate() == date }.sortedBy { it.first }
        val pts = listOf(Point(0, 0.0)) + today.map { run += it.second; Point(minOf(it.first), run) }
        val before = epochs.filter { it.first.toLocalDate().isBefore(date) && !it.first.toLocalDate().isBefore(date.minusDays(30)) }
            .groupBy { it.first.toLocalDate() }.values.map(::byHour).filter { it.last() > 0 }
        if (before.size < MIN_BASELINE_DAYS) return Day(pts)
        val hours = 0..24
        return Day(pts, usual = hours.map { h -> before.map { it[h] }.average() },
            usualLo = hours.map { h -> pct(before.map { it[h] }, .25) }, usualHi = hours.map { h -> pct(before.map { it[h] }, .75) })
    }

    /** Your usual running total at [min] minutes, between the hours. */
    fun usualAt(d: Day, min: Int): Double? = d.usual?.let { u -> val h = (min / 60).coerceIn(0, 23); u[h] + (u[h + 1] - u[h]) * (min % 60) / 60.0 }

    /** "If the rest goes as usual": what is done plus what your usual day adds from now on. */
    fun projection(d: Day, nowMin: Int): Double? = d.usual?.let { u -> (d.points.lastOrNull()?.v ?: 0.0) + u[24] - usualAt(d, nowMin)!! }
}
