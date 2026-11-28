package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.jcwear.coach.domain.CoachPage
import com.jcwear.coach.domain.CoachRules
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.sky.BodyInputs
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType
import kotlinx.coroutines.delay

/**
 * Coach on the sky (lock plan step 5, second screen; boards co1 A, co2, CR1, PS1, TW1, UH1, FW1), drawn inside [SkyTabs].
 * In the hero's place, Coach's read of the day from the rules on the phone ([CoachRules]: one sentence, at most two lines, and
 * the numbers it rests on); it works offline. Under the lip the conversation: your questions in the button's fill on the right,
 * Coach's answers on glass on the left, each naming where it came from; the hour's questions as glass chips; the Claude app
 * hand-off as a quiet link; the field docked above the tab bar (above the keyboard while typing). The header stays pinned and
 * the page clips under it; the sky blurs as the chat scrolls (SC1, SG1). Sky text keeps left of x 262 while the moon is up.
 */
@OptIn(ExperimentalLayoutApi::class)
@RequiresApi(29)
@Composable
internal fun BoxScope.SkyCoachPage(days: List<DayMetrics>, body: BodyInputs, hour: Double, chat: SkyCoachChat, scroll: ScrollState, frame: SkyFrame) {
    val glass = LocalSkyGlass.current
    val look = glass?.look ?: SkyGlassLook.DEFAULT
    val density = LocalDensity.current
    val (pageH, statusH, navH, headerH) = frame
    val read = remember(body, (hour * 12).toInt()) { CoachRules.read(body, hour) }
    val last = chat.messages.lastOrNull()
    val offline = last?.role == "assistant" && CoachPage.isOffline(last.content)
    val asked = chat.messages.filter { it.role == "user" }.map { it.content }
    val chips = CoachPage.chips(hour, read.rule, asked, offline)
    // the field sits 12 dp over the tab bar, or over the keyboard while it is open
    val imeH = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    val dockBottom = maxOf(navH, imeH) + SkyShapes.Gap
    val ask = { q: String -> if (q.isNotBlank() && !chat.pending) chat.onAsk(q.trim()) }

    // a new message brings the end of the chat into view; while the keyboard opens the end stays in view
    LaunchedEffect(chat.messages.size, chat.pending) {
        if (chat.messages.isNotEmpty() || chat.pending) { delay(40); scroll.animateScrollTo(scroll.maxValue) }
    }
    LaunchedEffect(imeH) { if (imeH > 0.dp && chat.messages.isNotEmpty()) scroll.scrollTo(scroll.maxValue) }

    // the chat ends at the field's top edge: the field's glass draws the blurred sky, not the page, so nothing passes under it
    Box(Modifier.fillMaxSize().padding(top = headerH, bottom = dockBottom + 60.dp + 8.dp).clipToBounds()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 8.dp)) {
            // the read on the sky (CO2, CR1): from the rules for the hour; left of x 262 while the moon is up (TW1)
            Box(Modifier.fillMaxWidth().height(pageH * SkyShapes.LIP - headerH)) {
                Column(Modifier.padding(start = 22.dp, end = 32.dp).widthIn(max = maxSkyText(glass?.skyTextRight ?: 1f, 22.dp))
                    .semantics(mergeDescendants = true) { heading(); contentDescription = "Coach's read: ${read.line} ${read.detail}" }) {
                    // one sentence, at most two lines (CR1): on a narrower frame than the boards' 412 dp, or a larger font, the read
                    // steps down (to 78%, 28 sp) until it fits two lines; the rule's words stay as approved
                    var scale by remember(read.line, glass?.skyTextRight) { mutableFloatStateOf(1f) }
                    Text(read.line, style = SkyType.Read.copy(fontSize = SkyType.Read.fontSize * scale, lineHeight = SkyType.Read.lineHeight * scale),
                        color = look.skyInk.primary, maxLines = 3, onTextLayout = { if (it.lineCount > 2 && scale > .79f) scale -= .04f })
                    Text(read.detail, style = SkyType.Body, color = look.skyInk.primary, modifier = Modifier.padding(top = 10.dp))
                }
            }
            Column(Modifier.padding(horizontal = SkyShapes.Margin), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                chat.messages.forEach { m ->
                    if (m.role == "user") YourBubble(m.content, look) else CoachBubble(m.content, CoachPage.foot(m.content), look)
                }
                if (chat.pending) CoachBubble("…", null, look, label = "Coach is answering")
            }
            FlowRow(Modifier.padding(start = SkyShapes.Margin, end = SkyShapes.Margin, top = if (chat.messages.isEmpty()) 0.dp else 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chips.forEach { q -> Chip(q, look) { ask(if (q == CoachPage.TRY_AGAIN) asked.lastOrNull().orEmpty() else q) } }
            }
            // the hand-off (CO1): copies the last 14 days and opens the Claude app; without a connection, says the read still works (UH1)
            Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp).heightIn(min = 48.dp)
                .then(if (offline) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = "Copy your last 14 days and open the Claude app") { chat.onHandoff(chat.input) }),
                verticalAlignment = Alignment.CenterVertically) {
                if (offline) Text("No connection · the read on the sky works offline", style = SkyType.Small, color = look.ink.secondary)
                else {
                    Text("Ask in the Claude app", style = SkyType.Small, color = look.ink.primary)
                    Spacer(Modifier.width(4.dp)); OutArrow(look.ink.primary); Spacer(Modifier.width(6.dp))
                    Text("copies your last 14 days", style = SkyType.Small, color = look.ink.secondary)
                }
            }
        }
    }
    InputDock(chat, look, Modifier.align(Alignment.BottomCenter).padding(start = SkyShapes.Margin, end = SkyShapes.Margin, bottom = dockBottom), ask)
    // the pinned header (CO1): over the sky, in the sky ink
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = statusH + 4.dp).semantics(mergeDescendants = true) { heading() }) {
        Text("Coach", style = SkyType.Title, color = look.skyInk.primary)
        Text("Grounded in your own normal", style = SkyType.Label, color = look.skyInk.primary, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Your question: the button's fill (blue by day, white at dusk and night, measured), its tail at the bottom right (CO1). */
@Composable
private fun YourBubble(text: String, look: SkyGlassLook) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
    Box(Modifier.widthIn(max = 296.dp).clip(RoundedCornerShape(20.dp, 20.dp, 8.dp, 20.dp)).drawBehind { drawRect(look.buttonFill) }
        .padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(text, style = SkyType.Body, color = look.buttonInk)
    }
}

/** Coach's answer on glass, its tail at the bottom left, and the line naming its source (CO1). */
@RequiresApi(29)
@Composable
private fun CoachBubble(text: String, foot: String?, look: SkyGlassLook, label: String? = null) {
    val glass = LocalSkyGlass.current
    Box(Modifier.widthIn(max = 296.dp).skyGlass(glass, look, radius = 20.dp, bottomStart = 8.dp).padding(horizontal = 14.dp, vertical = 10.dp)
        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite; if (label != null) contentDescription = label }) {
        Column {
            Text(text, style = SkyType.Body, color = look.ink.primary)
            if (foot != null) Text(foot, style = SkyType.Label, color = look.ink.secondary, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** A suggested question on a glass pill, 48 dp tall. */
@RequiresApi(29)
@Composable
private fun Chip(q: String, look: SkyGlassLook, onClick: () -> Unit) {
    val glass = LocalSkyGlass.current
    Box(Modifier.heightIn(min = 48.dp).skyGlass(glass, look, radius = 24.dp).clip(RoundedCornerShape(24.dp))
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        Text(q, style = SkyType.Chip, color = look.ink.primary, maxLines = 1)
    }
}

/** The field on glass with the send button in the button's fill (CO1): send on the button or the keyboard's Send. */
@RequiresApi(29)
@Composable
private fun InputDock(chat: SkyCoachChat, look: SkyGlassLook, modifier: Modifier, ask: (String) -> Unit) {
    val glass = LocalSkyGlass.current
    Row(modifier.fillMaxWidth().height(60.dp).skyGlass(glass, look, radius = 30.dp).padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            chat.input, chat.onInput, Modifier.weight(1f), singleLine = true,
            textStyle = SkyType.Body.copy(color = look.ink.primary), cursorBrush = SolidColor(look.ink.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { ask(chat.input) }),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (chat.input.isEmpty()) Text("Ask about your recovery…", style = SkyType.Body, color = look.ink.secondary)
                    field()
                }
            }
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(48.dp).clip(CircleShape).drawBehind { drawRect(if (chat.pending) look.buttonFill.copy(alpha = .5f) else look.buttonFill) }
            .clickable(role = Role.Button, onClickLabel = "Ask") { ask(chat.input) }.semantics { contentDescription = "Ask" },
            contentAlignment = Alignment.Center) { SendArrow(look.buttonInk) }
    }
}

@Composable
private fun SendArrow(c: Color) = Canvas(Modifier.size(20.dp)) {
    val u = size.width / 24f
    val p = Path().apply { moveTo(12 * u, 19 * u); lineTo(12 * u, 5 * u); moveTo(6 * u, 11 * u); lineTo(12 * u, 5 * u); lineTo(18 * u, 11 * u) }
    drawPath(p, c, style = Stroke(2.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun OutArrow(c: Color) = Canvas(Modifier.size(14.dp)) {
    val u = size.width / 16f
    val p = Path().apply { moveTo(5 * u, 11 * u); lineTo(11 * u, 5 * u); moveTo(6 * u, 5 * u); lineTo(11 * u, 5 * u); lineTo(11 * u, 10 * u) }
    drawPath(p, c, style = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
