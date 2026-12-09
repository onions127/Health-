package com.jcwear.coach.domain

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Sleep on the sky (lock plan step 5; boards s2 A, s3, s4 B, SC1): what the page says, as plain values. One night at the top
 * (S2: duration as the hero, the stages with hour lines, time in each stage against your normal, the times check) and the last
 * 30 nights below (S4 B: the sleep line, bedtime and wake as bars with late nights hollow, the score, stages by week). Nights are
 * the days that have a main sleep; [SleepPage.nights] lists them oldest first.
 */
object SleepPage {
    data class Hero(val minutes: Int?, val word: String, val detail: String)
    data class Stage(val name: String, val minutes: Int, val vsNormal: String)
    data class Night(
        val day: DayMetrics, val title: String, val subtitle: String, val span: String, val hero: Hero,
        /** Deep, REM, Light, Awake, with each one against your normal; empty when the band recorded no stages. */
        val stages: List<Stage>,
        /** "Edited by you", "Confirmed by you", or null: the night still asks "Times right?". */
        val labelStatus: String?,
    )

    /** The 30 nights' charts: values per night (oldest first) and what their headers say. */
    data class Trends(
        val nights: List<DayMetrics>,
        val sleepMin: List<Int>, val sleepUsual: Double, val sleepSd: Double, val sleepHeader: String,
        /** The sleep line's scale (S4: the range the nights use), to the half hour, at least 3 h. */
        val sleepLo: Int, val sleepHi: Int,
        /** Falling asleep and waking per night, in minutes from 00:00 of the evening (23:10 = 1390, 06:52 = 1852). */
        val bed: List<Int>, val wake: List<Int>, val late: List<Boolean>, val bedHeader: String,
        /** The clock of the bars: 22:00 → 09:00 (S3), widened to the whole hour when a night starts earlier or ends later. */
        val clockLo: Int, val clockHi: Int,
        val score: List<Int?>, val scoreUsual: Double?, val scoreSd: Double?, val scoreHeader: String,
        val weeks: List<Week>,
        val firstLabel: String,
    )
    /** One week's stage mix: deep, REM, light as shares of time asleep. */
    data class Week(val label: String, val deep: Double, val rem: Double, val light: Double, val nights: List<DayMetrics>) {
        val text get() = "Deep ${(deep * 100).roundToInt()}% · REM ${(rem * 100).roundToInt()}% · Light ${(light * 100).roundToInt()}%"
    }

    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")
    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    /** The nights the page can show: days with a main sleep, oldest first. */
    fun nights(days: List<DayMetrics>): List<DayMetrics> = days.filter { it.sleep != null }

    /** S1's words for the night, from the sleep score. */
    fun word(score: Int?): String = when {
        score == null -> "Night recorded"
        score >= 85 -> "Restful night"; score >= 70 -> "Good night"; score >= 55 -> "Light night"; else -> "Short night"
    }

    fun hm(min: Int) = if (min >= 60) "${min / 60}h ${(min % 60).toString().padStart(2, '0')}m" else "${min}m"

    /** [n] of [nights] (index into [nights]), [newest] the index of last night. */
    fun night(nights: List<DayMetrics>, n: Int, days: List<DayMetrics>): Night {
        val d = nights[n]; val s = d.sleep!!
        val newest = n == nights.lastIndex
        val span = "${s.startTime.format(CLOCK)} – ${s.endTime.format(CLOCK)}"
        val usual = MetricInsights.baseline(Metrics.sleep, days, d.date)?.mean
        val diff = usual?.let { val dm = (s.totalSleepMin - it).roundToInt(); if (dm == 0) "as usual" else "${abs(dm)} min ${if (dm > 0) "more" else "less"} than usual" }
        val detail = listOfNotNull(d.sleepScore?.let { "Score $it" }, diff).joinToString(" · ").ifEmpty { "Your usual after ${MIN_BASELINE_DAYS} nights" }
        val ago = nights.lastIndex - n
        val title = if (newest) "Last night" else d.date.format(DAY)
        val subtitle = if (newest) "${d.date.format(DAY)} · $span" else "${if (ago == 1) "The night before" else "$ago nights ago"} · $span"
        val stages = if (!s.stagesAvailable) emptyList() else {
            // your normal per stage: the mean of the 30 nights before this one that have stages (S2: within 10 min reads "Within normal")
            val before = nights.subList(maxOf(0, n - 30), n).mapNotNull { it.sleep?.takeIf { x -> x.stagesAvailable } }
            fun vs(v: Int, f: (SleepAndReadinessEngine.StitchedSleepSession) -> Int): String {
                if (before.size < MIN_BASELINE_DAYS) return "your normal after ${MIN_BASELINE_DAYS} nights"
                val dv = (v - before.map(f).average()).roundToInt()
                return if (abs(dv) < 10) "Within normal" else "${if (dv > 0) "↑" else "↓"} ${abs(dv)}m vs normal"
            }
            listOf(Stage("Deep", s.deepMin, vs(s.deepMin) { it.deepMin }), Stage("REM", s.remMin, vs(s.remMin) { it.remMin }),
                Stage("Light", s.lightMin, vs(s.lightMin) { it.lightMin }), Stage("Awake", s.awakeMin, vs(s.awakeMin) { it.awakeMin }))
        }
        val status = when { s.provenance == Provenance.EDITED -> "Edited by you"; s.confirmed -> "Confirmed by you"; else -> null }
        return Night(d, title, subtitle, span, Hero(s.totalSleepMin, word(d.sleepScore), detail), stages, status)
    }

    /** Minutes from 00:00 of the evening a sleep began on (falling asleep at 00:40 = 1480). */
    fun eveningMinutes(t: LocalDateTime, evening: LocalDateTime): Int = ChronoUnit.MINUTES.between(evening, t).toInt()

    /** The last 30 nights up to and including last night (S3, S4 B). */
    fun trends(nights: List<DayMetrics>): Trends {
        val ns = nights.takeLast(30)
        val mins = ns.map { it.sleep!!.totalSleepMin }
        val mean = mins.average(); val sd = sd(mins.map(Int::toDouble))
        val evening = { d: DayMetrics -> d.sleep!!.startTime.let { st -> (if (st.hour < 12) st.toLocalDate().minusDays(1) else st.toLocalDate()).atStartOfDay() } }
        val bed = ns.map { eveningMinutes(it.sleep!!.startTime, evening(it)) }
        val wake = ns.map { eveningMinutes(it.sleep!!.endTime, evening(it)) }
        val late = bed.map { it > 24 * 60 }
        val sc = ns.map { it.sleepScore }
        val scV = sc.filterNotNull().map(Int::toDouble)
        val scMean = scV.takeIf { it.isNotEmpty() }?.average()
        val weeks = (3 downTo 0).mapNotNull { w ->
            val wk = ns.subList(maxOf(0, ns.size - 7 * (w + 1)), maxOf(0, ns.size - 7 * w)).filter { it.sleep!!.stagesAvailable }
            if (wk.isEmpty()) return@mapNotNull null
            val t = listOf(wk.sumOf { it.sleep!!.deepMin }, wk.sumOf { it.sleep!!.remMin }, wk.sumOf { it.sleep!!.lightMin }).map(Int::toDouble)
            val all = t.sum().coerceAtLeast(1.0)
            Week("Week to ${wk.last().date.format(SHORT)}", t[0] / all, t[1] / all, t[2] / all, wk)
        }
        var lo = Math.floorDiv(mins.min() - 10, 30) * 30; var hi = -Math.floorDiv(-(mins.max() + 10), 30) * 30
        while (hi - lo < 180) { if ((hi - lo) % 60 == 0) hi += 30 else lo -= 30 }
        val cLo = minOf(22 * 60, Math.floorDiv(bed.min(), 60) * 60); val cHi = maxOf(33 * 60, -Math.floorDiv(-wake.max(), 60) * 60)
        return Trends(
            ns, mins, mean, sd, "usual ${hm(mean.roundToInt())} · band = your normal", lo, hi,
            bed, wake, late, "hollow = asleep after midnight (${late.count { it }})", cLo, cHi,
            sc, scMean, scV.takeIf { it.isNotEmpty() }?.let(::sd), scMean?.let { "usual ${it.roundToInt()}" } ?: "",
            weeks, ns.first().date.format(SHORT),
        )
    }

    /** TalkBack's one line per chart (S3: the charts themselves are hidden from it). */
    fun summaries(t: Trends): List<String> = listOf(
        "Sleep, last ${t.nights.size} nights: ${t.sleepHeader.substringBefore(" ·")}, last night ${hm(t.sleepMin.last())}.",
        "Bedtime and wake: asleep after midnight on ${t.late.count { it }} of ${t.nights.size} nights.",
        "Sleep score: ${t.scoreHeader}${t.score.last()?.let { ", last night $it" } ?: ""}.",
    ) + t.weeks.map { "${it.label}: ${it.text}." }

    private fun sd(v: List<Double>): Double { val m = v.average(); return sqrt(v.sumOf { (it - m) * (it - m) } / v.size) }
}
