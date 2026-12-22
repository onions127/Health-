package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.MorningCheck
import com.jcwear.coach.domain.TodayModel
import com.jcwear.coach.domain.TodayModels
import com.jcwear.coach.ui.LocalWeightLogger
import com.jcwear.coach.ui.MainTab
import com.jcwear.coach.ui.SkyColors
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType
import kotlinx.coroutines.delay
import java.time.LocalTime

/**
 * Today on the sky (lock plan step 5, first screen; boards wt1, mc2, LT1, BD6, FW1, VP1, UH1), drawn inside [SkyTabs]. The header
 * stays pinned and the page clips under it; the hero's word and detail fade over the first 90 px of scroll and the number scrolls
 * off (SC1). A card on the lip (sync failed, likely illness, the morning check) turns the tiles compact so the page still fits
 * (LT1 B). Every word comes from [TodayModels.today].
 */
@Composable
internal fun BoxScope.SkyTodayPage(
    days: List<DayMetrics>, body: com.jcwear.coach.domain.sky.BodyInputs, check: MorningCheck?, syncFailed: String?, hour: Double,
    scroll: ScrollState, frame: SkyFrame,
    onStartCheck: () -> Unit, onRetrySync: () -> Unit, onOpenMetric: (String) -> Unit,
    /** A past day opened from the Calendar (BD4): today's date, and the way back. */
    lookingBackFrom: java.time.LocalDate? = null, onBackToToday: () -> Unit = {},
    /** The gear (SE1): Settings is no longer a tab. */
    onOpenSettings: () -> Unit = {},
    /** The header line once the check is done reopens its result (MC2). */
    onOpenCheck: () -> Unit = {},
    /** The band's battery beside the cog (the user, 2026-12-04: the old design's icon and percent, on Today). */
    battery: Int? = null,
    /** The last sync under the battery: the short text shown, and the full one for TalkBack. */
    sync: Pair<String, String>? = null,
) {
    val m = remember(days, check, syncFailed, (hour * 4).toInt(), lookingBackFrom) { TodayModels.today(days, hour, check, syncFailed, lookingBackFrom = lookingBackFrom) }
    var explain by remember { mutableStateOf(false) }
    val logger = LocalWeightLogger.current
    val density = LocalDensity.current
    val glass = LocalSkyGlass.current
    val look = glass?.look ?: SkyGlassLook.DEFAULT
    // tapping the sky explains each layer at this hour (D4), from the current body: the sky keeps the day's settled body
    // (SkyBakes.settle), which differs from it only in ways that add or remove no layer (DaySky.material), so the words match
    // both the sky and the numbers on the page
    val reading = remember(body, (hour * 6).toInt()) { com.jcwear.coach.domain.sky.DaySky(body).result(hour) }
    val (pageH, statusH, navH, headerH) = frame
    // LT1 B: compact tiles while a card sits on the lip, and whenever the full tiles would run under the tab bar (a phone
    // shorter than the boards' 915 dp frame, e.g. the S21 at 360 x 780 dp)
    // CK1 B: the felt check-in, one question at a time, on today's page; then its answers with Change (CK2)
    val saveCheckIn = LocalCheckIn.current
    val today = days.lastOrNull()
    val checkIn = today?.takeIf { lookingBackFrom == null && saveCheckIn != null && it.hasData }   // folds to a summary once done (CK2)
    val full = pageH * SkyShapes.LIP + 104.dp + 212.dp + 84.dp + SkyShapes.Gap * 3 + (if (m.lip != null) 64.dp + SkyShapes.Gap else 0.dp) +
        (if (checkIn != null) CHECK_IN_H + SkyShapes.Gap else 0.dp)
    val compact = m.lip != null || checkIn != null || full > pageH - navH
    Box(Modifier.fillMaxSize().padding(top = headerH).clipToBounds()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = navH + SkyShapes.Gap)) {
            // the hero: the number scrolls off; its word and detail fade over the first 90 CSS px (SC1). Tap the sky to explain it (D4)
            Box(Modifier.fillMaxWidth().height(pageH * SkyShapes.LIP - headerH)
                .clickable(onClickLabel = "Explain the sky") { explain = !explain }
                .semantics { contentDescription = "Readiness ${m.hero.number}, ${m.hero.word}. ${m.hero.detail}. ${reading.talkback}" }) {
                Column(Modifier.padding(start = 18.dp, top = 4.dp).widthIn(max = maxSkyText(glass?.skyTextRight ?: 1f, 18.dp))) {
                    Text(m.hero.number, style = SkyType.Hero, color = look.skyInk.primary)
                    Column(Modifier.graphicsLayer { alpha = 1f - (scroll.value / density.density / 90f).coerceIn(0f, 1f) }) {
                        Text(m.hero.word, style = SkyType.HeroWord, color = look.skyInk.primary, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                        Text(m.hero.detail, style = SkyType.Body, color = look.skyInk.primary, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                    }
                }
            }
            Column(Modifier.padding(horizontal = SkyShapes.Margin), verticalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
                m.lip?.let { LipCard(it, look) { when (it.kind) { TodayModel.LipKind.SYNC -> onRetrySync(); TodayModel.LipKind.ILLNESS -> explain = true; TodayModel.LipKind.CHECK -> onStartCheck() } } }
                checkIn?.let { d -> CheckInCard(d.checkIn ?: com.jcwear.coach.domain.CheckIn(), look) { saveCheckIn?.invoke(d.date, it) } }
                // BD4: a past day's week carries each day's sky
                WeekStrip(m.week, look, lookingBackFrom?.let { _ -> (6 downTo 0).map { k -> com.jcwear.coach.domain.CalendarPage.glyph(days, days.last().date.minusDays(k.toLong())) } }) { onOpenMetric("readiness") }
                Tiles(m, compact, look, onOpenMetric)
                // Log weight lives on the cards (TD2, the user: over the sky it interrupted the scene)
                WeightCard(m, look, if (lookingBackFrom == null) ({ logger?.open() }) else null) { onOpenMetric("weight") }
            }
        }
    }
    Header(m, look, Modifier.padding(start = 20.dp, end = 20.dp, top = statusH + 4.dp), lookingBackFrom != null, onBackToToday, if (m.headerCheckDone) onOpenCheck else onStartCheck, onOpenSettings, battery, sync)
    if (explain) Explain(reading.notes, look, Modifier.padding(start = SkyShapes.Margin, end = SkyShapes.Margin, top = headerH + 8.dp)) { explain = false }
}

/** Sky text keeps left of x 262 of 412 while the moon is up (the moon rule). */
@Composable
internal fun maxSkyText(fraction: Float, start: Dp): Dp = if (fraction >= 1f) Dp.Infinity else androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp * fraction - start

@Composable
private fun Header(m: TodayModel, look: SkyGlassLook, modifier: Modifier, past: Boolean, onBackToToday: () -> Unit, onOpenCheck: () -> Unit, onOpenSettings: () -> Unit, battery: Int?, sync: Pair<String, String>?) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // the check's line opens it: its result once done (MC2), else its start, also when a sync or illness card holds the lip
        val reopen = m.headerCheckDone && !past
        val isCheck = m.headerCheckDone || m.headerLine.startsWith("Morning check")
        val tap = !past && isCheck
        Column(Modifier.weight(1f).heightIn(min = 48.dp)
            .then(if (tap) Modifier.clickable(role = Role.Button, onClickLabel = "Open the morning check", onClick = onOpenCheck) else Modifier)
            .semantics { heading() }, verticalArrangement = Arrangement.Center) {
            Text(m.date, style = SkyType.Title, color = look.skyInk.primary)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                if (isCheck) { CheckMark(m.headerCheckDone, look.skyInk.primary); Spacer(Modifier.width(4.dp)) }
                Text(m.headerLine + if (reopen) "  ›" else "", style = SkyType.Label, color = look.skyInk.primary)
            }
        }
        // Settings' cog top right (TD2, the user); a past day: back (BD4)
        if (past) SkyButton("Back to today", onBackToToday) else {
            Column(horizontalAlignment = Alignment.End) {
                BandBattery(battery, look)
                sync?.let { (short, full) -> Text(short, style = SkyType.Label, color = look.skyInk.primary, maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp).semantics { contentDescription = full }) }
            }
            GearButton(look, onOpenSettings)
        }
    }
}

/** The band's battery in the sky ink (the old BatteryBadge's icon and percent): the outline, a fill to the level, the number; "—" unknown. */
@Composable
private fun BandBattery(pct: Int?, look: SkyGlassLook) {
    val ink = look.skyInk.primary
    val low = pct != null && pct < com.jcwear.coach.domain.SettingsPage.LOW_BATTERY
    Row(Modifier.semantics(mergeDescendants = true) {
        contentDescription = pct?.let { "Band battery $it percent" + if (low) ", charge your band" else "" } ?: "Band battery unknown"
    }, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 22.dp, height = 12.dp)) {
            val s = 1.5.dp.toPx(); val nub = 2.dp.toPx(); val w = size.width - nub - 1.dp.toPx()
            drawRoundRect(ink, topLeft = Offset(s / 2, s / 2), size = Size(w - s, size.height - s), cornerRadius = CornerRadius(2.5.dp.toPx()), style = Stroke(s))
            drawRoundRect(ink, topLeft = Offset(size.width - nub, size.height * .32f), size = Size(nub, size.height * .36f), cornerRadius = CornerRadius(1.dp.toPx()))
            if (pct != null) drawRect(ink, topLeft = Offset(s * 2, s * 2), size = Size((w - s * 4) * pct.coerceIn(0, 100) / 100f, size.height - s * 4))
        }
        Text(pct?.let { "$it%" } ?: "—", style = SkyType.Label.copy(fontWeight = FontWeight.Medium), color = ink, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun CheckMark(done: Boolean, c: Color) = Canvas(Modifier.size(14.dp)) {
    val w = 1.7.dp.toPx()
    if (done) {
        val p = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * .19f, size.height * .53f); lineTo(size.width * .39f, size.height * .73f); lineTo(size.width * .81f, size.height * .3f) }
        drawPath(p, c, style = Stroke(w, cap = StrokeCap.Round))
    } else drawCircle(c, radius = size.minDimension * .35f, style = Stroke(w))
}

@Composable
private fun ScaleIcon(c: Color) = Canvas(Modifier.size(14.dp)) {
    val w = 1.6.dp.toPx(); val i = size.width * .14f
    drawRoundRect(c, topLeft = Offset(i, i), size = Size(size.width - 2 * i, size.height - 2 * i), cornerRadius = CornerRadius(size.width * .19f), style = Stroke(w))
    drawArc(c, 200f, 140f, false, topLeft = Offset(size.width * .3f, size.height * .3f), size = Size(size.width * .4f, size.height * .4f), style = Stroke(w, cap = StrokeCap.Round))
}

@Composable
private fun LipCard(l: TodayModel.Lip, look: SkyGlassLook, onAction: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().height(64.dp), padding = PaddingValues(start = 16.dp, end = 8.dp)) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(l.title, style = if (l.kind == TodayModel.LipKind.CHECK) SkyType.Body else SkyType.BodyStrong, maxLines = 1)
                Text(l.line, style = SkyType.Label, color = look.ink.secondary, maxLines = 1)
            }
            GlassButton(l.action, look, onClick = onAction)
        }
    }
}

/** A button on the glass: blue by day, a white pill at dusk and at night (DD1, NT1); 48 dp. */
@Composable
private fun GlassButton(label: String, look: SkyGlassLook, icon: (@Composable (Color) -> Unit)? = null, onClick: () -> Unit) {
    val pill = look.night || look.good == SkyColors.GoodDusk
    val ink = if (pill) SkyColors.ButtonPillInk else SkyColors.InkNightPrimary
    Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).drawBehind { drawRect(if (pill) SkyColors.ButtonPill else SkyColors.ButtonBlue) }
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        icon?.let { it(ink); Spacer(Modifier.width(6.dp)) }
        Text(label, style = SkyType.BodyStrong, color = ink)
    }
}

/** Weight on the cards (TD2): the latest entry and when, and Log weight (WT1's sheet); the card opens the weight page. */
@Composable
private fun WeightCard(m: TodayModel, look: SkyGlassLook, onLog: (() -> Unit)?, onOpen: () -> Unit) {
    val units = com.jcwear.coach.ui.LocalUnitSystem.current
    val value = m.weightKg?.let { com.jcwear.coach.domain.Units.weightNumber(it, units) + " " + com.jcwear.coach.domain.Units.weightUnit(units) } ?: "—"
    GlassCard(Modifier.fillMaxWidth().height(76.dp), padding = PaddingValues(start = 16.dp, end = 8.dp), onClickLabel = "Open weight", onClick = onOpen) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row {
                    Text("Weight", style = SkyType.Label, color = look.ink.secondary)
                    Text(" · " + m.weightWhen, style = SkyType.Label, color = look.ink.secondary, maxLines = 1)
                }
                Text(value, style = SkyType.Value, maxLines = 1)
            }
            if (onLog != null) GlassButton("Log weight", look, { ScaleIcon(it) }, onLog)
        }
    }
}

@Composable
private fun WeekStrip(week: List<Pair<String, String>>, look: SkyGlassLook, glyphs: List<com.jcwear.coach.domain.CalendarPage.Glyph?>?, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().height(104.dp), padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), onClickLabel = "Open readiness", onClick = onClick) {
        Column {
            Text(if (glyphs != null) "That week" else "Readiness this week", style = SkyType.Label, color = look.ink.secondary)
            Row(Modifier.fillMaxWidth().padding(top = if (glyphs != null) 4.dp else 10.dp)) {
                week.forEachIndexed { i, (d, v) ->
                    val today = i == week.lastIndex
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(d, style = if (today) SkyType.Label.copy(fontWeight = FontWeight.Medium) else SkyType.Label, color = if (today) look.ink.primary else look.ink.secondary)
                        if (glyphs != null) SkyGlyph(glyphs[i], look.ink.primary)
                        Text(v, style = SkyType.BodyStrong, textAlign = TextAlign.Center, modifier = Modifier.padding(top = if (glyphs != null) 0.dp else 12.dp))
                    }
                }
            }
        }
    }
}

/** The tiles (wt1): Sleep tall on the left, Steps and HRV on the right, Daily score across; compact while a card sits on the lip (LT1 B). */
@Composable
private fun Tiles(m: TodayModel, compact: Boolean, look: SkyGlassLook, onOpenMetric: (String) -> Unit) {
    val sideH = if (compact) 76.dp else 100.dp
    Row(horizontalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
        GlassCard(Modifier.weight(1f).height(sideH * 2 + SkyShapes.Gap), onClickLabel = "Open sleep", onClick = { onOpenMetric("sleep") }) {
            Column {
                Text(m.sleep.label, style = SkyType.Label, color = look.ink.secondary)
                Text(m.sleep.value, style = SkyType.Value, modifier = Modifier.padding(top = 2.dp))
                m.sleep.sub?.let { Text(it, style = SkyType.Body) }
                m.sleep.sub2?.let { Text(it, style = SkyType.Label, color = look.ink.secondary) }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
            SideTile(m.steps, compact, sideH, look) { onOpenMetric("steps") }
            SideTile(m.hrv, compact, sideH, look) { onOpenMetric("hrv") }
        }
    }
    GlassCard(Modifier.fillMaxWidth().height(84.dp), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), onClickLabel = "Open daily score", onClick = { onOpenMetric("daily") }) {
        Column {
            Row(Modifier.fillMaxWidth()) {
                Text(m.daily.label, style = SkyType.Label, color = look.ink.secondary, modifier = Modifier.weight(1f))
                m.daily.sub?.let { Text(it, style = SkyType.Label, color = look.ink.secondary) }
            }
            Text(m.daily.value, style = SkyType.Value)
        }
    }
}

@Composable
private fun SideTile(t: TodayModel.Tile, compact: Boolean, h: Dp, look: SkyGlassLook, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().height(h), padding = PaddingValues(horizontal = 16.dp, vertical = if (compact) 12.dp else 14.dp),
        onClickLabel = "Open ${t.label}", onClick = onClick) {
        // good/bad on the glass, measured for this hour (GlassRule's tone), only outside the normal
        val subColor = when (t.tone) { 1 -> look.good; -1 -> look.bad; else -> look.ink.secondary }
        Column {
            Row(Modifier.fillMaxWidth()) {
                Text(t.label, style = SkyType.Label, color = look.ink.secondary, modifier = Modifier.weight(1f))
                if (compact) t.sub?.let { Text(it, style = SkyType.Label, color = subColor, maxLines = 1) }   // LT1 B: the note on the label line
            }
            Text(t.value, style = SkyType.Value, maxLines = 1)
            if (!compact) t.sub?.let { Text(it, style = SkyType.Label, color = subColor, maxLines = 1) }
        }
    }
}

/** Tap the sky to explain it (D4): BodySky's notes, one per layer, on the glass. */
@Composable
private fun Explain(notes: List<String>, look: SkyGlassLook, modifier: Modifier, onClose: () -> Unit) {
    GlassCard(modifier.fillMaxWidth(), onClickLabel = "Close", onClick = onClose, kind = GlassKind.SHEET) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Today's sky", style = SkyType.Title)
            notes.forEach { Text(it, style = SkyType.Body, color = look.ink.primary) }
            Text("Tap to close", style = SkyType.Label, color = look.ink.secondary)
        }
    }
}

/**
 * The tab bar on glass (its own measured strength, at least 30%), a light top edge. The app's tabs for now (Today, Trends,
 * Coach, Settings); the boards' Sleep tab and Settings' gear on Today come with those screens.
 */
@Composable
internal fun GlassNav(active: MainTab, look: SkyGlassLook, onSelect: (MainTab) -> Unit, navH: Dp, gestureH: Dp, modifier: Modifier) {
    val glass = LocalSkyGlass.current
    // the boards' four tabs; Settings opens from the gear on Today (SE1), and no tab is lit there
    val tabs = listOf(MainTab.TODAY to "Today", MainTab.SLEEP to "Sleep", MainTab.TRENDS to "Trends", MainTab.COACH to "Coach")
    Row(modifier.fillMaxWidth().height(navH).skyGlass(glass, look, GlassKind.NAV, radius = 0.dp)
        .drawBehind { drawLine(if (look.night) SkyColors.NavEdgeNight else SkyColors.NavEdgeDay, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }) {
        tabs.forEach { (tab, label) ->
            val on = tab == active
            Box(Modifier.weight(1f).fillMaxSize().clickable(role = Role.Tab) { onSelect(tab) }.semantics { selected = on }.padding(bottom = gestureH / 2), contentAlignment = Alignment.Center) {
                if (on) Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(24.dp, 3.dp).clip(RoundedCornerShape(2.dp)).drawBehind { drawRect(look.ink.primary) })
                Text(label, style = if (on) SkyType.Label.copy(fontWeight = FontWeight.Medium) else SkyType.Label, color = if (on) look.ink.primary else look.ink.secondary,
                    modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}

/** Settings on Today (SE1, TD2): a plain cog in the sky ink, top right in the header, a 48 dp target; no ring over the scene. */
@Composable
private fun GearButton(look: SkyGlassLook, onClick: () -> Unit) {
    val ink = look.skyInk.primary
    Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
        .clickable(role = Role.Button, onClickLabel = "Open settings", onClick = onClick).semantics { contentDescription = "Settings" }, contentAlignment = Alignment.Center) {
        // a cog (TD2): one solid body, six square teeth, a round hole
        Canvas(Modifier.size(24.dp)) {
            val c = Offset(size.width / 2, size.height / 2); val ro = size.width * .47f; val ri = size.width * .36f
            fun p(r: Float, ang: Double) = Offset(c.x + (r * kotlin.math.cos(ang)).toFloat(), c.y + (r * kotlin.math.sin(ang)).toFloat())
            val body = androidx.compose.ui.graphics.Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                for (k in 0 until 6) {
                    val a = Math.toRadians(k * 60.0 - 90.0); val t = Math.toRadians(13.0); val s = Math.toRadians(17.0)
                    val pts = listOf(p(ri, a - s), p(ro, a - t), p(ro, a + t), p(ri, a + s))
                    if (k == 0) moveTo(pts[0].x, pts[0].y) else lineTo(pts[0].x, pts[0].y)
                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                }
                close()
                addOval(androidx.compose.ui.geometry.Rect(c, size.width * .15f))
            }
            drawPath(body, ink)
        }
    }
}

/** CK1: saves a day's check-in; provided by MainDashboardScreen. Null in previews and tests: no card. */
val LocalCheckIn = androidx.compose.runtime.staticCompositionLocalOf<((java.time.LocalDate, com.jcwear.coach.domain.CheckIn) -> Unit)?> { null }

private val CHECK_IN_H = 118.dp
private typealias CI = com.jcwear.coach.domain.CheckIn

/**
 * CK1 B / CK2: the next unanswered question (sleep, soreness, overall, then "How sick?" after Sick) as 48 dp word pills with
 * Skip; a tap saves and moves on. Once all are answered: one line of answers with Change, which shows every question with
 * its answer picked (a tap saves) until Done.
 */
@Composable
private fun CheckInCard(c: CI, look: SkyGlassLook, onSave: (CI) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val qs = listOfNotNull(
        CheckInQ("How did you sleep?", CI.SLEEP_WORDS, c.sleep) { i: Int -> c.copy(sleep = i, atMs = now) },
        CheckInQ("Any soreness?", CI.SORE_WORDS, c.sore) { i: Int -> c.copy(sore = i, atMs = now) },
        CheckInQ("How do you feel overall?", CI.FEEL_WORDS, c.feel) { i: Int -> c.copy(feel = i, sick = if (i == CI.SICK) c.sick else null, atMs = now) },
        if (c.isSick) CheckInQ("How sick?", CI.SICK_WORDS, c.sick) { i: Int -> c.copy(sick = i, atMs = now) } else null
    )
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, end = 14.dp, top = 6.dp, bottom = 12.dp)) {
        Column {
            when {
                editing -> {
                    // Done at the top, so it never sits below the fold when "How sick?" adds a row (CK2)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("This morning", style = SkyType.Label, color = look.ink.secondary, modifier = Modifier.weight(1f))
                        QuietAction("Done", "Done changing answers", look) { editing = false }
                    }
                    qs.forEach { q -> Text(q.title, style = SkyType.Body, modifier = Modifier.padding(top = 6.dp)); WordPills(q.words, q.picked, look) { onSave(q.put(it)) } }
                }
                !c.done -> {
                    val n = qs.indexOfFirst { it.picked == null }; val q = qs[n]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(q.title, style = SkyType.Body, modifier = Modifier.weight(1f), maxLines = 1)
                        QuietAction("${n + 1} of ${qs.size} · Skip", "Skip this question", look) { onSave(q.put(CI.SKIPPED)) }
                    }
                    WordPills(q.words, null, look) { onSave(q.put(it)) }
                }
                else -> Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("This morning", style = SkyType.Label, color = look.ink.secondary)
                        Text(c.summary(), style = SkyType.Body, maxLines = 2)
                    }
                    QuietAction("Change", "Change your answers", look) { editing = true }
                }
            }
        }
    }
}

private class CheckInQ(val title: String, val words: List<String>, val picked: Int?, val put: (Int) -> CI)

@Composable
private fun QuietAction(label: String, a11y: String, look: SkyGlassLook, onClick: () -> Unit) =
    Text(label, style = SkyType.Label, color = look.ink.secondary,
        modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClickLabel = a11y, onClick = onClick).padding(horizontal = 8.dp).wrapContentHeight(Alignment.CenterVertically))

/** Word pills, 48 dp; more than five words go in rows of three. The picked one is solid (blue by day, the white pill at night). */
@Composable
private fun WordPills(words: List<String>, picked: Int?, look: SkyGlassLook, onPick: (Int) -> Unit) {
    val pill = look.night || look.good == SkyColors.GoodDusk
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        words.indices.chunked(if (words.size > 5) 3 else words.size).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { i ->
                    val on = i == picked
                    Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp))
                        .then(if (on) Modifier.drawBehind { drawRect(if (pill) SkyColors.ButtonPill else SkyColors.ButtonBlue) }
                              else Modifier.border(1.5.dp, look.ink.primary.copy(alpha = .3f), RoundedCornerShape(24.dp)))
                        .clickable(role = Role.Button, onClickLabel = words[i]) { onPick(i) }
                        .semantics { selected = on }, contentAlignment = Alignment.Center) {
                        Text(words[i], style = SkyType.Label, maxLines = 1,
                            color = if (on) (if (pill) SkyColors.ButtonPillInk else SkyColors.InkNightPrimary) else look.ink.primary)
                    }
                }
            }
        }
    }
}
