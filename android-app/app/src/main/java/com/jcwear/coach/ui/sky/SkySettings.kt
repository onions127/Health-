package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.jcwear.coach.domain.SettingsPage
import com.jcwear.coach.domain.Units
import com.jcwear.coach.domain.dayMonth
import com.jcwear.coach.domain.parseHeightCm
import com.jcwear.coach.ui.LocalUnitSystem
import com.jcwear.coach.ui.LocalWeightLogger
import com.jcwear.coach.ui.ProfileField
import com.jcwear.coach.ui.SettingsUi
import com.jcwear.coach.ui.SkyColors
import com.jcwear.coach.ui.SkyGlassLook
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType

/** What the sky's Settings needs besides [SettingsUi]: the band's state for the hero, and the way back to Today. */
class SkySettingsArgs(val ui: SettingsUi, val band: SettingsPage.Band, val lastSyncMs: Long, val nowMs: Long, val onBack: () -> Unit)

/**
 * Settings on the sky (lock plan step 5; boards se1 A, UH1, NT1), opened from the gear on Today. The band is the hero (battery
 * large, its state, when it synced and will next); the button over the sky does what the state needs (Sync now, Retry, Turn
 * on). Every shipped setting stays, grouped on glass: Band, You, Reminders, Data, About; rows of 48 dp or more; Forget band
 * last in its group and asks first.
 */
@Composable
internal fun BoxScope.SkySettingsPage(a: SkySettingsArgs, scroll: ScrollState, frame: SkyFrame, onSyncAction: () -> Unit) {
    val s = a.ui
    val glass = LocalSkyGlass.current
    val look = glass?.look ?: SkyGlassLook.DEFAULT
    val density = LocalDensity.current
    val units = LocalUnitSystem.current
    val logger = LocalWeightLogger.current
    val (pageH, statusH, navH, headerH) = frame
    val hero = SettingsPage.hero(a.band, s.batteryPct, a.lastSyncMs, a.nowMs, syncMin = s.syncMin)
    var edit by remember { mutableStateOf<String?>(null) }
    var confirmForget by remember { mutableStateOf(false) }
    var showSyncs by remember { mutableStateOf(false) }
    var pickSync by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().padding(top = headerH).clipToBounds()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = navH + SkyShapes.Gap)) {
            Box(Modifier.fillMaxWidth().height(pageH * SkyShapes.LIP - headerH)) {
                Column(Modifier.padding(start = 19.dp, top = 4.dp).widthIn(max = maxSkyText(glass?.skyTextRight ?: 1f, 19.dp)).semantics(mergeDescendants = true) { }) {
                    Text(buildAnnotatedString { append(hero.number); if (s.batteryPct != null) withStyle(SpanStyle(fontSize = .5.em, letterSpacing = 0.em)) { append("%") } },
                        style = SkyType.HeroNight, color = look.skyInk.primary)
                    Column(Modifier.graphicsLayer { alpha = 1f - (scroll.value / density.density / 90f).coerceIn(0f, 1f) }) {
                        Text(hero.word, style = SkyType.HeroWord, color = look.skyInk.primary, modifier = Modifier.padding(start = 3.dp, top = 8.dp))
                        Text(hero.detail, style = SkyType.Body, color = look.skyInk.primary, modifier = Modifier.padding(start = 3.dp, top = 4.dp))
                    }
                }
            }
            Column(Modifier.padding(horizontal = SkyShapes.Margin), verticalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
                Group("Band", look) {
                    // the interval or off (the user, 2026-12-04: battery); pairing as companion first keeps it running when the app is closed
                    Row_("Background sync", when { s.syncMin <= 0 -> "Syncs only when you open the app"; s.companionPaired -> "Also when the app is closed"
                        else -> "Pair as companion so it also syncs when the app is closed" }, look,
                        onClick = if (s.companionPaired || s.syncMin <= 0) ({ pickSync = true }) else s.onPairCompanion) {
                        if (s.companionPaired || s.syncMin <= 0) Value(SettingsPage.syncLabel(s.syncMin), look) else Text("Pair", style = SkyType.BodyStrong) }
                    Row_("Recent syncs", s.recentSyncs.firstOrNull() ?: "No syncs yet", look, onClick = { showSyncs = !showSyncs }) { Chevron(look) }
                    if (showSyncs) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                        (s.recentSyncs.ifEmpty { listOf("No syncs yet. Open the app near your band.") }).forEach { Text(it, style = SkyType.Label, color = look.ink.secondary) }
                    }
                    s.bandNote?.let { Row_("Band clock", it, look) { } }
                    Row_("Forget this band", "Asks first", look, onClick = { confirmForget = true }) {
                        Text("Forget band…", style = SkyType.BodyStrong.copy(textDecoration = TextDecoration.Underline))
                    }
                }
                Group("You", look) {
                    Row_("Name", null, look, onClick = { edit = "name" }) { Value(s.profileName.ifBlank { "Add" }, look) }
                    Row_("Height", null, look, onClick = { edit = "height" }) { Value(if (s.heightText.isBlank()) "Add" else "${s.heightText} ${if (s.useMetricUnits) "cm" else "in"}", look) }
                    val latest = logger?.days?.lastOrNull { it.weightLog != null }
                    Row_("Weight", null, look, onClick = { logger?.open() }) {
                        Value(latest?.let { "${Units.weight(it.weightKg!!, units)} · ${dayMonth(it.date)}" } ?: "Log", look) }
                }
                Group("Reminders", look) {
                    Row_("Morning summary", "When your scores are ready", look, onClick = s.onToggleMorningNotify) { Toggle(s.morningNotifyOn, look, s.onToggleMorningNotify) }
                    Row_("Bedtime reminder", s.bedtime.status.ifBlank { "30 min before your usual bedtime" }, look, onClick = s.bedtime.onToggle) { Toggle(s.bedtime.on, look, s.bedtime.onToggle) }
                    Row_("Latest bedtime", s.bedtime.latest, look) {
                        SmallButton("−15 min", look) { s.bedtime.onShiftLatest(-15) }; SmallButton("+15 min", look) { s.bedtime.onShiftLatest(15) }
                    }
                }
                Group("Data", look) {
                    Row_("Backup to home server", s.lastBackupText + if (s.cleanupPending) " · finishing data cleanup" else "", look, onClick = s.onBackupNow) {
                        if (s.homelabUrl.isNotBlank()) SmallButton("Edit", look, s.onEditServerUrl) else Chevron(look) }
                    Row_("Units", "Distance, weight, temperature", look, onClick = s.onToggleUnits) { Value(if (s.useMetricUnits) "Metric" else "Imperial", look) }
                    Row_("Export all data", s.exportStatus ?: "Every table, as a zip to share", look, onClick = s.onExportAll) { Chevron(look) }
                    s.onToggleSkyPreview?.let { t -> Row_("Sky (preview)", "The new live sky, while it is being built", look, onClick = t) { Toggle(s.skyPreviewOn, look, t) } }
                }
                Group("About", look) { Row_("Health++", "${s.historyDays} days of band data", look) { } }
            }
        }
    }
    // pinned header: back, the title; the button over the sky does what the band needs (UH1)
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = statusH + 4.dp), verticalAlignment = Alignment.CenterVertically) {
        StepButton(-1, true, "Back", look, a.onBack)
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text("Settings", style = SkyType.Title, color = look.skyInk.primary)
            Text("Band, data and reminders", style = SkyType.Label, color = look.skyInk.primary, modifier = Modifier.padding(top = 2.dp))
        }
        SkyButton(hero.button, onSyncAction)
    }
    if (confirmForget) AlertDialog(onDismissRequest = { confirmForget = false },
        title = { Text("Forget this band?") }, text = { Text("It disconnects now. The next sync pairs with the first J2208 band it finds.") },
        confirmButton = { TextButton(onClick = { confirmForget = false; s.onForgetBand() }) { Text("Forget band") } },
        dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } })
    if (pickSync) AlertDialog(onDismissRequest = { pickSync = false },
        title = { Text("Background sync") },
        text = { Column {
            Text("Each sync connects to the band and reads its history. Less often saves phone battery; opening the app still syncs.", style = SkyType.Label)
            SettingsPage.SYNC_CHOICES.forEach { m ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton) { pickSync = false; s.onSetSyncMin(m) },
                    verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.RadioButton(selected = m == s.syncMin, onClick = null)
                    Spacer(Modifier.width(8.dp)); Text(SettingsPage.syncLabel(m))
                }
            }
        } },
        confirmButton = { TextButton(onClick = { pickSync = false }) { Text("Cancel") } })
    edit?.let { which -> AlertDialog(onDismissRequest = { edit = null }, confirmButton = { TextButton(onClick = { edit = null }) { Text("Done") } },
        text = { if (which == "name") ProfileField("Name", s.profileName, KeyboardType.Text, { true }, s.onSaveName)
            else ProfileField(if (s.useMetricUnits) "Height (cm)" else "Height (in)", s.heightText, KeyboardType.Number, { parseHeightCm(it, s.useMetricUnits) != null }, s.onSaveHeight) }) }
}

@Composable
private fun Group(title: String, look: SkyGlassLook, rows: @Composable () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(top = 10.dp, bottom = 4.dp)) {
        Column {
            Text(title, style = SkyType.Label, color = look.ink.secondary, modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() })
            rows()
        }
    }
}

/** A row: label and its line on the left, the value or control on the right; 48 dp or more; a hairline above (ink 10%). */
@Composable
private fun Row_(label: String, detail: String?, look: SkyGlassLook, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit) {
    val ink = look.ink.primary
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .semantics(mergeDescendants = true) { }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = SkyType.Body, color = ink)
            detail?.let { Text(it, style = SkyType.Label, color = look.ink.secondary) }
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

@Composable
private fun Value(t: String, look: SkyGlassLook) = Row(verticalAlignment = Alignment.CenterVertically) { Text(t, style = SkyType.Body, color = look.ink.secondary); Spacer(Modifier.width(6.dp)); Chevron(look) }

@Composable
private fun Chevron(look: SkyGlassLook) = androidx.compose.foundation.Canvas(Modifier.width(10.dp).height(16.dp)) {
    val c = look.ink.secondary; val w = 2.dp.toPx()
    drawLine(c, Offset(size.width * .25f, size.height * .16f), Offset(size.width * .8f, size.height * .5f), w, androidx.compose.ui.graphics.StrokeCap.Round)
    drawLine(c, Offset(size.width * .8f, size.height * .5f), Offset(size.width * .25f, size.height * .84f), w, androidx.compose.ui.graphics.StrokeCap.Round)
}

/** A switch in the glass's colours (SE1; NT1: lighter blue at night). */
@Composable
private fun Toggle(on: Boolean, look: SkyGlassLook, onToggle: () -> Unit) = Switch(checked = on, onCheckedChange = { onToggle() },
    colors = SwitchDefaults.colors(checkedTrackColor = if (look.night) SkyColors.ToggleNight else SkyColors.ButtonBlue, checkedThumbColor = SkyColors.ButtonPill,
        uncheckedTrackColor = look.ink.primary.copy(alpha = .12f), uncheckedBorderColor = look.ink.secondary, uncheckedThumbColor = look.ink.secondary))

@Composable
private fun SmallButton(t: String, look: SkyGlassLook, onClick: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
    contentAlignment = Alignment.Center) { Text(t, style = SkyType.BodyStrong.copy(fontWeight = FontWeight.Medium), color = look.ink.primary) }
