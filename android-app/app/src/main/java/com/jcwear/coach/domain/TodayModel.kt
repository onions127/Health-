package com.jcwear.coach.domain

import com.jcwear.coach.domain.sky.BodyInputs
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Today on the sky (lock plan step 5; boards wt1, mc2, LT1, BD6, FW1, VP1, UH1): what the screen says, as plain values. The screen
 * only lays it out; every word and number comes from here, so it is tested without a device.
 */
data class TodayModel(
    val date: String,
    /** Under the date: the morning check (done / not done) or, in the first week, "Day N with your band". */
    val headerLine: String, val headerCheckDone: Boolean,
    val hero: Hero,
    /** The card on the lip (one at most): a failed sync, likely illness, or the morning check not done yet. */
    val lip: Lip?,
    val week: List<Pair<String, String>>,
    val sleep: Tile, val steps: Tile, val hrv: Tile, val daily: Tile,
    /** The day number with the band (1 on the first day with data). */
    val bandDay: Int,
    /** The weight card (TD2): the latest entry up to this day, kg, and when ("today", "yesterday", "3 days ago"). */
    val weightKg: Double? = null, val weightWhen: String = "No entry yet",
) {
    data class Hero(val number: String, val word: String, val detail: String)
    enum class LipKind { SYNC, ILLNESS, CHECK }
    data class Lip(val kind: LipKind, val title: String, val line: String, val action: String)
    /** [tone]: +1 good (green), -1 bad (red), 0 none: only outside your normal, and the word says which (TR2). */
    data class Tile(val label: String, val value: String, val sub: String?, val sub2: String? = null, val tone: Int = 0)
}

object TodayModels {
    private val DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val DOW = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
    private val SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private fun hm(min: Int) = "${min / 60}h ${(min % 60).toString().padStart(2, '0')}m"

    /** The hero's word for a readiness (the boards): Ready, Steady, Take it easy, Rest. */
    fun word(r: Int) = when { r >= 80 -> "Ready"; r >= 65 -> "Steady"; r >= 50 -> "Take it easy"; else -> "Rest" }

    /** "2 above your normal 81" (data.js vsNormal). */
    fun vsNormal(r: Int, normal: Int): String { val d = r - normal
        return if (d == 0) "at your normal $normal" else "${abs(d)} ${if (d > 0) "above" else "below"} your normal $normal" }

    private fun usual(def: MetricDef, days: List<DayMetrics>, date: LocalDate) = MetricInsights.baseline(def, days, date)


    /**
     * @param hour the clock, for the steps pace. @param syncFailed the sync pill's text when the last sync failed.
     * @param check today's morning check if done (the stored one, or the one just saved).
     */
    /** @param lookingBackFrom today's date when [days] ends on a past day opened from the Calendar (BD4): the words turn to the past. */
    fun today(days: List<DayMetrics>, hour: Double, check: MorningCheck?, syncFailed: String?, zone: ZoneId = ZoneId.systemDefault(),
              lookingBackFrom: LocalDate? = null): TodayModel {
        val past = lookingBackFrom != null
        val day = days.last(); val date = day.date
        val first = days.firstOrNull { it.hasData }?.date
        val bandDay = if (first == null) 1 else (date.toEpochDay() - first.toEpochDay() + 1).toInt().coerceAtLeast(1)
        val firstWeek = bandDay < CoachRules.FirstWeek.normal

        // hero (2026-11-19; FW1 A for the days without a readiness)
        val r = day.readiness
        val normal = usual(Metrics.readiness, days, date)?.mean?.roundToInt()
        val hero = when {
            // past the first week a missing readiness is a missing night, not "getting to know you" (BD4's past days)
            r == null && bandDay > CoachRules.FirstWeek.normal -> TodayModel.Hero("—", "No readiness",
                if (past) "The band had no HRV or resting HR that night" else "Waiting for last night's HRV and resting HR")
            r == null -> TodayModel.Hero("Day $bandDay", "Getting to know you",
                "Readiness from day ${CoachRules.FirstWeek.readiness} · after 3 nights")
            normal == null -> TodayModel.Hero("$r", word(r), "Readiness · your normal from day 11")
            else -> TodayModel.Hero("$r", word(r), "Readiness · ${vsNormal(r, normal)}")
        }

        // header line: the check (MC2, BD6), the first week (FW1)
        val hrvShown = day.scoreHrvMs?.roundToInt()
        val header = when {
            past -> CalendarPage.lookingBack(date, lookingBackFrom!!) to false
            // MK1: "Check", not "Morning check", so the line fits one line beside Log weight on a 360 dp phone; "~" marks an estimate
            check != null -> "Check ${java.time.Instant.ofEpochMilli(check.measuredAtMs).atZone(zone).format(HM)} · HRV ${if (check.estimated) "~" else ""}${check.rmssdMs.roundToInt()} ms" to true
            firstWeek -> "Day $bandDay with your band" to false
            else -> "Morning check not done" to false
        }

        // the card on the lip (UH1 sync, VP1 illness, MC2 the check); one at most, in that order
        val rhrUsual = usual(Metrics.rhr, days, date)?.mean
        val ill = day.skinTempDeltaC != null && day.rhrBpm != null && rhrUsual != null &&
            day.skinTempDeltaC >= com.jcwear.coach.domain.sky.BodySky.T.illSkin && day.rhrBpm - rhrUsual >= com.jcwear.coach.domain.sky.BodySky.T.illRhr
        val lip = when {
            past && !ill -> null   // a past day keeps only what it was (BD4)
            syncFailed != null && !past -> TodayModel.Lip(TodayModel.LipKind.SYNC, syncFailed, "Keep the band near the phone", "Retry")
            ill -> TodayModel.Lip(TodayModel.LipKind.ILLNESS, if (past) "Skin temp and resting HR were up" else "Your body may be fighting something",
                "Skin +${String.format(Locale.US, "%.1f", day.skinTempDeltaC)} °C · resting HR ${(day.rhrBpm!! - rhrUsual!!).roundToInt()} above usual", "Why")
            check == null && day.hasData && hour < 12 -> TodayModel.Lip(TodayModel.LipKind.CHECK, "Morning check", "60 s lying still · updates readiness", "Begin")
            else -> null
        }

        // the week strip: the last seven days, "—" where there is no readiness (FW1)
        val week = (6 downTo 0).map { k -> val d = date.minusDays(k.toLong())
            (if (k == 0) (if (past) d.format(SHORT) else "Today") else d.format(DOW)) to (days.firstOrNull { it.date == d }?.readiness?.toString() ?: "—") }

        // tiles
        val sleepUsual = usual(Metrics.sleep, days, date)?.mean
        val sleepMin = day.sleepMin
        val sleepSub = when {
            sleepMin == null -> "no night recorded"
            sleepUsual == null -> if (bandDay <= 1) "your first night" else "your usual from day ${CoachRules.FirstWeek.normal}"
            else -> { val dm = (sleepMin - sleepUsual).roundToInt()
                if (dm == 0) "as usual" else "${abs(dm)} min ${if (dm > 0) "more" else "less"} than usual" }
        }
        val sleep = TodayModel.Tile("Sleep", sleepMin?.let(::hm) ?: "—", day.sleepScore?.let { "Score $it" }, if (past) "the night before" else sleepSub)
        val stepsUsual = usual(Metrics.steps, days, date)?.mean
        val stepsSub = when {
            day.steps == null -> null
            past -> "full day"
            stepsUsual == null -> "learning your day"
            else -> { val p = day.steps / max(1.0, StepsPace.usualBy(StepsPace.usualCurve(days, date), hour, stepsUsual))
                if (p >= CoachRules.T.ahead) "ahead of pace" else if (p < CoachRules.T.behind) "behind pace" else "on pace" }
        }
        val steps = TodayModel.Tile("Steps", day.steps?.let { String.format(Locale.US, "%,d", it) } ?: "0", stepsSub)
        // HRV against your normal (the user, 2026-11-28): above it green, below it red, inside it no colour, the word always there
        val hrvStatus = hrvShown?.let { v -> usual(Metrics.hrv, days, date)?.let { MetricInsights.status(Metrics.hrv, v.toDouble(), it) } }
        val hrv = TodayModel.Tile("HRV", hrvShown?.let { "$it ms" } ?: "—", when {
            hrvShown == null -> null
            hrvStatus == Status.GOOD -> "above normal"; hrvStatus == Status.BAD -> "below normal"
            day.morningRmssdMs != null -> "morning check"; else -> "overnight" },
            tone = when (hrvStatus) { Status.GOOD -> 1; Status.BAD -> -1; else -> 0 })
        val daily = TodayModel.Tile("Daily score", day.daily?.toString() ?: "—", if (past) null else "so far today")

        val w = days.lastOrNull { it.weightKg != null }
        val weightWhen = when (val n = w?.let { (date.toEpochDay() - it.date.toEpochDay()).toInt() }) {
            null -> "No entry yet"; 0 -> if (past) "that day" else "today"; 1 -> if (past) "the day before" else "yesterday"
            else -> "$n days ${if (past) "before" else "ago"}" }
        return TodayModel(date.format(DATE), header.first, header.second, hero, lip, week, sleep, steps, hrv, daily, bandDay, w?.weightKg, weightWhen)
    }

    /** The body the sky is drawn from (BodySky's inputs) for [date], with "your normal" as the app shows it. */
    fun bodyInputs(days: List<DayMetrics>, date: LocalDate = days.last().date): BodyInputs {
        val day = days.last { !it.date.isAfter(date) }
        val hrv = usual(Metrics.hrv, days, date)
        return BodyInputs(
            readiness = day.readiness?.toDouble(), readinessUsual = usual(Metrics.readiness, days, date)?.mean,
            sleepScore = day.sleepScore?.toDouble(), sleepMin = day.sleepMin?.toDouble(), sleepUsual = whole(usual(Metrics.sleep, days, date)?.mean),
            hrv = day.scoreHrvMs?.roundToInt()?.toDouble(), hrvMin = hrv?.low?.roundToInt()?.toDouble(), hrvMax = hrv?.high?.roundToInt()?.toDouble(),
            steps = day.steps?.toDouble(), stepsUsual = whole(usual(Metrics.steps, days, date)?.mean), stepsCurve = StepsPace.usualCurve(days, date),
            strain = day.strain100?.toDouble(), strainUsual = whole(usual(Metrics.strain, days, date)?.mean),
            skinTemp = day.skinTempDeltaC, rhr = day.rhrBpm, rhrUsual = whole(usual(Metrics.rhr, days, date)?.mean),
            onsetUsual = usualOnset(days, date), nights = mainOnsets(days, date).size,
        )
    }

    /** The usuals as whole numbers, as the prototype's bodies hold them (data.js): Coach prints them ("your usual 71", not 71.2). */
    private fun whole(x: Double?) = x?.let { Math.round(it).toDouble() }

    private fun mainOnsets(days: List<DayMetrics>, date: LocalDate) = days.filter { !it.date.isAfter(date) }
        .mapNotNull { d -> d.sleep?.takeIf { SleepAndReadinessEngine.isMainSleepCandidate(it) }?.startTime }

    /**
     * Your usual bedtime for Coach's night read (CR1, FW1), in minutes from noon: the median onset of the last 14 main sleeps up
     * to [date] (last night included), from 5 nights on (`BedtimeReminder.MIN_TRUSTED`, FW1's "a usual bedtime after 5 nights").
     */
    fun usualOnset(days: List<DayMetrics>, date: LocalDate): Double? {
        val m = mainOnsets(days, date).takeLast(14).map { SleepAndReadinessEngine.minutesFromNoon(it.toLocalTime()).toDouble() }.sorted()
        if (m.size < CoachRules.FirstWeek.bedtime) return null
        return if (m.size % 2 == 1) m[m.size / 2] else (m[m.size / 2 - 1] + m[m.size / 2]) / 2
    }
}
