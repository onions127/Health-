package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.TrendsPage
import com.jcwear.coach.domain.Units
import com.jcwear.coach.domain.dayMonth
import com.jcwear.coach.domain.weightChangeText
import com.jcwear.coach.domain.weightLine
import com.jcwear.coach.ui.LocalUnitSystem
import com.jcwear.coach.ui.LocalWeightLogger
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType

/**
 * Trends on the sky (lock plan step 5, fourth screen; boards tr1 A, tr2, BD1, BD2), drawn inside [SkyTabs]. The pinned header
 * ("Trends · Last 30 days · against your normal", Calendar as Today's button over the sky); in the hero's place the count within
 * your normal, its line naming what is better than usual and what needs a look (or the body's pattern on a haze or illness day),
 * fading over 90 px (SC1); from the lip one glass list, a row per metric with today's value, the word and arrow when it strays,
 * the 30-day line with your normal as a band. Good / bad colour only on the glass, with the word (TR2): the word, the arrow,
 * today's dot and its ring, and a 3 dp bar at the row's left edge. Then Weight (no normal, no colour). Every word comes from
 * [TrendsPage].
 */
@RequiresApi(29)
@Composable
internal fun BoxScope.SkyTrendsPage(
    days: List<DayMetrics>, hour: Double, scroll: ScrollState, frame: SkyFrame,
    onOpenMetric: (String) -> Unit, onOpenSleep: () -> Unit, onOpenCalendar: () -> Unit,
) {
    val glass = LocalSkyGlass.current
    val look = glass?.look ?: SkyGlassLook.DEFAULT
    val density = LocalDensity.current
    val units = LocalUnitSystem.current
    val (pageH, statusH, navH, headerH) = frame
    val page = remember(days, units, (hour * 4).toInt()) { if (days.isEmpty()) null else TrendsPage.page(days, hour, units) }

    Box(Modifier.fillMaxSize().padding(top = headerH).clipToBounds()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = navH + SkyShapes.Gap)) {
            // the hero: the count; its word and line fade over the first 90 px (SC1); left of x 262 while the moon is up
            Box(Modifier.fillMaxWidth().height(pageH * SkyShapes.LIP - headerH)) {
                val h = page?.hero
                Column(Modifier.padding(start = 19.dp, top = 4.dp).widthIn(max = maxSkyText(glass?.skyTextRight ?: 1f, 19.dp))
                    .semantics(mergeDescendants = true) { contentDescription = h?.let { "${it.number} ${it.of ?: ""} ${it.word}. ${it.detail}" } ?: "No data yet" }) {
                    Text(buildAnnotatedString {
                        append(h?.number ?: "—")
                        h?.of?.let { withStyle(SpanStyle(fontSize = .5.em, letterSpacing = 0.em)) { append(" $it") } }
                    }, style = SkyType.HeroNight, color = look.skyInk.primary)
                    Column(Modifier.graphicsLayer { alpha = 1f - (scroll.value / density.density / 90f).coerceIn(0f, 1f) }) {
                        Text(h?.word ?: "No data yet", style = SkyType.HeroWord, color = look.skyInk.primary, modifier = Modifier.padding(start = 3.dp, top = 8.dp))
                        Text(h?.detail ?: "Wear your band tonight", style = SkyType.Body, color = look.skyInk.primary, modifier = Modifier.padding(start = 3.dp, top = 4.dp))
                    }
                }
            }
            if (page != null) Column(Modifier.padding(horizontal = SkyShapes.Margin), verticalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
                GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = 4.dp)) {
                    Column(Modifier.clip(SkyShapes.Card)) {
                        page.rows.forEachIndexed { k, r ->
                            TrendRow(r, look, divider = k > 0) { if (r.id == "sleep") onOpenSleep() else onOpenMetric(r.id) }
                        }
                        WeightRow(days, look) { onOpenMetric("weight") }
                    }
                }
            }
        }
    }
    // the pinned header: the title and what the list is against; Calendar as Today's button over the sky (TR1)
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = statusH + 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text("Trends", style = SkyType.Title, color = look.skyInk.primary)
            Text("Last 30 days · against your normal", style = SkyType.Label, color = look.skyInk.primary, modifier = Modifier.padding(top = 2.dp))
        }
        Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).drawBehind { drawRect(look.buttonFill) }
            .clickable(role = Role.Button, onClick = onOpenCalendar).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            CalendarIcon(look.buttonInk); Spacer(Modifier.width(6.dp))
            Text("Calendar", style = SkyType.BodyStrong, color = look.buttonInk)
        }
    }
}

private fun toneColor(t: TrendsPage.Tone?, look: SkyGlassLook) = when (t) {
    TrendsPage.Tone.GOOD -> look.good; TrendsPage.Tone.BAD -> look.bad; else -> look.ink.primary
}

/** One metric (TR2): name, today's value and the word in its colour, the 30-day line, a chevron; 56 dp, taller if the words wrap. */
@RequiresApi(29)
@Composable
private fun TrendRow(r: TrendsPage.Row, look: SkyGlassLook, divider: Boolean, onClick: () -> Unit) {
    val c = toneColor(r.tone, look)
    val coloured = r.tone == TrendsPage.Tone.GOOD || r.tone == TrendsPage.Tone.BAD
    val ink = look.ink.primary
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .drawBehind {
            if (divider) drawLine(ink.copy(alpha = .10f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
            if (coloured) drawRoundRect(c, topLeft = Offset(0f, 12.dp.toPx()), size = Size(3.dp.toPx(), size.height - 24.dp.toPx()), cornerRadius = CornerRadius(2.dp.toPx()))
        }
        .clickable(role = Role.Button, onClickLabel = "Open ${r.label}", onClick = onClick)
        .clearAndSetSemantics { contentDescription = TrendsPage.spoken(r) }
        .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(r.label, style = SkyType.BodyStrong, color = ink)
            Text(buildAnnotatedString {
                append(r.text)
                // the arrow and word wrap as one piece (no-break spaces) on a narrow frame, never "Behind your / pace"
                if (r.dir != 0) { append(" · "); withStyle(SpanStyle(color = c, fontWeight = FontWeight.Medium)) { append("${if (r.dir > 0) "↑" else "↓"} ${r.word}".replace(' ', ' ')) } }
            }, style = SkyType.Label, color = look.ink.secondary)
            r.learning?.let { Text(it, style = SkyType.Label, color = look.ink.secondary) }
        }
        Spacer(Modifier.width(10.dp))
        Spark(r.series, r.band, if (r.series.lastOrNull() != null) c else null, ring = r.dir != 0, look)
        Spacer(Modifier.width(10.dp))
        Chevron(look.ink.secondary)
    }
}

/** Weight (TR1: after the eight): no normal and no colour; the logged line (R5); opens its page, or the log without one. */
@RequiresApi(29)
@Composable
private fun WeightRow(days: List<DayMetrics>, look: SkyGlassLook, onOpen: () -> Unit) {
    val logger = LocalWeightLogger.current
    val units = LocalUnitSystem.current
    val logged = remember(days) { days.filter { it.weightLog != null } }
    val latest = logged.lastOrNull()
    val line = remember(days) { weightLine(days.takeLast(30)) }
    val sub = if (latest == null) "Log your weight"
        else "${Units.weight(latest.weightKg!!, units)} · ${dayMonth(latest.date)}" + (weightChangeText(days, units)?.let { " · $it" } ?: "")
    val ink = look.ink.primary
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .drawBehind { drawLine(ink.copy(alpha = .10f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
        .clickable(role = Role.Button, onClickLabel = if (latest == null) "Log weight" else "Open Weight") { if (latest == null) logger?.open() else onOpen() }
        .clearAndSetSemantics { contentDescription = "Weight, $sub" }
        .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Weight", style = SkyType.BodyStrong, color = ink)
            Text(sub, style = SkyType.Label, color = look.ink.secondary)
        }
        if (line.size >= 2) { Spacer(Modifier.width(10.dp)); Spark(line.map { it.second }, null, ink, ring = false, look) }
        Spacer(Modifier.width(10.dp))
        Chevron(look.ink.secondary)
    }
}

/**
 * The 30-day line (TR2): your normal as a band (ink 10%), the line (ink 85%, 1.6 dp), today's dot (3.6 dp) in the row's colour
 * and a ring (6.4 dp) when today strays. Gaps in the days are bridged. Hidden from TalkBack (the row says it).
 */
@Composable
private fun Spark(series: List<Double?>, band: Pair<Double, Double>?, dot: Color?, ring: Boolean, look: SkyGlassLook) {
    val ink = look.ink.primary
    Canvas(Modifier.size(112.dp, 30.dp).clearAndSetSemantics { }) {
        val pts = series.withIndex().filter { it.value != null }.map { it.index to it.value!! }
        if (pts.isEmpty()) return@Canvas
        val vs = pts.map { it.second } + listOfNotNull(band?.first, band?.second)
        val lo0 = vs.min(); val hi0 = vs.max(); val pad = ((hi0 - lo0) * .12).takeIf { it > 0 } ?: 1.0
        val lo = lo0 - pad; val hi = hi0 + pad
        val p3 = 3.dp.toPx()
        fun y(v: Double) = (size.height - p3 - (v - lo) / (hi - lo) * (size.height - 2 * p3)).toFloat()
        val n = (series.size - 1).coerceAtLeast(1)
        fun x(k: Int) = p3 + k.toFloat() / n * (size.width - 3 * p3)
        band?.let { (b0, b1) -> drawRect(ink.copy(alpha = .10f), topLeft = Offset(0f, y(b1)), size = Size(size.width, y(b0) - y(b1))) }
        if (pts.size >= 2) {
            val path = Path().apply { pts.forEachIndexed { i, (k, v) -> if (i == 0) moveTo(x(k), y(v)) else lineTo(x(k), y(v)) } }
            drawPath(path, ink.copy(alpha = .85f), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (dot != null && series.last() != null) {
            val c = Offset(x(series.lastIndex), y(series.last()!!))
            drawCircle(dot, 3.6.dp.toPx(), c)
            if (ring) drawCircle(dot, 6.4.dp.toPx(), c, style = Stroke(1.6.dp.toPx()))
        }
    }
}

@Composable
private fun Chevron(c: Color) = Canvas(Modifier.size(16.dp).clearAndSetSemantics { }) {
    val u = size.height / 16f
    val p = Path().apply { moveTo(5.5f * u, 2.5f * u); lineTo(11f * u, 8f * u); lineTo(5.5f * u, 13.5f * u) }
    drawPath(p, c, style = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun CalendarIcon(c: Color) = Canvas(Modifier.size(14.dp)) {
    val u = size.width / 16f; val w = 1.6f * u
    drawRoundRect(c, topLeft = Offset(2 * u, 3 * u), size = Size(12 * u, 11 * u), cornerRadius = CornerRadius(2.5f * u), style = Stroke(w))
    drawLine(c, Offset(2 * u, 6.5f * u), Offset(14 * u, 6.5f * u), w)
    drawLine(c, Offset(5.5f * u, 1.8f * u), Offset(5.5f * u, 4.4f * u), w, cap = StrokeCap.Round)
    drawLine(c, Offset(10.5f * u, 1.8f * u), Offset(10.5f * u, 4.4f * u), w, cap = StrokeCap.Round)
}
