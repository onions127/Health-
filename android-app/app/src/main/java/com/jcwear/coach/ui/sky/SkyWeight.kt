package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcwear.coach.domain.Units
import com.jcwear.coach.domain.WeightLogSheetState
import com.jcwear.coach.domain.WeightLogger
import com.jcwear.coach.ui.SkyColors
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyType
import com.jcwear.coach.ui.WeightDatePicker
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Log weight on the sky (WT1 B, UH1): a glass sheet over the page that opens on your last weight; drag the ruler (a tenth per
 * tick) or − / + (48 dp); the change since the entry before shows as it moves; tap the number to type it (the decimal keyboard,
 * the sheet rides above it). The day chip picks any day in the series; a day with an entry says "Replaces …" and Update.
 * Out of range says the range in words, offers the likely decimal, and Save waits. Tapping above the sheet closes it.
 */
@RequiresApi(29)
@Composable
internal fun BoxScope.SkyWeightSheet(s: WeightLogSheetState, logger: WeightLogger, look: SkyGlassLook, gestureH: Dp,
    /** Outlives the sheet: the save closes it, then waits on the snackbar's Undo. */
    scope: kotlinx.coroutines.CoroutineScope) {
    val ink = look.ink.primary; val sub = look.ink.secondary
    var typing by remember(s) { mutableStateOf(s.text.isEmpty()) }   // nothing to nudge from: type the first one
    var pickDate by remember { mutableStateOf(false) }
    val unit = Units.weightUnit(s.units)
    val save = { if (s.canSave) scope.launch { logger.save() } }
    Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
        onClickLabel = "Close Log weight", onClick = logger::close))
    Column(Modifier.align(Alignment.BottomCenter).imePadding().fillMaxWidth()
        .skyGlass(LocalSkyGlass.current, look, radius = 28.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
        .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp + if (typing) 0.dp else gestureH)) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).drawBehind { drawRect(ink.copy(alpha = .3f)) })
            Text("Log weight", style = SkyType.Title, modifier = Modifier.padding(top = 10.dp).semantics { heading() })
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Nudge("−", "Remove 0.1 $unit", look) { s.nudge(-1) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (typing) {
                        val focus = remember { FocusRequester() }
                        var field by remember { mutableStateOf(TextFieldValue(s.text, TextRange(0, s.text.length))) }
                        if (field.text != s.text) field = TextFieldValue(s.text, TextRange(s.text.length))   // − / + while typing
                        Row(verticalAlignment = Alignment.Bottom) {
                            BasicTextField(field, { field = it; s.text = it.text }, singleLine = true,
                                textStyle = SkyType.Entry.copy(color = ink, textAlign = androidx.compose.ui.text.style.TextAlign.End),
                                cursorBrush = SolidColor(ink),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { save() }),
                                modifier = Modifier.widthIn(max = 150.dp).focusRequester(focus).semantics { contentDescription = "Weight in $unit" })
                            Text(unit, style = SkyType.HeroWord, color = sub, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
                        }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                    } else Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Type the weight") { typing = true }
                        .padding(horizontal = 6.dp), verticalAlignment = Alignment.Bottom) {
                        Text(s.text.ifEmpty { "—" }, style = SkyType.Entry)
                        Text(unit, style = SkyType.HeroWord, color = sub, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
                    }
                    val err = s.rangeError
                    Text(err?.let { "! $it" } ?: s.diffLine ?: " ", style = SkyType.Label, color = if (err != null) look.bad else sub,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                Nudge("+", "Add 0.1 $unit", look) { s.nudge(1) }
            }
            if (!typing) Ruler(s, look)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).border(1.5.dp, ink.copy(alpha = .4f), RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button, onClickLabel = "Pick the day") { pickDate = true }.padding(start = 16.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(s.dateLabel, style = SkyType.BodyStrong)
                    Text("  ▾", style = SkyType.Label)
                }
                Spacer(Modifier.weight(1f))
                Text(s.replacesLine ?: if (typing) "" else "Tap the number to type it", style = SkyType.Label, color = sub)
            }
            s.saveError?.let {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { save() }, contentAlignment = Alignment.CenterStart) {
                    Text("! $it · Retry", style = SkyType.BodyStrong, color = look.bad)
                }
            }
            Spacer(Modifier.height(12.dp))
            val pill = look.night || look.good == SkyColors.GoodDusk
            Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp))
                .then(if (s.canSave) Modifier.drawBehind { drawRect(if (pill) SkyColors.ButtonPill else SkyColors.ButtonBlue) }
                    else Modifier.border(1.5.dp, ink.copy(alpha = .25f), RoundedCornerShape(28.dp)))
                .clickable(role = Role.Button, enabled = s.canSave) { save() }.semantics { if (!s.canSave) disabled() }, contentAlignment = Alignment.Center) {
                Text(s.button, style = SkyType.Button,
                    color = if (!s.canSave) sub else if (pill) SkyColors.ButtonPillInk else SkyColors.InkNightPrimary)
            }
        }
    }
    if (pickDate) WeightDatePicker(s) { pickDate = false }
}

/** − / +: a 48 dp ring, a tenth each tap. */
@Composable
private fun Nudge(sign: String, label: String, look: SkyGlassLook, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).border(1.5.dp, look.ink.primary.copy(alpha = .4f), CircleShape)
        .clickable(role = Role.Button, onClick = onClick).clearAndSetSemantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Text(sign, style = SkyType.HeroWord)
    }
}

/** The ruler (WT1 B): a tick per tenth 14 dp apart, longer at the half, labelled at the whole; drag it to move the number. */
@Composable
private fun Ruler(s: WeightLogSheetState, look: SkyGlassLook) {
    val ink = look.ink.primary; val sub = look.ink.secondary
    val measurer = rememberTextMeasurer()
    var carry by remember { mutableFloatStateOf(0f) }
    val v = s.value ?: return
    Canvas(Modifier.fillMaxWidth().height(62.dp).padding(top = 8.dp).clearAndSetSemantics { }
        .pointerInput(s) {
            val step = 14.dp.toPx()
            detectHorizontalDragGestures(onDragEnd = { carry = 0f }) { _, dx ->
                carry -= dx                                   // drag left: the ruler moves left, the number goes up
                val n = (carry / step).toInt()
                if (n != 0) { s.nudge(n); carry -= n * step }
            }
        }) {
        val step = 14.dp.toPx(); val cx = size.width / 2
        val q0 = (v * 10).roundToInt()
        val span = (cx / step).toInt() + 1
        for (i in -span..span) {
            val q = q0 + i; val x = cx + i * step
            val fade = (1f - kotlin.math.abs(x - cx) / cx).coerceIn(0f, 1f).let { kotlin.math.min(1f, it / .36f) }
            val major = q % 10 == 0; val half = q % 5 == 0
            val h = (if (major) 28.dp else if (half) 20.dp else 12.dp).toPx()
            drawLine(ink.copy(alpha = (if (major) .7f else .4f) * fade), Offset(x, 10.dp.toPx()), Offset(x, 10.dp.toPx() + h),
                (if (major) 2.dp else 1.5.dp).toPx(), StrokeCap.Round)
            if (major) {
                val t = measurer.measure("${q / 10}", SkyType.Label.copy(color = sub.copy(alpha = sub.alpha * fade)))
                drawText(t, topLeft = Offset(x - t.size.width / 2f, 42.dp.toPx()))
            }
        }
        drawLine(ink, Offset(cx, 2.dp.toPx()), Offset(cx, 44.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
    }
}
