package com.jcwear.coach.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jcwear.coach.domain.PartUnit
import com.jcwear.coach.domain.Provenance
import com.jcwear.coach.domain.ScoreBreakdown
import com.jcwear.coach.domain.SleepAndReadinessEngine.StitchedSleepSession
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Notes about where a night's times come from, for the sleep sheet. */
fun sleepNotes(s: StitchedSleepSession): List<String> = listOfNotNull(
    when (s.provenance) {
        Provenance.EDITED -> "Edited by you"
        Provenance.ADJUSTED -> "Adjusted by heart rate"
        Provenance.BAND -> null
    },
    "Confirmed by you".takeIf { s.confirmed },
    "No sleep stages this night".takeIf { !s.stagesAvailable }
)
