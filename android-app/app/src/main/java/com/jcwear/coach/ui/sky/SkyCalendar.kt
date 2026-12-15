package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jcwear.coach.domain.CalendarPage
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType
import java.time.YearMonth

/** The cloud of the boards' glyph (viewBox 26 × 20). */
private val CLOUD = PathParser().parsePathString("M4 12h10a3.5 3.5 0 0 0 0-7 5 5 0 0 0-9.6 1.3A2.9 2.9 0 0 0 4 12z").toPath()
private val SUN = com.jcwear.coach.ui.SkyColors.GlyphSun; private val WHITE = com.jcwear.coach.ui.SkyColors.GlyphCloud; private val GREY = com.jcwear.coach.ui.SkyColors.GlyphGrey

/** A day's sky as a glyph (md1, BD1, BD4): sun, sun and cloud, cloud, grey cloud; haze lines, rain, a bolt. Shape carries it. */
@Composable
internal fun SkyGlyph(g: CalendarPage.Glyph?, ink: Color, width: Dp = 26.dp) = Canvas(Modifier.size(width, width * 20 / 26).clearAndSetSemantics { }) {
    if (g == null) return@Canvas
    scale(size.width / 26f, size.height / 20f, pivot = Offset.Zero) {
        val st = Stroke(1.2f)
        fun cloud(x: Float, s: Float, fill: Color, ty: Float) = translate(x, ty) { scale(s, s, pivot = Offset.Zero) { drawPath(CLOUD, fill); drawPath(CLOUD, ink, style = Stroke(1.2f / s)) } }
        fun base() {
            val r = g.sky
            if (r == CalendarPage.Sky.SUN || r == CalendarPage.Sky.PARTLY) { drawCircle(SUN, 5f, Offset(11f, 9f)); drawCircle(ink, 5f, Offset(11f, 9f), style = st) }
            when (r) {
                CalendarPage.Sky.PARTLY -> cloud(7f, .9f, WHITE, 8f)
                CalendarPage.Sky.CLOUD -> cloud(2f, 1.15f, WHITE, 3f)
                CalendarPage.Sky.GREY -> cloud(2f, 1.15f, GREY, 3f)
                else -> {}
            }
        }
        when (g.wx) {
            null -> base()
            CalendarPage.Wx.HAZE -> {   // BD4: the day's own glyph, smaller, two haze lines under it
                translate(2.6f, -1.2f) { scale(.8f, .8f, pivot = Offset.Zero) { base() } }
                drawLine(ink, Offset(4f, 15.6f), Offset(22f, 15.6f), 1.3f, StrokeCap.Round)
                drawLine(ink, Offset(6f, 18.6f), Offset(20f, 18.6f), 1.3f, StrokeCap.Round)
            }
            else -> {
                cloud(2f, 1.15f, GREY, -1f)
                if (g.wx == CalendarPage.Wx.STORM) drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(13.5f, 13.2f); lineTo(11f, 16.6f); lineTo(14f, 16.6f); lineTo(11.8f, 19.8f) },
                    ink, style = Stroke(1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                else listOf(7.5f, 12f, 16.5f).forEach { x -> drawLine(ink, Offset(x, 14.2f), Offset(x - 1.1f, 17.8f), 1.4f, StrokeCap.Round) }
            }
        }
    }
}

/**
 * The Calendar sheet on the sky (md1, BD1, BD4): a glass sheet over the page, a month at a time (arrows, 48 dp), Monday first;
 * each day its number and its sky's glyph, today shaded; days ahead dimmed; the key; tap a day to open it in Today's layout.
 * Tapping outside the sheet closes it.
 */
@Composable
internal fun BoxScope.SkyCalendarSheet(days: List<DayMetrics>, look: SkyGlassLook, navH: Dp, onOpenDay: (Int) -> Unit, onClose: () -> Unit) {
    val last = days.last().date
    val firstMonth = YearMonth.from(days.firstOrNull { it.hasData }?.date ?: last)
    var ym by rememberSaveable { androidx.compose.runtime.mutableStateOf(YearMonth.from(last).toString()) }
    val month = CalendarPage.month(YearMonth.parse(ym))
    val glyphs = remember(days, ym) { (1..month.length).associateWith { n -> CalendarPage.glyph(days, month.ym.atDay(n)) } }
    val ink = look.ink.primary; val sub = look.ink.secondary
    Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close the calendar", onClick = onClose))
    GlassCard(Modifier.align(Alignment.BottomCenter).padding(start = SkyShapes.Margin, end = SkyShapes.Margin, bottom = navH + SkyShapes.Gap).fillMaxWidth()
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }, padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), kind = GlassKind.SHEET) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).drawBehind { drawRect(ink.copy(alpha = .3f)) })
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                StepButton(-1, month.ym > firstMonth, "Earlier month", look) { ym = month.ym.minusMonths(1).toString() }
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(month.title, style = SkyType.Title)
                    Text("Each day's sky, from your body", style = SkyType.Label, color = sub)
                }
                StepButton(1, month.ym < YearMonth.from(last), "Later month", look) { ym = month.ym.plusMonths(1).toString() }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, style = SkyType.Label, color = sub, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            }
            val cells = List(month.lead) { 0 } + (1..month.length).toList()
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    (week + List(7 - week.size) { 0 }).forEach { n ->
                        val date = if (n > 0) month.ym.atDay(n) else null
                        val idx = date?.let { d -> days.indexOfFirst { it.date == d } } ?: -1
                        val ahead = date != null && date.isAfter(last)
                        val isToday = date == last
                        Column(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(14.dp))
                            .drawBehind { if (isToday) drawRect(ink.copy(alpha = .08f)) }
                            .then(if (idx >= 0 && days[idx].hasData) Modifier.clickable(role = Role.Button, onClickLabel = "Open this day") { onOpenDay(idx) } else Modifier)
                            .semantics(mergeDescendants = true) { if (date != null) contentDescription = CalendarPage.spoken(date, glyphs[n]) },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            if (n > 0) {
                                Text("$n", style = if (isToday) SkyType.BodyStrong else SkyType.Body, color = ink, modifier = Modifier.alpha(if (ahead) .4f else 1f))
                                if (!ahead) SkyGlyph(glyphs[n], ink, 22.dp) else Spacer(Modifier.height(17.dp))
                            }
                        }
                    }
                }
            }
            // the key: the four skies, then the body's weather when this month has any
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(CalendarPage.Sky.SUN to "80+", CalendarPage.Sky.PARTLY to "65–79", CalendarPage.Sky.CLOUD to "50–64", CalendarPage.Sky.GREY to "under 50").forEach { (s, t) ->
                    Row(verticalAlignment = Alignment.CenterVertically) { SkyGlyph(CalendarPage.Glyph(s), ink, 22.dp); Spacer(Modifier.width(4.dp)); Text(t, style = SkyType.Label, color = sub) }
                }
            }
            val wxs = glyphs.values.mapNotNull { it?.wx }.toSet()
            if (wxs.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp)) {
                listOf(CalendarPage.Wx.HAZE to "Skin temp and resting HR a little up", CalendarPage.Wx.RAIN to "Both up: your body may be fighting something",
                    CalendarPage.Wx.STORM to "Both up, and readiness under 35").filter { it.first in wxs }.forEach { (w, t) ->
                    Row(verticalAlignment = Alignment.CenterVertically) { SkyGlyph(CalendarPage.Glyph(if (w == CalendarPage.Wx.HAZE) CalendarPage.Sky.PARTLY else CalendarPage.Sky.GREY, w), ink, 22.dp)
                        Spacer(Modifier.width(6.dp)); Text(t, style = SkyType.Label, color = sub) }
                }
            }
            Text("Tap a day to open it", style = SkyType.Label.copy(fontWeight = FontWeight.Medium), color = sub, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
        }
    }
}
