package com.jcwear.coach.ui.sky

import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jcwear.coach.domain.sky.SkyRegime
import com.jcwear.coach.ui.SkyShapes
import com.jcwear.coach.ui.SkyType

/**
 * "Sky (preview)" (lock plan step 3): the live sky as the app renders it, for today's readiness at the clock's hour, under a
 * few glass cards that scroll (SC1). Behind the switch in Settings; the screens themselves come on it one by one (step 5).
 */
@RequiresApi(29)
@Composable
fun SkyPreviewScreen(readiness: Int?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val scroll = rememberScrollState()
    SkyHost(com.jcwear.coach.domain.sky.BodyInputs(readiness = readiness?.toDouble()), scroll) { pageH ->
        val look = LocalSkyGlass.current!!.look
        val word = when (SkyRegime.of(readiness?.toDouble())) {
            SkyRegime.FAIR -> "Mostly clear"; SkyRegime.PARTLY -> "Partly cloudy"; SkyRegime.STRATOCUMULUS -> "Broken cloud"
            SkyRegime.STRATUS -> "Low grey cloud"; SkyRegime.FIRST_RUN -> "A plain fair sky"
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            // the hero on the sky (it scrolls off; SC1's fade of the word and detail comes with Today)
            SkyHero(readiness?.toString() ?: "–", if (readiness != null) "Readiness" else "No readiness yet", word,
                Modifier.statusBarsPadding().padding(top = 56.dp).height(pageH * SkyShapes.LIP - 56.dp))   // the first card starts on the lip, 42% down
            Column(Modifier.padding(horizontal = SkyShapes.Margin), verticalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column {
                        Text("Sky Glass", style = SkyType.Title)
                        Text("The glass, its ink and the colours on it are measured over the sky drawn behind them, once a minute.",
                            color = look.ink.secondary, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
                    GlassTile("Glass", if (look.night) "Night" else "Day", "${(look.alpha * 100).toInt()}% ${if (look.night) "land hue" else "white"}", Modifier.weight(1f))
                    GlassTile("Good / bad", "Within", "your normal", Modifier.weight(1f), good = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(SkyShapes.Gap)) {
                    GlassTile("Resting HR", "61 bpm", "above normal", Modifier.weight(1f), good = false)
                    GlassTile("Smallest text", "12 sp", "labels and footnotes", Modifier.weight(1f))
                }
                GlassCard(Modifier.fillMaxWidth()) {
                    Column {
                        Text("Still to come", style = SkyType.BodyStrong)
                        Text("Today, Coach, Sleep, Trends and the metric pages, rebuilt on this glass one by one.", color = look.ink.secondary,
                            style = SkyType.Small, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Spacer(Modifier.height(400.dp))
        }
        TextButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(8.dp)) { Text("‹ Back", color = look.skyInk.primary, style = SkyType.Body) }
    }
}
