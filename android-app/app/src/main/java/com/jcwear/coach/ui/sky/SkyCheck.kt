package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jcwear.coach.ble.MorningCheckResult
import com.jcwear.coach.domain.CheckSheet
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.MorningCheck
import com.jcwear.coach.ui.CheckFlowStep
import androidx.compose.material3.LocalContentColor
import com.jcwear.coach.ui.SkyColors
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyType

/**
 * The morning check as the dashboard holds it: the step, the countdown, the band's live heart rate, the outcome, readiness when the
 * check began ([before]; null when the result is reopened from the header line), and what each button does.
 */
class SkyCheckArgs(
    val step: CheckFlowStep, val secondsLeft: Int, val liveHr: List<Int>, val result: MorningCheckResult?, val before: Int?,
    val reopened: Boolean, val onBegin: () -> Unit, val onClose: () -> Unit, val onRetrySave: (MorningCheckResult.SaveFailed) -> Unit,
    val onRedo: () -> Unit,
)

/**
 * The morning check on the sky (MC1 B, MC2): a glass sheet rises over Today (the tab bar under it), holds the intro, the minute
 * (a 3 dp line, the live heart rate and its trace) and the result, then lowers while Today's own hero and sky change with the
 * saved check (X1 fade). Failures say what happened and that readiness has not moved. Tapping above the sheet closes it, except
 * while measuring (Stop or Back does).
 */
@RequiresApi(29)
@Composable
internal fun BoxScope.SkyCheckSheet(a: SkyCheckArgs, days: List<DayMetrics>, look: SkyGlassLook, gestureH: Dp) {
    val r = a.result
    val sheet: CheckSheet.Sheet = when {
        a.step == CheckFlowStep.INTRO -> CheckSheet.intro(days)
        a.step == CheckFlowStep.MEASURING -> CheckSheet.measuring(a.secondsLeft)
        r is MorningCheckResult.Saved -> CheckSheet.result(days, r.check, a.before, a.reopened)
        r is MorningCheckResult.SaveFailed -> CheckSheet.unsaved(r.check)
        r is MorningCheckResult.NoBand -> CheckSheet.noBand()
        else -> CheckSheet.failed(a.before, redo = days.last().morningCheck != null)
    }
    val primary: () -> Unit = when {
        a.step == CheckFlowStep.INTRO -> a.onBegin
        a.step == CheckFlowStep.MEASURING -> a.onClose
        r is MorningCheckResult.Saved -> a.onClose
        r is MorningCheckResult.SaveFailed -> { { a.onRetrySave(r) } }
        else -> a.onBegin   // Try again
    }
    val quiet: () -> Unit = if (r is MorningCheckResult.Saved && a.reopened) a.onRedo else a.onClose
    val measuring = a.step == CheckFlowStep.MEASURING
    val ink = look.ink.primary; val sub = look.ink.secondary
    Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
        onClickLabel = if (measuring) null else "Close the morning check") { if (!measuring) a.onClose() })
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        .skyGlass(LocalSkyGlass.current, look, radius = 28.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
        .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp + gestureH)) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).drawBehind { drawRect(ink.copy(alpha = .3f)) })
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                Text(sheet.title, style = SkyType.Title, modifier = Modifier.weight(1f).semantics { heading() })
                sheet.right?.let { Text(it, style = SkyType.Body, color = sub) }
            }
            if (measuring) {
                val p = ((60 - a.secondsLeft) / 60f).coerceIn(0f, 1f)
                Box(Modifier.padding(top = 12.dp, bottom = 16.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).drawBehind {
                    drawRect(ink.copy(alpha = .22f)); drawRect(ink, size = size.copy(width = size.width * p)) })
                LiveHeart(a.liveHr, ink, sub)
            }
            sheet.rows.forEachIndexed { i, row ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).drawBehind { if (i > 0) drawRect(ink.copy(alpha = if (look.night) .16f else .10f), size = size.copy(height = 1.dp.toPx())) }
                    .semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(row.label, style = SkyType.Body)
                        row.sub?.let { Text(it, style = SkyType.Label, color = sub) }
                    }
                    Text(row.value, style = SkyType.Body, color = sub, modifier = Modifier.padding(start = 12.dp))
                }
            }
            sheet.para?.let { Text(it, style = SkyType.Body, color = sub, modifier = Modifier.padding(top = 6.dp)) }
            sheet.note?.let { Text(it, style = SkyType.Label, color = sub, modifier = Modifier.padding(top = 10.dp)) }
            Spacer(Modifier.height(if (sheet.rows.isEmpty()) 18.dp else 12.dp))
            SheetButton(sheet.primary, sheet.outlined, look, primary)
            sheet.quiet?.let { q ->
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 4.dp).clip(RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button, onClick = quiet), contentAlignment = Alignment.Center) { Text(q, style = SkyType.BodyStrong) }
            }
        }
    }
}

/** The sheet's button: solid (blue by day, a white pill at dusk and at night, as the lip card's) or outlined (Stop); 56 dp. */
@Composable
private fun SheetButton(label: String, outlined: Boolean, look: SkyGlassLook, onClick: () -> Unit) {
    val pill = look.night || look.good == SkyColors.GoodDusk
    val fill = if (pill) SkyColors.ButtonPill else SkyColors.ButtonBlue
    val shape = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxWidth().height(56.dp).clip(shape)
        .then(if (outlined) Modifier.border(1.5.dp, look.ink.primary.copy(alpha = .45f), shape) else Modifier.drawBehind { drawRect(fill) })
        .clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, style = SkyType.BodyStrong.copy(fontSize = SkyType.Body.fontSize * 16 / 15),
            color = if (outlined) look.ink.primary else if (pill) SkyColors.ButtonPillInk else SkyColors.InkNightPrimary)
    }
}

/** The band's heart rate as it comes in (one frame a second), its last minute as a line; read as one line by TalkBack. */
@Composable
private fun LiveHeart(hr: List<Int>, ink: Color, sub: Color) {
    val now = hr.lastOrNull()
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = now?.let { "Heart rate $it beats a minute, live" } ?: "Waiting for your heart rate" }) {
        Text("Heart rate · live", style = SkyType.Label, color = sub)
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(now?.toString() ?: "—", style = SkyType.Measure)
                Text("bpm", style = SkyType.Unit, color = sub, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            }
            Canvas(Modifier.weight(1f).height(44.dp)) {
                val v = hr.takeLast(60); if (v.size < 2) return@Canvas
                val lo = v.min() - 3f; val hi = v.max() + 3f
                val path = Path()
                v.forEachIndexed { i, b -> val o = Offset(size.width * i / 59f, size.height * (1f - (b - lo) / (hi - lo)))
                    if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                drawPath(path, ink, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Text("The small changes between beats are your HRV.", style = SkyType.Label, color = sub, modifier = Modifier.padding(top = 6.dp))
    }
}
