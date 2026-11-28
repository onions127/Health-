package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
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
 * Today on the sky (lock plan step 5, first screen; boards wt1, mc2, LT1, BD6, FW1, VP1, UH1). Shown for the Today tab while
 * "Sky (preview)" is on. The header stays pinned and the page clips under it; the hero's word and detail fade over the first
 * 90 px of scroll and the number scrolls off (SC1). A card on the lip (sync failed, likely illness, the morning check) turns
 * the tiles compact so the page still fits (LT1 B). Every word comes from [TodayModels.today].
 */
@RequiresApi(29)
@Composable
fun SkyTodayScreen(
    days: List<DayMetrics>, check: MorningCheck?, syncFailed: String?,
    onSelectTab: (MainTab) -> Unit, onStartCheck: () -> Unit, onRetrySync: () -> Unit, onWhy: () -> Unit, onOpenMetric: (String) -> Unit,
) {
    val scroll = rememberScrollState()
    // the clock's hour, for the steps pace and the morning card (the sky follows the clock in SkyHost)
    val hour by produceState(LocalTime.now().let { it.hour + it.minute / 60.0 }) {
        while (true) { delay(60_000L - (System.currentTimeMillis() % 60_000L)); value = LocalTime.now().let { it.hour + it.minute / 60.0 } }
    }
    val m = remember(days, check, syncFailed, (hour * 4).toInt()) { TodayModels.today(days, hour, check, syncFailed) }
    // the whole body's sky (BL1): SkyHost draws it, and tapping the sky explains each layer at this hour (D4)
    val body = remember(days) { TodayModels.bodyInputs(days) }

    var explain by remember { mutableStateOf(false) }
    val logger = LocalWeightLogger.current
    val density = LocalDensity.current

    SkyHost(body, scroll) { pageH ->
        val glass = LocalSkyGlass.current
        val look = glass?.look ?: SkyGlassLook.DEFAULT
        // explained from the current body: the sky keeps the day's settled body (SkyBakes.settle), which differs from it only in
        // ways that add or remove no layer (DaySky.material), so the words match both the sky and the numbers on the page
        val reading = remember(body, (hour * 6).toInt()) { com.jcwear.coach.domain.sky.DaySky(body).result(hour) }
        // edge to edge (SkyHost): the page is the boards' 412 × 915 frame, status bar and gesture area included
        val statusH = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
        val gestureH = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val navH = maxOf(64.dp, 48.dp + gestureH)
        val headerH = statusH + 72.dp                                   // the board's header ends at y 108 under a 36 dp status bar
        // LT1 B: compact tiles while a card sits on the lip, and whenever the full tiles would run under the tab bar (a phone
        // shorter than the boards' 915 dp frame, e.g. the S21 at 360 x 780 dp)
        val full = pageH * SkyShapes.LIP + 104.dp + 212.dp + 84.dp + SkyShapes.Gap * 3 + (if (m.lip != null) 64.dp + SkyShapes.Gap else 0.dp)
        val compact = m.lip != null || full > pageH - navH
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
                    m.lip?.let { LipCard(it, look) { when (it.kind) { TodayModel.LipKind.SYNC -> onRetrySync(); TodayModel.LipKind.ILLNESS -> onWhy(); TodayModel.LipKind.CHECK -> onStartCheck() } } }
                    WeekStrip(m.week, look) { onOpenMetric("readiness") }
                    Tiles(m, compact, look, onOpenMetric)
                }
            }
        }
        Header(m, look, Modifier.padding(start = 20.dp, end = 20.dp, top = statusH + 4.dp)) { logger?.open() }
        if (explain) Explain(reading.notes, look, Modifier.padding(start = SkyShapes.Margin, end = SkyShapes.Margin, top = headerH + 8.dp)) { explain = false }
        GlassNav(MainTab.TODAY, look, onSelectTab, navH, gestureH, Modifier.align(Alignment.BottomCenter))
    }
}

/** Sky text keeps left of x 262 of 412 while the moon is up (the moon rule). */
@Composable
private fun maxSkyText(fraction: Float, start: Dp): Dp = if (fraction >= 1f) Dp.Infinity else androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp * fraction - start

@RequiresApi(29)
@Composable
private fun Header(m: TodayModel, look: SkyGlassLook, modifier: Modifier, onLogWeight: () -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics { heading() }) {
            Text(m.date, style = SkyType.Title, color = look.skyInk.primary)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                if (!m.headerLine.startsWith("Day ")) { CheckMark(m.headerCheckDone, look.skyInk.primary); Spacer(Modifier.width(4.dp)) }
                Text(m.headerLine, style = SkyType.Label, color = look.skyInk.primary)
            }
        }
        // Log weight (WT1): the button over the sky takes the first fill that reaches 3.1:1 against the sky behind it
        Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).drawBehind { drawRect(look.buttonFill) }
            .clickable(role = Role.Button, onClick = onLogWeight).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            ScaleIcon(look.buttonInk); Spacer(Modifier.width(6.dp))
            Text("Log weight", style = SkyType.BodyStrong, color = look.buttonInk)
        }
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

@RequiresApi(29)
@Composable
private fun LipCard(l: TodayModel.Lip, look: SkyGlassLook, onAction: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().height(64.dp), padding = PaddingValues(start = 16.dp, end = 8.dp)) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(l.title, style = if (l.kind == TodayModel.LipKind.CHECK) SkyType.Body else SkyType.BodyStrong, maxLines = 1)
                Text(l.line, style = SkyType.Label, color = look.ink.secondary, maxLines = 1)
            }
            // a button on the glass: blue by day, a white pill at dusk and at night (DD1, NT1)
            val pill = look.night || look.good == SkyColors.GoodDusk
            Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).drawBehind { drawRect(if (pill) SkyColors.ButtonPill else SkyColors.ButtonBlue) }
                .clickable(role = Role.Button, onClick = onAction).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                Text(l.action, style = SkyType.BodyStrong, color = if (pill) SkyColors.ButtonPillInk else SkyColors.InkNightPrimary)
            }
        }
    }
}

@RequiresApi(29)
@Composable
private fun WeekStrip(week: List<Pair<String, String>>, look: SkyGlassLook, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().height(104.dp), padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), onClickLabel = "Open readiness", onClick = onClick) {
        Column {
            Text("Readiness this week", style = SkyType.Label, color = look.ink.secondary)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                week.forEachIndexed { i, (d, v) ->
                    val today = i == week.lastIndex
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(d, style = if (today) SkyType.Label.copy(fontWeight = FontWeight.Medium) else SkyType.Label, color = if (today) look.ink.primary else look.ink.secondary)
                        Text(v, style = SkyType.BodyStrong, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        }
    }
}

/** The tiles (wt1): Sleep tall on the left, Steps and HRV on the right, Daily score across; compact while a card sits on the lip (LT1 B). */
@RequiresApi(29)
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

@RequiresApi(29)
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
@RequiresApi(29)
@Composable
private fun Explain(notes: List<String>, look: SkyGlassLook, modifier: Modifier, onClose: () -> Unit) {
    GlassCard(modifier.fillMaxWidth(), onClickLabel = "Close", onClick = onClose) {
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
@RequiresApi(29)
@Composable
private fun GlassNav(active: MainTab, look: SkyGlassLook, onSelect: (MainTab) -> Unit, navH: Dp, gestureH: Dp, modifier: Modifier) {
    val glass = LocalSkyGlass.current
    val tabs = listOf(MainTab.TODAY to "Today", MainTab.TRENDS to "Trends", MainTab.COACH to "Coach", MainTab.SETTINGS to "Settings")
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
