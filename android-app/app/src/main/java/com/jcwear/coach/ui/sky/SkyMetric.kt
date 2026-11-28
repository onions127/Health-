package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.DayReadings
import com.jcwear.coach.domain.MetricInsights
import com.jcwear.coach.domain.MetricPage
import com.jcwear.coach.domain.Metrics
import com.jcwear.coach.domain.PartUnit
import com.jcwear.coach.domain.Smoothing
import com.jcwear.coach.domain.Status
import com.jcwear.coach.domain.TrendsPage
import com.jcwear.coach.domain.dayMonth
import com.jcwear.coach.domain.partsFor
import com.jcwear.coach.domain.readinessMissingLine
import com.jcwear.coach.domain.weightLine
import com.jcwear.coach.ui.LocalUnitSystem
import com.jcwear.coach.ui.LocalWeightLogger
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType
import com.jcwear.coach.ui.label
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A metric's page on the sky (lock plan step 5; boards md1 A, md2, md3, md4, BD2, NT1, DD1), drawn inside [SkyTabs] over the
 * tab it was opened from. Pinned header: back, the name and what it is; weight keeps WT1's button. The hero is today's value
 * (number light, unit at half size), its word in the sky ink and your normal; from the lip: the range control, the chart in a
 * card (your normal as a band, the range's average line, days outside your normal ringed in the glass's good / bad colour, tap to
 * pick a day), how the score is made (the scores), the range's average and a note for the metrics that need one. Words from
 * [MetricPage]; the chart from the shipped helpers ([Smoothing], [MetricInsights], [weightLine]).
 */
@RequiresApi(29)
@Composable
internal fun BoxScope.SkyMetricPage(
    metricId: String, days: List<DayMetrics>, hour: Double, scroll: ScrollState, frame: SkyFrame,
    range0: String, onRange: (String) -> Unit, selIdx: Int, onSelIdx: (Int) -> Unit, onBack: () -> Unit,
    loadDay: suspend (String) -> DayReadings.Day?,
) {
    val def = Metrics.byId(metricId)
    // MD2: Today for what the band measures through the day; the scores and weight start at Week
    val ranges = if (metricId in DayReadings.METRICS) listOf("Today") + RANGES else RANGES
    val range = if (range0 in ranges) range0 else "Month"
    val glass = LocalSkyGlass.current
    val look = glass?.look ?: SkyGlassLook.DEFAULT
    val density = LocalDensity.current
    val units = LocalUnitSystem.current
    val logger = LocalWeightLogger.current
    val (pageH, statusH, navH, headerH) = frame
    val hero = remember(def, days, units, (hour * 4).toInt()) { MetricPage.hero(def, days, hour, units) }
    var fit by remember(hero.number, hero.unit, glass?.skyTextRight) { androidx.compose.runtime.mutableFloatStateOf(1f) }

    Box(Modifier.fillMaxSize().padding(top = headerH).clipToBounds()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = navH + SkyShapes.Gap)) {
            // the hero: the number scrolls off, its word and detail fade over the first 90 px (SC1); left of x 262 while the moon is up
            Box(Modifier.fillMaxWidth().height(pageH * SkyShapes.LIP - headerH)) {
                Column(Modifier.padding(start = 18.dp, top = 4.dp).widthIn(max = maxSkyText(glass?.skyTextRight ?: 1f, 18.dp))
                    .semantics(mergeDescendants = true) { contentDescription = "${def.label} ${hero.number} ${hero.unit ?: ""}, ${hero.word}. ${hero.detail}" }) {
                    Text(buildAnnotatedString {
                        append(hero.number)
                        hero.unit?.let { withStyle(SpanStyle(fontSize = .32.em, letterSpacing = 0.em)) { append(if (it == "%") it else " $it") } }
                    }, style = SkyType.Hero.copy(fontSize = SkyType.Hero.fontSize * fit), color = look.skyInk.primary, maxLines = 1, softWrap = false,
                        // left of the moon "3,535 steps" is too wide at 89 sp: step down until the number and unit fit (as Coach's read)
                        onTextLayout = { if (it.didOverflowWidth && fit > .6f) fit -= .05f })
                    Column(Modifier.graphicsLayer { alpha = 1f - (scroll.value / density.density / 90f).coerceIn(0f, 1f) }) {
                        Text(hero.word, style = SkyType.HeroWord, color = look.skyInk.primary, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                        Text(hero.detail, style = SkyType.Body, color = look.skyInk.primary, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                    }
                }
            }
            Column(Modifier.padding(horizontal = SkyShapes.Margin), verticalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
                RangeControl(ranges, range, look, onRange)
                if (range == "Today") TodayCards(metricId, days, hour, look, loadDay)
                else ChartCard(metricId, days, range, selIdx, onSelIdx, look, hour)
                PartsCard(metricId, days, selIdx.coerceIn(0, days.lastIndex), look)
                val (t, l, v) = remember(def, days, range, units) { MetricPage.average(def, days, range, units) }
                if (range != "Today" && (def.showBaseline || def == Metrics.weight)) GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { }) {
                        Column(Modifier.weight(1f)) { Text(t, style = SkyType.BodyStrong); Text(l, style = SkyType.Label, color = look.ink.secondary) }
                        Text(v, style = SkyType.BodyStrong)
                    }
                }
                MetricPage.note(def)?.let { n -> GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                    Column(Modifier.semantics(mergeDescendants = true) { }) { Text(n.title, style = SkyType.BodyStrong); Text(n.body, style = SkyType.Small, color = look.ink.secondary, modifier = Modifier.padding(top = 2.dp)) }
                } }
            }
        }
    }
    // the pinned header: back, the name and what it is; weight keeps its log button (WT1)
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = statusH + 4.dp), verticalAlignment = Alignment.CenterVertically) {
        StepButton(-1, true, "Back", look, onBack)
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text(def.label, style = SkyType.Title, color = look.skyInk.primary)
            Text(MetricPage.subtitle(def), style = SkyType.Label, color = look.skyInk.primary, modifier = Modifier.padding(top = 2.dp))
        }
        if (def == Metrics.weight && logger != null) {
            val todayKg = days.last().weightKg
            SkyButton(todayKg?.let { "✓ ${com.jcwear.coach.domain.Units.weight(it, units)}" } ?: "Log weight", { logger.open(days.last().date) })
        }
    }
}

private val RANGES = listOf("Week", "Month", "3M", "Year")

/** Today / Week / Month / 3M / Year on the glass (MD2); the picked one filled in the ink. */
@RequiresApi(29)
@Composable
private fun RangeControl(ranges: List<String>, range: String, look: SkyGlassLook, onRange: (String) -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            ranges.forEach { r ->
                val on = r == range
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
                    .drawBehind { if (on) drawRect(look.ink.primary) }
                    .clickable(role = Role.Tab) { onRange(r) }.semantics { selected = on }, contentAlignment = Alignment.Center) {
                    Text(r, style = if (on) SkyType.BodyStrong else SkyType.Body, color = if (on) look.tint.copy(alpha = 1f) else look.ink.primary)
                }
            }
        }
    }
}

private fun statusColor(st: Status, look: SkyGlassLook) = when (st) { Status.GOOD -> look.good; Status.BAD -> look.bad; else -> look.ink.primary }

/**
 * The chart in a card (MD1 A, MD2): the picked day and its word on top (weight: Edit · Delete or Log), the plot, a legend. The
 * band is your normal today; Week shows the daily values, Month the 3-day average, 3M the 7-day, Year weekly averages (shipped
 * [Smoothing]); days outside their own normal are hollow rings in good / bad (TR2), the picked day a filled dot on a dotted line.
 */
@RequiresApi(29)
@Composable
private fun ChartCard(metricId: String, days: List<DayMetrics>, range: String, selIdx0: Int, onSelIdx: (Int) -> Unit, look: SkyGlassLook, hour: Double) {
    val def = Metrics.byId(metricId)
    val units = LocalUnitSystem.current
    val logger = LocalWeightLogger.current
    val scope = rememberCoroutineScope()
    val n = when (range) { "Week" -> 7; "Month" -> 30; "3M" -> 90; else -> 365 }.coerceAtMost(days.size)
    val first = days.size - n
    val selIdx = selIdx0.coerceIn(first, days.lastIndex)
    val sel = days[selIdx]
    val vals = remember(days, metricId, n) { days.subList(first, days.size).map(def.extract) }
    val st = remember(days, metricId, n) { days.subList(first, days.size).map { d ->
        val v = def.extract(d); val b = MetricInsights.baseline(def, days, d.date)
        if (metricId == "spo2") (if (v != null && v < SPO2_LOW) Status.BAD else Status.NORMAL)
        else if (v == null || b == null) Status.NORMAL else MetricInsights.status(def, v, b) } }
    // MD3, MD4: steps and skin temp as bars from zero (Year stays a line: 365 bars are too thin)
    val bars = (metricId == "steps" || metricId == "skinTemp") && range != "Year"
    val stepsProj = remember(days, metricId, (hour * 4).toInt()) { if (metricId == "steps") TrendsPage.row(def, days, hour).series.last() else null }
    val segs = remember(vals, range) {
        if (def.sparse) listOf(weightLine(days).filter { it.first >= first }.map { (i, v) -> i - first to v }) else Smoothing.forRange(vals, range) }
    val band = remember(days, metricId) { MetricInsights.baseline(def, days, days.last().date)?.band(def) }
    val (chip, chipSt) = remember(days, metricId, selIdx, (hour * 4).toInt()) {
        if (def.sparse || def.extract(sel) == null) "" to Status.NORMAL
        else if (metricId == "spo2" && def.extract(sel)!! < SPO2_LOW) "↓ Below 95%" to Status.BAD
        // today's steps are not a whole day yet: the pace word, as the hero and Trends (never "Lowest in 5 days" at 15:10)
        else if (metricId == "steps" && selIdx == days.lastIndex) TrendsPage.row(def, days, hour).let { r ->
            (if (r.dir == 0) "On pace" else "${if (r.dir > 0) "↑" else "↓"} ${r.word}") to when (r.tone) { TrendsPage.Tone.GOOD -> Status.GOOD; TrendsPage.Tone.BAD -> Status.BAD; else -> Status.NORMAL } }
        else MetricInsights.chip(def, days, sel.date, units).let { (t, s) -> (MetricInsights.extremeLabel(def, days, sel.date) ?: t) to s } }
    val tm = rememberTextMeasurer()
    val ink = look.ink.primary; val sub = look.ink.secondary
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                Text("${if (selIdx == days.lastIndex) "Today" else sel.label} · ${def.valueText(sel, units) ?: "no data"}", style = SkyType.BodyStrong, modifier = Modifier.weight(1f))
                if (def.sparse && logger != null) {
                    val tb = @Composable { label: String, onClick: () -> Unit -> Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { Text(label, style = SkyType.BodyStrong) } }
                    if (sel.weightLog != null) { tb("Edit") { logger.open(sel.date) }; tb("Delete") { scope.launch { logger.remove(sel.date) } } }
                    else tb("Log") { logger.open(sel.date) }
                } else if (chip.isNotEmpty()) Text(chip, style = SkyType.Label.copy(fontWeight = FontWeight.Medium), color = statusColor(chipSt, look))
            }
            val present = vals.filterNotNull()
            if (present.isEmpty()) { Text("No data in this range.", style = SkyType.Body, color = sub, modifier = Modifier.padding(vertical = 24.dp)); return@Column }
            Canvas(Modifier.fillMaxWidth().height(150.dp).padding(top = 6.dp).clearAndSetSemantics { }
                .pointerInput(first, n) { detectTapGestures { o ->
                    val w = size.width - 34.dp.toPx()
                    val inset = 12.dp.toPx()
                    onSelIdx(first + (((o.x - inset) / (w - 2 * inset)).coerceIn(0f, 1f) * (n - 1)).roundToInt().coerceIn(0, n - 1)) } }) {
                val right = 34.dp.toPx(); val bottom = 18.dp.toPx(); val w = size.width - right; val h = size.height - bottom
                val pad = (if (def.sparse) 1.0 else (present.max() - present.min()).coerceAtLeast(1.0) * .12)
                val extra = listOfNotNull(band?.first, band?.second, if (metricId == "spo2") SPO2_LOW else null, stepsProj) + (if (bars) listOf(0.0) else emptyList())
                val lo = (present + extra).min() - (if (metricId == "steps" && bars) 0.0 else pad); val hi = (present + extra).max() + pad
                val inset = 12.dp.toPx()  // end labels centre under their day
                fun x(i: Int) = if (n <= 1) w / 2 else inset + i.toFloat() / (n - 1) * (w - 2 * inset)
                fun y(v: Double) = (h - 6.dp.toPx() - (v - lo) / (hi - lo) * (h - 12.dp.toPx())).toFloat()
                band?.let { (b0, b1) -> drawRect(ink.copy(alpha = .10f), Offset(0f, y(b1)), Size(w, y(b0) - y(b1))) }
                // y labels at the band's edges (or the data's), x labels at the ends and the middle
                (band?.let { listOf(it.first, it.second) } ?: listOf(present.min(), present.max())).forEach { v ->
                    val l = tm.measure(def.format(v, units).substringBefore(' '), SkyType.Label.copy(color = sub))
                    drawText(l, topLeft = Offset(w + 6.dp.toPx(), y(v) - l.size.height / 2f))
                }
                (if (range == "Week") (0 until n).toList() else listOf(0, n / 2, n - 1).distinct()).forEach { i ->
                    val d = days[first + i].date
                    val t = if (i == n - 1) "Today" else if (range == "Week") d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH) else dayMonth(d)
                    val l = tm.measure(t, SkyType.Label.copy(color = sub))
                    drawText(l, topLeft = Offset((x(i) - l.size.width / 2f).coerceIn(0f, w - l.size.width), h + 2.dp.toPx()))
                }
                val sx = x(selIdx - first)
                drawLine(ink.copy(alpha = .55f), Offset(sx, 0f), Offset(sx, h), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
                if (metricId == "spo2") drawLine(look.bad, Offset(0f, y(SPO2_LOW)), Offset(w, y(SPO2_LOW)), 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                val week = range == "Week"
                if (bars) {
                    // each day a bar from zero; outside your normal hollow in good / bad; today's steps solid so far, dashed to the day as usual
                    val bw = ((w - 2 * inset) / n * .62f).coerceIn(1.5.dp.toPx(), 18.dp.toPx())
                    val y0 = y(0.0)
                    vals.forEachIndexed { i, v ->
                        if (v == null) return@forEachIndexed
                        val top = minOf(y(v), y0); val bh = kotlin.math.abs(y(v) - y0).coerceAtLeast(1.dp.toPx())
                        val tl = Offset(x(i) - bw / 2, top); val sz = Size(bw, bh)
                        val today = first + i == days.lastIndex
                        if (today && stepsProj != null && stepsProj > v) drawRect(ink.copy(alpha = .7f), Offset(x(i) - bw / 2, y(stepsProj)), Size(bw, y0 - y(stepsProj)),
                            style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))))
                        when {
                            st[i] != Status.NORMAL && !today -> drawRect(statusColor(st[i], look), tl, sz, style = Stroke(1.4.dp.toPx()))
                            else -> drawRect(ink.copy(alpha = if (first + i == selIdx || today) 1f else .55f), tl, sz)
                        }
                    }
                    if (metricId == "skinTemp") drawLine(ink.copy(alpha = .5f), Offset(0f, y0), Offset(w, y0), 1.dp.toPx())
                }
                val path = Path(); if (!bars) segs.forEach { s -> s.forEachIndexed { k, (i, v) -> if (k == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) } }
                drawPath(path, ink.copy(alpha = .85f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (!bars) vals.forEachIndexed { i, v ->
                    if (v == null) return@forEachIndexed
                    val c = Offset(x(i), y(v))
                    val out = st[i] != Status.NORMAL
                    when {
                        first + i == selIdx -> drawCircle(ink, 5.dp.toPx(), c)
                        out -> drawCircle(statusColor(st[i], look), 4.dp.toPx(), c, style = Stroke(1.6.dp.toPx()))
                        range != "Year" -> drawCircle(ink.copy(alpha = if (week || def.sparse) .85f else .45f), (if (week || def.sparse) 3.2f else 2f).dp.toPx(), c)
                    }
                }
                if (week) { // MD2 Week: each day's number over its dot (an even row of seven)
                    vals.forEachIndexed { i, v -> if (v == null) return@forEachIndexed
                        val l = tm.measure(def.format(v, units).substringBefore(' '), SkyType.Label.copy(color = sub))
                        drawText(l, topLeft = Offset((x(i) - l.size.width / 2f).coerceIn(0f, w - l.size.width), (y(v) - l.size.height - 6.dp.toPx()).coerceAtLeast(0f))) }
                }
            }
            val legend = when {
                def.sparse -> "— 7-day average · ● entries · tap a day to log or change it"
                metricId == "steps" && bars -> "▮ each day · ▯ outside your normal · today: so far" + (stepsProj?.let { ", ┆ about ${def.format((it / 100).roundToInt() * 100.0, units)} as usual" } ?: "") + " · band = your normal"
                metricId == "skinTemp" && bars -> "▮ each night vs your average · ▯ outside your normal · band = your normal"
                metricId == "spo2" -> listOfNotNull(Smoothing.label(range)?.let { "— $it" } ?: "● daily values", "○ under 95%", "┄ 95%: under it is a low night", "band = your normal".takeIf { band != null }).joinToString(" · ")
                else -> listOfNotNull(Smoothing.label(range)?.let { "— $it" } ?: "● daily values", "○ outside your normal".takeIf { def.showBaseline }, "band = your normal".takeIf { band != null }).joinToString(" · ")
            }
            Text(legend, style = SkyType.Label, color = sub, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/**
 * How the picked day's score is made (MD3, MD4): one bar split by points (the shipped [com.jcwear.coach.domain.ScoreBreakdown.shownPoints],
 * so it adds up to the number), the parts by ink strength, each named with its reading. Readiness without a score says why.
 */
@RequiresApi(29)
@Composable
private fun PartsCard(metricId: String, days: List<DayMetrics>, idx: Int, look: SkyGlassLook) {
    val day = days[idx]
    val parts = partsFor(metricId, day)
    val missing = if (metricId == Metrics.readiness.id) readinessMissingLine(day, days) else null
    if (parts == null && missing == null) return
    val ink = look.ink.primary
    val alphas = listOf(1f, .72f, .5f, .34f, .22f)
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Column {
            if (parts == null) { Text(missing!!, style = SkyType.Body); return@Column }
            val pts = parts.shownPoints()
            val whose = if (metricId == Metrics.sleepScore.id) (if (idx == days.lastIndex) "last night's" else "that night's")
                else if (idx == days.lastIndex) "today's" else "${dayMonth(day.date)}'s"
            Row(verticalAlignment = Alignment.Bottom) {
                Text("How $whose ${parts.score} is made", style = SkyType.BodyStrong, modifier = Modifier.weight(1f).semantics { heading() })
                Text("points", style = SkyType.Label, color = look.ink.secondary)
            }
            Canvas(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(10.dp).clearAndSetSemantics { }) {
                var x0 = 0f; val gap = 2.dp.toPx()
                drawRoundRect(ink.copy(alpha = .10f), cornerRadius = CornerRadius(size.height / 2))
                pts.forEachIndexed { k, p -> if (p == null || p <= 0) return@forEachIndexed
                    val wk = size.width * p / 100f
                    drawRect(ink.copy(alpha = alphas[k.coerceAtMost(alphas.lastIndex)]), Offset(x0, 0f), Size((wk - gap).coerceAtLeast(1f), size.height))
                    x0 += wk }
            }
            parts.parts.forEachIndexed { k, p ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).drawBehind { drawRect(ink.copy(alpha = if (p.counted) alphas[k.coerceAtMost(alphas.lastIndex)] else .1f)) })
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(p.label, style = SkyType.Body, color = if (p.counted) ink else look.ink.secondary)
                        val d = p.detail ?: if (p.unit == PartUnit.POINTS) null else "${p.value.roundToInt()} × ${(p.weight * 100).roundToInt()}%"
                        (if (p.counted) d else "No data · not counted")?.let { Text(it, style = SkyType.Label, color = look.ink.secondary) }
                    }
                    Text(pts[k]?.toString() ?: "—", style = SkyType.BodyStrong)
                }
            }
        }
    }
}

/** Blood oxygen under this is a low night (MD4): the only nights ringed on its chart. */
private const val SPO2_LOW = 95.0
