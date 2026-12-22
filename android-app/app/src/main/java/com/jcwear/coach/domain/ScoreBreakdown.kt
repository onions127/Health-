package com.jcwear.coach.domain

import kotlin.math.roundToInt

enum class PartUnit { PERCENT, POINTS }

/** One input of a score: contributes weight × value. PERCENT parts are 0-100 values with a % weight. */
data class ScorePart(
    val label: String, val weight: Double, val value: Double, val unit: PartUnit = PartUnit.PERCENT,
    /** R4: the plain comparison behind the value ("Resting HR 58, your average 55"). */
    val detail: String? = null,
    /** False for a part with no data that day: shown greyed, weight 0, left out of the score. */
    val counted: Boolean = true
) {
    val points: Double get() = weight * value
}

/** A score and the parts it is made of, so the "how is this calculated" sheet can never disagree with the number. */
data class ScoreBreakdown(
    val parts: List<ScorePart>, val cap: Int? = null, val basis: String,
    /** R4: Readiness divides by the sum of the weights that are present, and never shows below 1. */
    val divisor: Double = 1.0, val floor: Int = 0
) {
    val score: Int get() = (parts.sumOf { it.points } / divisor).roundToInt().coerceIn(floor, cap ?: 100)

    /**
     * Whole points per part that always add up to [score] (largest remainder); null for parts that are not counted.
     */
    fun shownPoints(): List<Int?> {
        val exact = parts.map { if (it.counted) it.points / divisor else null }
        val total = exact.filterNotNull().sum()
        val scaled = exact.map { e -> e?.let { if (total > 0.0) it * score / total else 0.0 } }
        val floors = scaled.map { it?.let { v -> kotlin.math.floor(v).toInt() } }
        var left = score - floors.filterNotNull().sum()
        val order = scaled.indices.filter { scaled[it] != null }.sortedByDescending { scaled[it]!! - floors[it]!! }
        val out = floors.toMutableList()
        for (i in order) { if (left <= 0) break; out[i] = out[i]!! + 1; left-- }
        return out
    }
}

const val MIN_READINESS_BASE_DAYS = 3

/**
 * R4: Readiness and its parts. Null without HRV, resting HR and both averages.
 * Sleep and vitals count when present; the weights that are present are scaled up to 100%.
 * [hrvNote] labels an HRV that is not the overnight average ("morning check").
 */
fun readinessParts(
    hrv: Double?, rhr: Double?, hrvBase: Double?, rhrBase: Double?,
    sleepScore: Int?, spo2: Double?, tempDelta: Double?, hrvNote: String? = null,
    /** CK1: the morning's felt overall and soreness, 0-100 ([CheckIn.feelValue]); a 15% part when answered. */
    feel: Double? = null,
    /** CK2: feeling sick caps readiness ([CheckIn.readinessCap]); [feelDetail] says what was answered. */
    cap: Int? = null, feelDetail: String? = null
): ScoreBreakdown? {
    if (hrv == null || rhr == null || hrvBase == null || rhrBase == null) return null
    val parts = mutableListOf(
        ScorePart(
            "HRV vs your average", 0.40, (75.0 + (hrv / hrvBase.coerceAtLeast(1.0) - 1.0) * 125.0).coerceIn(20.0, 100.0),
            detail = "HRV ${hrv.roundToInt()} ms${hrvNote?.let { " ($it)" } ?: ""} vs your ${hrvBase.roundToInt()} ms"
        ),
        ScorePart(
            "Resting HR vs your average", 0.25, (78.0 + (rhrBase - rhr) * 4.5).coerceIn(20.0, 100.0),
            detail = "Resting HR ${rhr.roundToInt()}, your average ${rhrBase.roundToInt()}"
        )
    )
    parts += if (sleepScore != null) ScorePart("Sleep", 0.25, sleepScore.toDouble(), detail = "Sleep score $sleepScore")
    else ScorePart("Sleep", 0.0, 0.0, counted = false)
    parts += if (spo2 != null || tempDelta != null) {
        val tempFar = tempDelta != null && kotlin.math.abs(tempDelta) > 0.5
        val penalty = (if (tempFar) 25.0 else 0.0) + (if (spo2 != null && spo2 < 95.0) (95.0 - spo2) * 8.0 else 0.0)
        ScorePart(
            "Blood oxygen and skin temp", 0.10, (95.0 - penalty).coerceIn(20.0, 100.0),
            detail = listOfNotNull(
                spo2?.let { "SpO₂ ${it.roundToInt()}%" + if (it < 95.0) " (below 95%)" else "" },
                tempDelta?.let { if (tempFar) "skin temp far from your average" else "skin temp near your average" }
            ).joinToString(" · ")
        )
    } else ScorePart("Blood oxygen and skin temp", 0.0, 0.0, counted = false)
    parts += if (feel != null) ScorePart("How you feel", 0.15, feel, detail = feelDetail ?: "Your morning check-in")
    else ScorePart("How you feel", 0.0, 0.0, counted = false)
    return ScoreBreakdown(
        parts, basis = "HRV, resting HR, sleep and vitals" + (cap?.let { " · capped at $it while you feel sick" } ?: ""),
        divisor = parts.filter { it.counted }.sumOf { it.weight }, floor = 1, cap = cap
    )
}

/** What stands in for the Readiness sheet link when there is no score; null when there is one. */
fun readinessMissingLine(day: DayMetrics, days: List<DayMetrics>): String? {
    if (day.readinessParts != null) return null
    if (day.scoreHrvMs == null || day.rhrBpm == null) return "No HRV or resting HR for this day"
    val prior = days.filter { it.date.isBefore(day.date) && !it.date.isBefore(day.date.minusDays(30)) }
    val n = minOf(prior.count { it.hrvMs != null }, prior.count { it.rhrBpm != null })
    return "Building your average · $n of $MIN_READINESS_BASE_DAYS nights"
}

/** The breakdown behind a score metric on [day]; null for metrics that have none. */
fun partsFor(metricId: String, day: DayMetrics): ScoreBreakdown? = when (metricId) {
    "daily" -> day.dailyParts
    "recovery" -> day.recoveryParts
    "readiness" -> day.readinessParts
    "sleepScore" -> day.sleepParts
    else -> null
}

/**
 * Recovery against your last 30 days (SR2, 2026-12-14; was 0.92 × HRV + 0.72 × (90 − RHR), which scored a resting HR
 * 11 over normal 98): 70 + 12 × HRV z (ln HRV, SD at least 0.08) − 8 × resting HR z (SD at least 2 bpm).
 * [prior] = (HRV, resting HR) of the days before; null under [MIN_READINESS_BASE_DAYS]. Same as scores.js `recovery`.
 */
fun recoveryParts(hrv: Double, rhr: Double, prior: List<Pair<Double, Double>>): ScoreBreakdown? {
    if (prior.size < MIN_READINESS_BASE_DAYS) return null
    fun meanSd(v: List<Double>): Pair<Double, Double> { val m = v.average(); return m to kotlin.math.sqrt(v.sumOf { (it - m) * (it - m) } / v.size) }
    val (mh, sh) = meanSd(prior.map { kotlin.math.ln(it.first) })
    val (mr, sr) = meanSd(prior.map { it.second })
    val hrvPts = 12 * (kotlin.math.ln(hrv) - mh) / maxOf(sh, 0.08)
    val rhrPts = -8 * (rhr - mr) / maxOf(sr, 2.0)
    return ScoreBreakdown(
        listOf(
            ScorePart("Your normal day", 1.0, 70.0, PartUnit.POINTS),
            ScorePart("HRV ${hrv.roundToInt()} ms", 1.0, hrvPts, PartUnit.POINTS, detail = "your average ${kotlin.math.exp(mh).roundToInt()} ms"),
            ScorePart("Resting HR ${rhr.roundToInt()}", 1.0, rhrPts, PartUnit.POINTS, detail = "your average ${mr.roundToInt()}")
        ),
        basis = "HRV and resting HR against your last ${prior.size} days"
    )
}

fun dailyParts(readiness: Int, sleepScore: Int, strain100: Int) = ScoreBreakdown(
    listOf(
        ScorePart("Readiness", 0.42, readiness.toDouble()),
        ScorePart("Sleep", 0.36, sleepScore.toDouble()),
        ScorePart("Strain", 0.22, strain100.toDouble())
    ),
    basis = "Readiness, sleep and strain"
)

/** CK1: the morning's felt sleep quality (0-100) as a 20% part; the band's parts share the other 80%. Unchanged without it. */
fun ScoreBreakdown.withSleepFelt(felt: Double?, word: String? = null): ScoreBreakdown = if (felt == null) this else copy(
    parts = parts.map { it.copy(weight = it.weight * 0.8) } + ScorePart("How you slept", 0.20, felt, detail = word?.let { "You said: $it" } ?: "Your morning check-in")
)
