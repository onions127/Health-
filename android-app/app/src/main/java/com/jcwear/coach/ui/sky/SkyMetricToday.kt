package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.DayReadings
import com.jcwear.coach.domain.MIN_BASELINE_DAYS
import com.jcwear.coach.domain.Metrics
import com.jcwear.coach.domain.TrendsPage
import com.jcwear.coach.domain.Units
import com.jcwear.coach.ui.LocalUnitSystem
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyType
import kotlin.math.roundToInt

/**
 * A metric page's Today range (MD2, MD4). Readings: every ~30 min from midnight, asleep shaded, HRV's morning check marked, the
 * rest of the day faded after "now"; no single reading is marked outside your normal (the normal is for the day's value). Steps:
 * the running total against your usual day by the hour (dashed, a band for most of your days) and the rest of today as usual,
 * in the row's good / bad colour (TS1: ahead is drawn like behind, in green). Then asleep against awake, or what the rest adds.
 */
@RequiresApi(29)
@Composable
internal fun TodayCards(metricId: String, days: List<DayMetrics>, hour: Double, look: SkyGlassLook, loadDay: suspend (String) -> DayReadings.Day?) {
    val def = Metrics.byId(metricId)
    val units = LocalUnitSystem.current
    val day by produceState<DayReadings.Day?>(null, metricId, days) { value = loadDay(metricId) }
    val d = day ?: return
    val steps = metricId == "steps"
    val nowMin = (hour * 60).toInt().coerceIn(0, 24 * 60)
    fun fmt(v: Double) = if (metricId == "skinTemp") Units.temp(v, units) else def.format(v, units)
    fun hundreds(v: Double) = fmt((v / 100).roundToInt() * 100.0)
    fun about(v: Double) = "about ${hundreds(v)}"
    val tone = if (steps) TrendsPage.row(def, days, hour, units).tone else null
    val lineC = when (tone) { TrendsPage.Tone.GOOD -> look.good; TrendsPage.Tone.BAD -> look.bad; else -> look.ink.primary }
    val tm = rememberTextMeasurer()
    val ink = look.ink.primary; val sub = look.ink.secondary
    val proj = if (steps && d.points.size > 1) DayReadings.projection(d, nowMin) else null
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                val n = d.points.size
                // resting HR's page shows every heart rate reading of the day
                val what = if (metricId == "rhr") "heart rate " else ""
                Text(if (steps) "Today so far · ${fmt(d.points.last().v)}" else "Today so far · $n $what${if (n == 1) "reading" else "readings"}",
                    style = SkyType.BodyStrong, modifier = Modifier.weight(1f))
                (if (steps) d.usual?.let { "full day usually ${hundreds(it[24])}" } else d.average?.let { "average ${fmt(it)}" })
                    ?.let { Text(it, style = SkyType.Label, color = sub) }
            }
            if (d.points.size < (if (steps) 2 else 1)) {
                Text("No readings yet today.", style = SkyType.Body, color = sub, modifier = Modifier.padding(vertical = 24.dp)); return@Column
            }
            Canvas(Modifier.fillMaxWidth().height(150.dp).padding(top = 6.dp).clearAndSetSemantics { }) {
                val right = 40.dp.toPx(); val bottom = 18.dp.toPx(); val inset = 8.dp.toPx()
                val w = size.width - right; val h = size.height - bottom
                val vs = d.points.map { it.v } + listOfNotNull(d.check?.v, proj) + (d.usualHi ?: emptyList())
                val pad = if (steps) 0.0 else (vs.max() - vs.min()).coerceAtLeast(1.0) * .12
                val lo = if (steps) 0.0 else vs.min() - pad
                val hi = vs.max() + (if (steps) vs.max() * .05 + 1 else pad)
                fun x(m: Int) = inset + m / 1440f * (w - 2 * inset)
                fun y(v: Double) = (h - 6.dp.toPx() - (v - lo) / (hi - lo) * (h - 12.dp.toPx())).toFloat()
                val label = SkyType.Label.copy(color = sub)
                d.asleep?.let { a ->
                    drawRect(ink.copy(alpha = .08f), Offset(x(a.first), 0f), Size(x(a.last) - x(a.first), h))
                    drawText(tm.measure("asleep", label), topLeft = Offset(x(a.first) + 4.dp.toPx(), 0f))
                }
                // the rest of the day, after now, faded
                drawRect(ink.copy(alpha = .05f), Offset(x(nowMin), 0f), Size(x(1440) - x(nowMin), h))
                drawLine(ink.copy(alpha = .55f), Offset(x(nowMin), 0f), Offset(x(nowMin), h), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
                tm.measure("now", label).let { l -> drawText(l, topLeft = Offset((x(nowMin) + 4.dp.toPx()).coerceAtMost(w - l.size.width), 0f)) }
                val u = d.usual
                if (steps && u != null) {
                    val band = Path()
                    (0..24).forEach { k -> val o = Offset(x(k * 60), y(d.usualLo!![k])); if (k == 0) band.moveTo(o.x, o.y) else band.lineTo(o.x, o.y) }
                    (24 downTo 0).forEach { k -> band.lineTo(x(k * 60), y(d.usualHi!![k])) }
                    band.close(); drawPath(band, ink.copy(alpha = .10f))
                    val up = Path(); (0..24).forEach { k -> if (k == 0) up.moveTo(x(0), y(u[0])) else up.lineTo(x(k * 60), y(u[k])) }
                    drawPath(up, ink.copy(alpha = .6f), style = Stroke(1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))))
                    if (proj != null) {
                        // the rest of today as usual: what is done plus your usual day from now on
                        val done = d.points.last().v; val base = DayReadings.usualAt(d, nowMin)!!
                        val pp = Path().apply { moveTo(x(nowMin), y(done)); ((nowMin / 60 + 1)..24).forEach { k -> lineTo(x(k * 60), y(done + u[k] - base)) } }
                        drawPath(pp, lineC.copy(alpha = .8f), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
                        tm.measure(about(proj), label).let { l -> drawText(l, topLeft = Offset(w - l.size.width, (y(proj) - l.size.height - 2.dp.toPx()).coerceAtLeast(0f))) }
                    }
                }
                val path = Path(); d.points.forEachIndexed { k, p -> if (k == 0) path.moveTo(x(p.min), y(p.v)) else path.lineTo(x(p.min), y(p.v)) }
                drawPath(path, if (steps) lineC else ink.copy(alpha = .85f), style = Stroke((if (steps) 2.4f else 1.6f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (steps) drawCircle(lineC, 4.dp.toPx(), Offset(x(d.points.last().min), y(d.points.last().v)))
                else d.points.forEach { p -> drawCircle(ink.copy(alpha = .6f), 2.dp.toPx(), Offset(x(p.min), y(p.v))) }
                d.check?.let { c ->
                    val o = Offset(x(c.min), y(c.v))
                    drawCircle(ink, 4.dp.toPx(), o); drawCircle(ink, 7.dp.toPx(), o, style = Stroke(1.4.dp.toPx()))
                    drawText(tm.measure("check ${fmt(c.v).substringBefore(' ')}", SkyType.Label.copy(color = ink)), topLeft = Offset(o.x + 9.dp.toPx(), o.y - 9.dp.toPx()))
                }
                listOf(if (steps) 0.0 else vs.min(), vs.max()).distinct().forEach { v ->
                    val l = tm.measure(fmt(v).substringBefore(' '), label); drawText(l, topLeft = Offset(w + 6.dp.toPx(), y(v) - l.size.height / 2f))
                }
                listOf(0, 6, 12, 18, 24).forEach { hh ->
                    val l = tm.measure(hh.toString().padStart(2, '0'), label)
                    drawText(l, topLeft = Offset((x(hh * 60) - l.size.width / 2f).coerceIn(0f, w - l.size.width), h + 2.dp.toPx()))
                }
            }
            Text(when {
                steps -> "— today · ┄ your usual day · band = most of your days" + if (proj != null) " · the rest as usual" else ""
                d.check != null -> "● every 30 min · ◉ morning check (for readiness) · shaded = asleep"
                else -> "● every 30 min · shaded = asleep"
            }, style = SkyType.Label, color = sub, modifier = Modifier.padding(top = 4.dp))
            if (!steps) Text("Your normal is for the day's value, so single readings are not marked.", style = SkyType.Label, color = sub, modifier = Modifier.padding(top = 2.dp))
        }
    }
    // asleep against awake (MD2), or what the rest of the day adds (MD4)
    val (t, l, v) = if (steps) Triple("If the rest goes as usual",
        d.usual?.let { "your full day is usually ${hundreds(it[24])}" } ?: "your usual day after $MIN_BASELINE_DAYS days with steps", proj?.let(::about) ?: "")
    else {
        val a = d.asleep
        val sl = d.points.filter { a != null && it.min in a }.map { it.v }; val aw = d.points.filter { a == null || it.min !in a }.map { it.v }
        Triple("Asleep and awake", listOfNotNull(sl.takeIf { it.isNotEmpty() }?.let { "asleep ${fmt(it.average())}" },
            aw.takeIf { it.isNotEmpty() }?.let { "awake ${fmt(it.average())}" }).joinToString(" · "), "")
    }
    if (l.isNotEmpty()) GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { }) {
            Column(Modifier.weight(1f)) { Text(t, style = SkyType.BodyStrong); Text(l, style = SkyType.Label, color = sub) }
            if (v.isNotEmpty()) Text(v, style = SkyType.BodyStrong)
        }
    }
}
