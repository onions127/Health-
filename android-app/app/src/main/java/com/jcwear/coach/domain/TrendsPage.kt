package com.jcwear.coach.domain

import com.jcwear.coach.domain.sky.BodySky
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Trends on the sky (lock plan step 5; boards tr1 A, tr2, BD1, BD2): what the page says, as plain values. The hero counts the
 * numbers within your normal ("5 of 8"), its line says which are better than usual and which need a look, or names the body's
 * pattern on a haze or likely-illness day; the list on the glass has one row per metric with today's value, the word when it is
 * outside your normal ("↑ Above normal", "Ahead of your pace") and the last 30 days with your normal as a band.
 */
object TrendsPage {
    /** Good or bad for you when outside your normal (TR2); FLAT = neither (strain), the word only, in the ink. */
    enum class Tone { GOOD, BAD, FLAT }

    data class Row(
        val id: String, val label: String,
        /** Today's value as the row shows it ("57 ms", "8,420 so far"); "—" without one. */
        val text: String,
        /** +1 above your normal (or ahead of your pace), -1 below, 0 within or not judged. */
        val dir: Int,
        /** "Above normal", "Ahead of your pace", …; empty when within. */
        val word: String,
        val tone: Tone?,
        /** The last 30 days, oldest first (null = no value that day); steps' today is the day's projection at this pace. */
        val series: List<Double?>,
        /** Your normal as the band shows it; null while it is still being learnt. */
        val band: Pair<Double, Double>?,
        /** Building the normal: "Learning · 3 of 7 days" (days with a value in the 30 before). */
        val learning: String? = null,
    ) {
        val judged get() = band != null && series.lastOrNull() != null
    }

    data class Hero(val number: String, val of: String?, val word: String, val detail: String)
    data class Page(val hero: Hero, val rows: List<Row>)

    /** Good / bad by direction, [above, below] (TR2): 1 good, -1 bad, 0 neither. */
    private val SENSE = mapOf(
        "hrv" to (1 to -1), "rhr" to (-1 to 1), "sleep" to (1 to -1), "readiness" to (1 to -1), "steps" to (1 to -1),
        "strain" to (0 to 0), "spo2" to (0 to -1), "skinTemp" to (-1 to 0),
        // the metric pages (MD3, MD4): the other scores read like readiness
        "daily" to (1 to -1), "recovery" to (1 to -1), "sleepScore" to (1 to -1),
    )
    val METRICS = listOf(Metrics.hrv, Metrics.rhr, Metrics.sleep, Metrics.readiness, Metrics.steps, Metrics.strain, Metrics.spo2, Metrics.skinTemp)

    const val ILL = "Skin temp and resting HR are both up: your body may be fighting something"
    const val HAZE = "Skin temp and resting HR are a little up: your body is under some load"


    /** Today's value: HRV is the score's (the morning check when done, else the night's), as Today's tile shows it. */
    private fun todayValue(def: MetricDef, d: DayMetrics) = if (def == Metrics.hrv) d.scoreHrvMs else def.extract(d)

    fun page(days: List<DayMetrics>, hour: Double, units: UnitSystem = UnitSystem.SI): Page {
        val rows = METRICS.map { row(it, days, hour, units) }
        return Page(hero(days, rows), rows)
    }

    fun row(def: MetricDef, days: List<DayMetrics>, hour: Double, units: UnitSystem = UnitSystem.SI): Row {
        val day = days.last(); val date = day.date
        val last30 = days.takeLast(30)
        val v = todayValue(def, day)
        val series = last30.dropLast(1).map(def.extract).toMutableList<Double?>().apply { add(v) }
        val base = MetricInsights.baseline(def, days, date)
        val label = def.label
        if (base == null) {
            val n = MetricInsights.baselineDays(def, days, date)
            return Row(def.id, label, v?.let { text(def, it, hour, units) } ?: "—", 0, "", null, series, null,
                "Learning · $n of $MIN_BASELINE_DAYS days")
        }
        val band = base.band(def).let { (lo, hi) -> MetricInsights.shown(def, lo) to MetricInsights.shown(def, hi) }
        if (v == null) return Row(def.id, label, "—", 0, "", null, series, band)
        var dir: Int; var word: String
        if (def == Metrics.steps) {
            // judged against your usual pace for the hour (brief rule; one threshold with BodySky and Coach, BD4)
            val pace = StepsPace.line(hour)   // the words: "so far" until 21:00
            val usualNow = StepsPace.usualBy(StepsPace.usualCurve(days, date), hour, base.mean)
            val p = v / max(1.0, usualNow)
            dir = if (p >= CoachRules.T.ahead) 1 else if (p < CoachRules.T.behind) -1 else 0
            word = if (pace < 1) (if (dir > 0) "Ahead of your pace" else if (dir < 0) "Behind your pace" else "")
            else (if (dir > 0) "Above your usual" else if (dir < 0) "Below your usual" else "")
            series[series.lastIndex] = v + max(0.0, base.mean - usualNow)   // the rest of today as usual
        } else {
            val st = MetricInsights.status(def, v, base)
            dir = if (st == Status.NORMAL) 0 else if (def.direction == Direction.CLOSER_TO_ZERO_IS_BETTER) (if (v > 0) 1 else -1) else (if (v > base.mean) 1 else -1)
            word = if (dir > 0) "Above normal" else if (dir < 0) "Below normal" else ""
        }
        val sense = if (dir == 0) 0 else SENSE.getValue(def.id).let { if (dir > 0) it.first else it.second }
        val tone = if (dir == 0) null else if (sense > 0) Tone.GOOD else if (sense < 0) Tone.BAD else Tone.FLAT
        return Row(def.id, label, text(def, v, hour, units), dir, word, tone, series, band)
    }

    private fun text(def: MetricDef, v: Double, hour: Double, units: UnitSystem) =
        def.format(v, units) + if (def == Metrics.steps && StepsPace.line(hour) < 1) " so far" else ""

    /** "A, B and C". */
    private fun list(a: List<String>) = if (a.size < 2) a.joinToString() else a.dropLast(1).joinToString(", ") + " and " + a.last()

    fun hero(days: List<DayMetrics>, rows: List<Row>): Hero {
        val day = days.last()
        val first = days.firstOrNull { it.hasData }?.date
        val bandDay = if (first == null) 1 else (day.date.toEpochDay() - first.toEpochDay() + 1).toInt().coerceAtLeast(1)
        val judged = rows.filter { it.judged }
        // FW1: before any number has its normal the page says the day and when the normals come
        if (judged.isEmpty()) return Hero("Day $bandDay", null, "Learning your normal", "Each number gets its normal after $MIN_BASELINE_DAYS days")
        val outs = judged.filter { it.dir != 0 }
        val good = outs.filter { it.tone == Tone.GOOD }.map { it.label }
        val bad = outs.filter { it.tone == Tone.BAD }.map { it.label }
        val flat = outs.filter { it.tone == Tone.FLAT }
        // BD1, BD2: on a haze or likely-illness day the line names the pattern (BodySky's thresholds, its whole-number usual)
        val rhrUsual = MetricInsights.baseline(Metrics.rhr, days, day.date)?.mean?.roundToInt()
        val dR = if (day.rhrBpm != null && rhrUsual != null) day.rhrBpm - rhrUsual else null
        val skin = day.skinTempDeltaC
        val pattern = when {
            skin == null || dR == null -> null
            skin >= BodySky.T.illSkin && dR >= BodySky.T.illRhr -> ILL
            skin >= BodySky.T.hazeSkin && dR >= BodySky.T.hazeRhr -> HAZE
            else -> null
        }
        val detail = pattern ?: when {
            outs.isEmpty() -> "Everything is where it usually is"
            good.isEmpty() && bad.isEmpty() -> flat.joinToString(". ") { "${it.label} is ${if (it.dir > 0) "higher" else "lower"} than usual" }
            else -> listOfNotNull(
                good.takeIf { it.isNotEmpty() }?.let { "${list(it)} ${if (it.size > 1) "are" else "is"} better than usual" },
                bad.takeIf { it.isNotEmpty() }?.let { if (it.size > 3) "${it.size} numbers need a look today" else "${list(it)} ${if (it.size > 1) "need" else "needs"} a look" },
            ).joinToString(". ")
        }
        return Hero("${judged.size - outs.size}", "of ${judged.size}", "within your normal", detail)
    }

    /** What TalkBack reads for a row (its chart is hidden): "HRV, 57 ms, above normal, good for you". */
    fun spoken(r: Row): String = buildString {
        append(r.label); append(", "); append(r.text)
        if (r.word.isNotEmpty()) { append(", "); append(r.word.lowercase()) }
        when (r.tone) { Tone.GOOD -> append(", good for you"); Tone.BAD -> append(", worth a look"); else -> {} }
        if (r.judged && r.dir == 0) append(", within your normal")
        r.learning?.let { append(". "); append(it) }
    }
}
