package com.jcwear.coach.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A metric's page on the sky (lock plan step 5; boards md1 A, md2, md3, md4, BD1, BD7): the words, as plain values. The hero is
 * today's value (the latest entry for weight), its word in the sky ink (BD2: colour only on the glass) and a detail line with your
 * normal; the chart card, the average and, for the scores, how today's number is made come from the shipped helpers.
 */
object MetricPage {
    data class Hero(val number: String, val unit: String?, val word: String, val detail: String)
    data class Note(val title: String, val body: String)

    /** The line under the page's title (md2–md4). */
    fun subtitle(def: MetricDef): String = when (def.id) {
        "hrv" -> "Heart rate variability"; "rhr" -> "Resting heart rate, overnight"; "readiness" -> "From your body this morning"
        "recovery" -> "From today's HRV and resting HR"; "daily" -> "Your day in one number"; "sleepScore" -> "Last night"
        "sleep" -> "Time asleep"; "steps" -> "Against your own pace"; "spo2" -> "SpO₂, overnight"
        "skinTemp" -> "At night, on the wrist"; "strain" -> "Your load today"; "weight" -> "Your entries"; else -> ""
    }

    /** A value split into the number and its unit at half size ("64" "ms", "5,370" "steps", "+0.1" "°C"). */
    fun parts(def: MetricDef, v: Double, units: UnitSystem): Pair<String, String?> = when {
        def.id == "sleep" -> def.format(v, units) to null
        def.id == "steps" -> def.format(v, units) to "steps"
        def.id == "skinTemp" -> Units.tempDiff(v, units) to Units.tempUnit(units)
        def.id == "weight" -> Units.weightNumber(v, units) to Units.weightUnit(units)
        def.unit == "%" -> String.format(Locale.US, "%.${def.decimals}f", v) to "%"
        def.unit.isEmpty() -> def.format(v, units) to null
        else -> String.format(Locale.US, "%.${def.decimals}f", v) to def.unit
    }

    /** "54–64 ms", "76–90", "96–98%". */
    fun band(def: MetricDef, b: Pair<Double, Double>, units: UnitSystem): String {
        val (lo, u) = parts(def, b.first, units); val hi = parts(def, b.second, units).first
        return "$lo–$hi" + when (u) { null -> ""; "%" -> "%"; else -> " $u" }
    }

    private fun dayFrac(h: Double) = min(1.0, max(.05, (h - 7) / 14))

    fun hero(def: MetricDef, days: List<DayMetrics>, hour: Double, units: UnitSystem = UnitSystem.SI): Hero {
        val day = days.last()
        if (def == Metrics.weight) {
            val latest = days.lastOrNull { it.weightKg != null } ?: return Hero("—", null, "No entry yet", "Log your weight to start the line")
            val (n, u) = parts(def, latest.weightKg!!, units)
            return Hero(n, u, weightChangeText(days, units) ?: "Your latest entry", "Latest · ${if (latest.date == day.date) "today" else dayMonth(latest.date)}")
        }
        val v = if (def == Metrics.hrv) day.scoreHrvMs else def.extract(day)
        val base = MetricInsights.baseline(def, days, day.date)
        val (n, u) = v?.let { parts(def, it, units) } ?: ("—" to null)
        if (def == Metrics.skinTemp) {
            val word = when { v == null -> "No reading last night"; base == null -> "Learning your average"
                MetricInsights.status(def, v, base) == Status.NORMAL -> "Near your average"; v > 0 -> "↑ Above your average"; else -> "↓ Below your average" }
            val detail = if (day.skinTempC != null && day.skinTempBaseC != null) "${Units.temp(day.skinTempC, units)} vs your average ${Units.tempNumber(day.skinTempBaseC, units)}"
                else "Your average after a few nights"
            return Hero(n, u, word, detail)
        }
        val row = TrendsPage.row(def, days, hour, units)
        val word = when { v == null -> "No data yet today"; row.band == null -> "Learning your normal"; row.dir == 0 -> if (def == Metrics.steps) "On pace" else "Within normal"
            else -> "${if (row.dir > 0) "↑" else "↓"} ${row.word}" }
        if (def == Metrics.steps && base != null) {
            val usual = (base.mean * dayFrac(hour) / 100).roundToInt() * 100
            val full = String.format(Locale.US, "%,d", (base.mean / 100).roundToInt() * 100)
            val detail = when {
                dayFrac(hour) >= 1 -> "Your usual day $full"
                usual < 500 -> "Your day is starting · A full day is usually $full"
                v == null -> "Usually ${String.format(Locale.US, "%,d", usual)} by now"
                else -> { val d = (v - usual).roundToInt()
                    "Usually ${String.format(Locale.US, "%,d", usual)} by now · ${String.format(Locale.US, "%,d", abs(d))} ${if (d >= 0) "ahead" else "behind"}" }
            }
            return Hero(n, u, word, detail)
        }
        val prefix = when (def.id) {
            "daily" -> "Today so far"; "spo2" -> "Last night"
            "sleepScore" -> day.sleepMin?.let { "${SleepPage.hm(it)} asleep" } ?: "Last night"
            else -> "Today"
        }
        return Hero(n, u, word, "$prefix · " + (row.band?.let { "your normal ${band(def, it, units)}" } ?: "your normal after $MIN_BASELINE_DAYS days"))
    }

    /** The average card for a range: its title, its line and the value. */
    fun average(def: MetricDef, days: List<DayMetrics>, range: String, units: UnitSystem = UnitSystem.SI): Triple<String, String, String> {
        val n = when (range) { "Week" -> 7; "Month" -> 30; "3M" -> 90; else -> 365 }
        val slice = days.takeLast(n)
        val vals = slice.mapNotNull(def.extract)
        val title = when (range) { "Week" -> "7-day average"; "Month" -> "30-day average"; "3M" -> "90-day average"; else -> "Average this year" }
        val first = slice.firstOrNull { def.extract(it) != null }?.date
        val line = if (def == Metrics.weight) "${vals.size} ${if (vals.size == 1) "entry" else "entries"} · used for calories"
            else "${vals.size} days with data" + if (range == "Year" && first != null) ", since ${dayMonth(first)}" else ""
        return Triple(title, line, vals.takeIf { it.isNotEmpty() }?.let { def.format(it.average(), units) } ?: "—")
    }

    /** A card after the chart for the metrics that need one (md3, md4). */
    fun note(def: MetricDef): Note? = when (def.id) {
        "skinTemp" -> Note("Not core body temperature", "It moves with the room and the bedding. If it rises together with your resting heart rate, it can be the start of an illness: the sky turns hazy then.")
        "spo2" -> Note("About blood oxygen", "Read from the wrist while you sleep. A loose band can read low for a night; if it stays under 95%, talk to a doctor.")
        "recovery" -> Note("Recovery and readiness", "Recovery reads today's numbers as they are. Readiness compares them with your own averages and adds sleep, so the two can differ.")
        "daily" -> Note("Still adding up", "Strain adds as the day goes on, so the score can still rise.")
        else -> null
    }
}
