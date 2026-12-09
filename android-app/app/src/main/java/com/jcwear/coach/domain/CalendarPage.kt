package com.jcwear.coach.domain

import com.jcwear.coach.domain.sky.BodySky
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The Calendar on the sky (boards md1, BD1, BD4): a month sheet over Trends where each day carries its sky as a glyph, from its
 * body as the sky is drawn (readiness → sun, sun and cloud, cloud, grey cloud; skin temp and resting HR up → haze, rain, a bolt
 * under 35). Shape carries it, not colour. A tapped day opens in Today's layout, looking back.
 */
object CalendarPage {
    enum class Sky { SUN, PARTLY, CLOUD, GREY }
    enum class Wx { HAZE, RAIN, STORM }
    data class Glyph(val sky: Sky, val wx: Wx? = null)

    /** The low-cloud regimes of D1: 80+, 65–79, 50–64, under 50. */
    fun sky(readiness: Int) = when { readiness >= 80 -> Sky.SUN; readiness >= 65 -> Sky.PARTLY; readiness >= 50 -> Sky.CLOUD; else -> Sky.GREY }

    /** A day's glyph; null without a readiness (nothing to draw). BodySky's thresholds against the 30 days before (BD4). */
    fun glyph(days: List<DayMetrics>, date: LocalDate): Glyph? {
        val d = days.firstOrNull { it.date == date } ?: return null
        val r = d.readiness ?: return null
        val usual = MetricInsights.baseline(Metrics.rhr, days, date)?.mean?.roundToInt()
        val dR = if (d.rhrBpm != null && usual != null) d.rhrBpm - usual else null
        val skin = d.skinTempDeltaC
        val wx = when {
            skin == null || dR == null -> null
            skin >= BodySky.T.illSkin && dR >= BodySky.T.illRhr -> if (r < BodySky.T.stormReadiness) Wx.STORM else Wx.RAIN
            skin >= BodySky.T.hazeSkin && dR >= BodySky.T.hazeRhr -> Wx.HAZE
            else -> null
        }
        return Glyph(sky(r), wx)
    }

    /** A month laid out Monday first: the blank days before the 1st, the length, "November 2026". */
    data class Month(val ym: YearMonth, val lead: Int, val length: Int, val title: String)
    fun month(ym: YearMonth) = Month(ym, ym.atDay(1).dayOfWeek.value - 1, ym.lengthOfMonth(),
        "${ym.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${ym.year}")

    /** Under a past day's date (BD4): "Looking back · 37 days ago". */
    fun lookingBack(date: LocalDate, today: LocalDate): String = ChronoUnit.DAYS.between(date, today).let { n ->
        "Looking back · ${if (n == 1L) "yesterday" else "$n days ago"}" }

    /** What TalkBack reads for a day's cell. */
    fun spoken(date: LocalDate, g: Glyph?): String = "${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}" + when {
        g == null -> ", no readiness"
        else -> ", " + when (g.sky) { Sky.SUN -> "clear"; Sky.PARTLY -> "partly cloudy"; Sky.CLOUD -> "cloudy"; Sky.GREY -> "overcast" } +
            when (g.wx) { Wx.HAZE -> ", hazy"; Wx.RAIN -> ", rain"; Wx.STORM -> ", storm"; null -> "" }
    }
}
