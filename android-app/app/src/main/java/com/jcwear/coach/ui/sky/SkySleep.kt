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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.SleepLabel
import com.jcwear.coach.domain.SleepPage
import com.jcwear.coach.domain.LabelKind
import com.jcwear.coach.domain.labelFor
import com.jcwear.coach.ui.SkyColors
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType
import com.jcwear.coach.ui.SleepTimesEditor
import com.jcwear.coach.ui.stageRuns
import java.time.Duration

/**
 * Sleep on the sky (lock plan step 5; boards s2 A, s3, s4 B, SC1), drawn inside [SkyTabs]. The pinned header names the night
 * and holds earlier / later (48 dp); the hero is the night's duration (number light, its word and detail fade over 90 px, SC1);
 * from the lip: the stages with hour lines, time in each stage against your normal, "Times right?"; then the last 30 nights
 * (the sleep line, bedtime and wake as bars with late nights hollow, the score, stages by week). Tap a night in any chart to open
 * it; the night shown is the bright mark in every chart. Every mark is the glass ink at a strength (S3); charts are hidden from
 * TalkBack, each card says its chart in one line. Every word comes from [SleepPage].
 */
@Composable
internal fun BoxScope.SkySleepPage(days: List<DayMetrics>, scroll: ScrollState, frame: SkyFrame, onSaveLabel: (SleepLabel) -> Unit,
    editNight: String? = null, onEditOpened: () -> Unit = {}) {
    val glass = LocalSkyGlass.current
    val look = glass?.look ?: SkyGlassLook.DEFAULT
    val density = LocalDensity.current
    val (pageH, statusH, navH, headerH) = frame
    val nights = remember(days) { SleepPage.nights(days) }
    var pick by rememberSaveable { mutableIntStateOf(-1) }
    val n = if (nights.isEmpty()) -1 else (if (pick in nights.indices) pick else nights.lastIndex)
    val night = remember(nights, n) { if (n < 0) null else SleepPage.night(nights, n, days) }
    val trends = remember(nights) { if (nights.isEmpty()) null else SleepPage.trends(nights) }
    var editing by remember { mutableStateOf(false) }
    // the morning notification's Edit: that night, its times editor open
    LaunchedEffect(editNight, nights) {
        val i = nights.indexOfLast { it.sleep?.sessionKey == editNight }
        if (editNight == null || i < 0) return@LaunchedEffect
        pick = i; editing = true; onEditOpened()
    }
    val tm = rememberTextMeasurer()

    Box(Modifier.fillMaxSize().padding(top = headerH).clipToBounds()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = navH + SkyShapes.Gap)) {
            // the hero: the night's duration; its word and detail fade over the first 90 px (SC1); left of x 262 while the moon is up
            Box(Modifier.fillMaxWidth().height(pageH * SkyShapes.LIP - headerH)) {
                Column(Modifier.padding(start = 19.dp, top = 4.dp).widthIn(max = maxSkyText(glass?.skyTextRight ?: 1f, 19.dp))
                    .semantics(mergeDescendants = true) { contentDescription = night?.let { "${it.hero.minutes?.let(SleepPage::hm) ?: ""}, ${it.hero.word}. ${it.hero.detail}" } ?: "No sleep recorded yet" }) {
                    Text(night?.hero?.minutes?.let { m -> buildAnnotatedString {
                        append("${m / 60}"); withStyle(SpanStyle(fontSize = .5.em, letterSpacing = 0.em)) { append("h") }
                        append((m % 60).toString().padStart(2, '0')); withStyle(SpanStyle(fontSize = .5.em, letterSpacing = 0.em)) { append("m") }
                    } } ?: buildAnnotatedString { append("—") }, style = SkyType.HeroNight, color = look.skyInk.primary)
                    Column(Modifier.graphicsLayer { alpha = 1f - (scroll.value / density.density / 90f).coerceIn(0f, 1f) }) {
                        Text(night?.hero?.word ?: "No sleep recorded yet", style = SkyType.HeroWord, color = look.skyInk.primary, modifier = Modifier.padding(start = 3.dp, top = 8.dp))
                        Text(night?.hero?.detail ?: "Wear your band tonight", style = SkyType.Body, color = look.skyInk.primary, modifier = Modifier.padding(start = 3.dp, top = 4.dp))
                    }
                }
            }
            if (night != null && trends != null) Column(Modifier.padding(horizontal = SkyShapes.Margin), verticalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
                StagesCard(night, look, tm)
                if (night.stages.isNotEmpty()) StageTimes(night, look)
                PartsCard(com.jcwear.coach.domain.Metrics.sleepScore.id, nights, n, look)   // CK2: how the score is made, check-in answer included
                TimesCard(night, look, onLooksRight = { val s = night.day.sleep!!; onSaveLabel(labelFor(s, LabelKind.CONFIRMED, s.startTime, s.endTime)) }, onEdit = { editing = true })
                Text("Last ${trends.nights.size} nights", style = SkyType.Label, color = look.ink.secondary, modifier = Modifier.padding(start = 10.dp, top = 6.dp))
                val sel = trends.nights.indexOfFirst { it.date == night.day.date }
                val open = { k: Int -> pick = nights.indexOfFirst { it.date == trends.nights[k].date } }
                val sums = SleepPage.summaries(trends)
                ChartCard("Sleep", trends.sleepHeader, sums[0], look, tm, 112.dp, trends, sel, open) { drawSleepLine(trends, sel, look, tm) }
                ChartCard("Bedtime and wake", trends.bedHeader, sums[1], look, tm, 150.dp, trends, sel, open) { drawBedBars(trends, sel, look, tm) }
                ChartCard("Sleep score", trends.scoreHeader, sums[2], look, tm, 84.dp, trends, sel, open) { drawScoreBars(trends, sel, look, tm) }
                WeeksCard(trends, sel, look, sums.drop(3).joinToString(" "))
            }
        }
    }
    // the pinned header (S2): the night, its date and times; earlier / later on the right
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = statusH + 4.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text(night?.title ?: "Sleep", style = SkyType.Title, color = look.skyInk.primary)
            night?.let { Text(it.subtitle, style = SkyType.Label, color = look.skyInk.primary, modifier = Modifier.padding(top = 2.dp)) }
        }
        if (n >= 0) {
            StepButton(-1, n > 0, "Earlier night", look) { pick = n - 1 }
            Spacer(Modifier.width(6.dp))
            StepButton(1, n < nights.lastIndex, "Later night", look) { pick = n + 1 }
        }
    }
    if (editing && night != null) SleepTimesEditor(night.day.sleep!!, onSaveLabel) { editing = false }
}

/** Earlier / later: 48 dp circles in the sky ink at 12% with a 28% ring; dimmed, not hidden, at the ends (S2). */
@Composable
internal fun StepButton(dir: Int, on: Boolean, label: String, look: SkyGlassLook, onClick: () -> Unit) {
    val ink = look.skyInk.primary
    Box(Modifier.size(48.dp).alpha(if (on) 1f else .38f).clip(CircleShape)
        .drawBehind { drawCircle(ink.copy(alpha = .12f)); drawCircle(ink.copy(alpha = .28f), radius = size.minDimension / 2 - .5.dp.toPx(), style = Stroke(1.dp.toPx())) }
        .clickable(enabled = on, role = Role.Button, onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label; if (!on) disabled() }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(22.dp)) {
            val u = size.width / 24f
            val p = Path().apply { if (dir < 0) { moveTo(14.5f * u, 5.5f * u); lineTo(8 * u, 12 * u); lineTo(14.5f * u, 18.5f * u) } else { moveTo(9.5f * u, 5.5f * u); lineTo(16 * u, 12 * u); lineTo(9.5f * u, 18.5f * u) } }
            drawPath(p, ink, style = Stroke(2.2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun CardHead(title: String, right: String, look: SkyGlassLook, strong: Boolean = false) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
    // the title keeps one line; the header beside it wraps if it must
    Text(title, style = if (strong) SkyType.BodyStrong else SkyType.Label, color = if (strong) look.ink.primary else look.ink.secondary, maxLines = 1)
    Text(right, style = SkyType.Label.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), color = look.ink.secondary, modifier = Modifier.weight(1f).padding(start = 12.dp))
}

/** The night's stages (S2): one row per stage (position carries it, not colour), a 1 px line and the hour at each full hour. */
@Composable
private fun StagesCard(night: SleepPage.Night, look: SkyGlassLook, tm: TextMeasurer) {
    val s = night.day.sleep!!
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "Stages, ${night.span}" }) {
            CardHead("Stages", night.span, look)
            if (night.stages.isEmpty()) {
                Text("Your band didn't record sleep stages this night.", style = SkyType.Body, modifier = Modifier.padding(top = 8.dp))
                return@Column
            }
            val runs = remember(s) { stageRuns(s.epochs, s.startTime) }
            val total = Duration.between(s.startTime, s.endTime).toMinutes().toFloat() + 1f
            val ink = look.ink.primary; val sub = look.ink.secondary
            Canvas(Modifier.fillMaxWidth().height(92.dp + 18.dp).padding(top = 8.dp).clearAndSetSemantics { }) {
                val left = 48.dp.toPx(); val w = size.width - left; val h = 92.dp.toPx(); val rh = h / 4
                listOf("Awake", "REM", "Light", "Deep").forEachIndexed { r, name ->
                    val l = tm.measure(name, SkyType.Label.copy(color = sub))
                    drawText(l, topLeft = Offset(0f, r * rh + (rh - l.size.height) / 2))
                }
                // hour lines and hours, behind the bars
                val first = s.startTime.withMinute(0).withSecond(0).plusHours(1)
                var t = first
                while (t.isBefore(s.endTime)) {
                    val x = left + Duration.between(s.startTime, t).toMinutes() / total * w
                    if (x > size.width - 8.dp.toPx()) break
                    drawLine(ink.copy(alpha = .16f), Offset(x, 0f), Offset(x, h), 1.dp.toPx())
                    val l = tm.measure(t.hour.toString().padStart(2, '0'), SkyType.Label.copy(color = sub))
                    drawText(l, topLeft = Offset((x - l.size.width / 2f).coerceIn(left, size.width - l.size.width), h + 2.dp.toPx()))
                    t = t.plusHours(1)
                }
                runs.forEach { (start, dur, lvl) ->
                    val x0 = left + start / total * w; val bw = (dur / total * w - 1.dp.toPx()).coerceAtLeast(1.5.dp.toPx())
                    drawRoundRect(ink.copy(alpha = if (lvl == 0) .45f else .85f), topLeft = Offset(x0, lvl * rh + rh * .18f), size = Size(bw, rh * .64f), cornerRadius = CornerRadius(3.dp.toPx()))
                }
            }
        }
    }
}

/** Time in each stage against your normal (S2). */
@Composable
private fun StageTimes(night: SleepPage.Night, look: SkyGlassLook) {
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Time in each stage", style = SkyType.Label, color = look.ink.secondary)
            night.stages.forEach { st ->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Bottom) {
                    Text(st.name, style = SkyType.BodyStrong)
                    Text("  ${st.vsNormal}", style = SkyType.Label, color = look.ink.secondary, modifier = Modifier.weight(1f).padding(bottom = 2.dp))
                    Text(SleepPage.hm(st.minutes), style = SkyType.BodyStrong)
                }
            }
        }
    }
}

/** "Times right?" with Edit and Looks right (S1); a confirmed or edited night says so and keeps Edit. */
@Composable
private fun TimesCard(night: SleepPage.Night, look: SkyGlassLook, onLooksRight: () -> Unit, onEdit: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().heightIn(min = 64.dp), padding = PaddingValues(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(night.labelStatus ?: "Times right?", style = SkyType.Body)
                Text(night.span, style = SkyType.Label, color = look.ink.secondary)
            }
            Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onEdit).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text("Edit", style = SkyType.BodyStrong)
            }
            if (night.labelStatus == null) {
                // a button on the glass: blue by day, a white pill at dusk and at night (DD1, NT1), as Today's
                val pill = look.night || look.good == SkyColors.GoodDusk
                Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).drawBehind { drawRect(if (pill) SkyColors.ButtonPill else SkyColors.ButtonBlue) }
                    .clickable(role = Role.Button, onClick = onLooksRight).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                    Text("Looks right", style = SkyType.BodyStrong, color = if (pill) SkyColors.ButtonPillInk else SkyColors.InkNightPrimary)
                }
            }
        }
    }
}

/** A chart card of the last 30 nights: title and header, the chart (tap a night to open it), the first and last night under it. */
@Composable
private fun ChartCard(
    title: String, right: String, summary: String, look: SkyGlassLook, tm: TextMeasurer, h: Dp, t: SleepPage.Trends, sel: Int,
    onOpen: (Int) -> Unit, draw: DrawScope.() -> Unit
) {
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = summary }) {
            CardHead(title, right, look, strong = true)
            Canvas(Modifier.fillMaxWidth().height(h).padding(top = 10.dp).clearAndSetSemantics { }
                .pointerInput(t, sel) { detectTapGestures { p -> val left = CHART_LEFT.toPx(); val k = ((p.x - left) / ((size.width - left) / t.nights.size)).toInt(); if (k in t.nights.indices && p.x >= left) onOpen(k) } }) { draw() }
            Row(Modifier.fillMaxWidth().padding(start = CHART_LEFT, top = 4.dp)) {
                Text(t.firstLabel, style = SkyType.Label, color = look.ink.secondary, modifier = Modifier.weight(1f))
                Text("Last night", style = SkyType.Label, color = look.ink.secondary)
            }
        }
    }
}

private val CHART_LEFT = 26.dp
private const val OTHER = .55f; private const val BAND = .10f; private const val GRID = .16f

private fun DrawScope.col(k: Int, n: Int): Pair<Float, Float> { val l = CHART_LEFT.toPx(); val bw = (size.width - l) / n; return l + k * bw to bw }

private fun DrawScope.grid(ys: List<Pair<Float, String>>, look: SkyGlassLook, tm: TextMeasurer) {
    val l = CHART_LEFT.toPx()
    ys.forEach { (y, label) ->
        drawLine(look.ink.primary.copy(alpha = GRID), Offset(l, y), Offset(size.width, y), 1.dp.toPx())
        if (label.isNotEmpty()) { val m = tm.measure(label, SkyType.Label.copy(color = look.ink.secondary)); drawText(m, topLeft = Offset(0f, y - m.size.height / 2f)) }
    }
}

private fun DrawScope.band(y0: Float, y1: Float, ink: Color) { val l = CHART_LEFT.toPx(); drawRect(ink.copy(alpha = BAND), Offset(l, minOf(y0, y1)), Size(size.width - l, kotlin.math.abs(y1 - y0))) }

private fun DrawScope.guide(k: Int, n: Int, ink: Color) {
    val (x, bw) = col(k, n); val cx = x + bw / 2
    drawLine(ink.copy(alpha = .30f), Offset(cx, 0f), Offset(cx, size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
}

/** Sleep (S4): one line through the nights on the range they use, your normal as a band, the night shown as a dot on a guide. */
private fun DrawScope.drawSleepLine(t: SleepPage.Trends, sel: Int, look: SkyGlassLook, tm: TextMeasurer) {
    val ink = look.ink.primary; val n = t.nights.size
    val lo = t.sleepLo.toDouble(); val span = (t.sleepHi - t.sleepLo).toDouble()
    fun y(m: Double) = (size.height - (m.coerceIn(lo, lo + span) - lo) / span * size.height).toFloat()
    // a line at each hour, labelled every hour up to a 4 h range, every other hour beyond it
    val every = if (span > 240) 2 else 1
    grid(((t.sleepLo + 59) / 60..t.sleepHi / 60).filter { it * 60 > t.sleepLo && it * 60 < t.sleepHi }.map { h -> y(h * 60.0) to (if (h % every == 0) "${h}h" else "") }, look, tm)
    band(y(t.sleepUsual + t.sleepSd), y(t.sleepUsual - t.sleepSd), ink)
    if (sel >= 0) guide(sel, n, ink)
    val p = Path(); t.sleepMin.forEachIndexed { k, m -> val (x, bw) = col(k, n); if (k == 0) p.moveTo(x + bw / 2, y(m.toDouble())) else p.lineTo(x + bw / 2, y(m.toDouble())) }
    drawPath(p, ink.copy(alpha = .9f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    if (sel >= 0) { val (x, bw) = col(sel, n); drawCircle(ink, 4.5.dp.toPx(), Offset(x + bw / 2, y(t.sleepMin[sel].toDouble()))) }
}

/** Bedtime and wake (S3 bars, the user's pick in S4): one bar per night on a clock from 22:00 to 09:00 or wider; asleep after midnight hollow. */
private fun DrawScope.drawBedBars(t: SleepPage.Trends, sel: Int, look: SkyGlassLook, tm: TextMeasurer) {
    val ink = look.ink.primary; val n = t.nights.size
    val t0 = t.clockLo.toFloat(); val t1 = t.clockHi.toFloat()
    fun y(m: Int) = (m.toFloat().coerceIn(t0, t1) - t0) / (t1 - t0) * size.height
    grid((t.clockLo / 60..t.clockHi / 60).filter { it % 2 == 0 && it * 60 > t.clockLo - 1 && it * 60 < t.clockHi }.map { h -> y(h * 60) to (h % 24).toString().padStart(2, '0') }, look, tm)
    t.nights.indices.forEach { k ->
        val (x, bw) = col(k, n); val a = y(t.bed[k]); val b = y(t.wake[k]); val c = ink.copy(alpha = if (k == sel) 1f else OTHER); val r = CornerRadius(2.dp.toPx())
        if (t.late[k]) { val s = 1.5.dp.toPx(); drawRoundRect(c, Offset(x + 1.dp.toPx() + s / 2, a + s / 2), Size(bw - 2.dp.toPx() - s, (b - a - s).coerceAtLeast(1f)), r, style = Stroke(s)) }
        else drawRoundRect(c, Offset(x + 1.dp.toPx(), a), Size(bw - 2.dp.toPx(), (b - a).coerceAtLeast(1f)), r)
    }
}

/** Sleep score (S3): bars from 40, your normal as a band. */
private fun DrawScope.drawScoreBars(t: SleepPage.Trends, sel: Int, look: SkyGlassLook, tm: TextMeasurer) {
    val ink = look.ink.primary; val n = t.nights.size
    fun y(v: Double) = (size.height - (v.coerceIn(40.0, 100.0) - 40) / 60 * size.height).toFloat()
    grid(listOf(y(60.0) to "60", y(80.0) to "80"), look, tm)
    if (t.scoreUsual != null && t.scoreSd != null) band(y(t.scoreUsual + t.scoreSd), y(t.scoreUsual - t.scoreSd), ink)
    t.score.forEachIndexed { k, v -> if (v != null) { val (x, bw) = col(k, n); val top = y(v.toDouble())
        drawRoundRect(ink.copy(alpha = if (k == sel) 1f else OTHER), Offset(x + 1.dp.toPx(), top), Size(bw - 2.dp.toPx(), size.height - top), CornerRadius(2.dp.toPx())) } }
}

/** Stages by week (S3): deep / REM / light as one bar per week, the shares written above it; the night's week bright. */
@Composable
private fun WeeksCard(t: SleepPage.Trends, sel: Int, look: SkyGlassLook, summary: String) {
    val selDate = t.nights.getOrNull(sel)?.date
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = summary }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHead("Stages by week", "share of time asleep", look, strong = true)
            t.weeks.forEach { w ->
                val on = w.nights.any { it.date == selDate }
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        val st = if (on) SkyType.Label.copy(fontWeight = FontWeight.Medium) else SkyType.Label
                        Text(w.label, style = st, color = if (on) look.ink.primary else look.ink.secondary, modifier = Modifier.weight(1f))
                        Text(w.text, style = st, color = if (on) look.ink.primary else look.ink.secondary, maxLines = 1)
                    }
                    Canvas(Modifier.fillMaxWidth().height(10.dp).padding(top = 0.dp).clearAndSetSemantics { }) {
                        var x = 0f
                        listOf(w.deep to .95f, w.rem to .66f, w.light to .46f).forEachIndexed { j, (v, a) ->
                            val ww = (v.toFloat() * size.width - if (j < 2) 3.dp.toPx() else 0f).coerceAtLeast(0f)
                            drawRoundRect(look.ink.primary.copy(alpha = a * (if (on) 1f else .85f)), Offset(x, 0f), Size(ww, size.height), CornerRadius(3.dp.toPx()))
                            x += v.toFloat() * size.width
                        }
                    }
                }
            }
        }
    }
}
