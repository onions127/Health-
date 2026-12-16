package com.jcwear.coach.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcwear.coach.ble.J2208Protocol
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.Metrics
import com.jcwear.coach.domain.EditCheck
import com.jcwear.coach.domain.LabelKind
import com.jcwear.coach.domain.Provenance
import com.jcwear.coach.domain.SleepAndReadinessEngine
import com.jcwear.coach.domain.SleepLabel
import com.jcwear.coach.domain.anchorAwake
import com.jcwear.coach.domain.anchorEdit
import com.jcwear.coach.domain.mergeAwake
import com.jcwear.coach.domain.checkEdit
import com.jcwear.coach.domain.labelFor
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The night's times editor (fell asleep, woke, awake in the night), shared by Sleep Detail and Sleep on the sky. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SleepTimesEditor(
    session: SleepAndReadinessEngine.StitchedSleepSession,
    onSaveLabel: (SleepLabel) -> Unit,
    onClose: () -> Unit
) {
    val onsetState = rememberTimePickerState(session.startTime.hour, session.startTime.minute, is24Hour = true)
    val wakeState = rememberTimePickerState(session.endTime.hour, session.endTime.minute, is24Hour = true)
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    // W2: awake periods as picked clock times; placed in the night only when saving.
    val awakeTimes = remember { mutableStateListOf(*session.userAwake.map { (a, b) -> a.toLocalTime() to b.toLocalTime() }.toTypedArray()) }
    var adding by remember { mutableStateOf(false) }
    val fromState = rememberTimePickerState(session.startTime.plusHours(3).hour, 0, is24Hour = true)
    val toState = rememberTimePickerState(session.startTime.plusHours(3).hour, 30, is24Hour = true)
    val (onset, wake) = anchorEdit(
        session.bandStartTime,
        LocalTime.of(onsetState.hour, onsetState.minute),
        LocalTime.of(wakeState.hour, wakeState.minute)
    )
    val awake = mergeAwake(awakeTimes.map { (a, b) -> anchorAwake(onset, a, b) })
    fun save() {
        onSaveLabel(labelFor(session, LabelKind.EDITED, onset, wake, awake = awake))
        onClose()
    }
    AlertDialog(
        onDismissRequest = onClose,
        shape = HealthShapes.Panel,
        title = { Text(if (adding) "Awake time" else confirm ?: "Edit sleep times") },
        text = {
            if (adding) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("From")
                    TimeInput(fromState)
                    Text("To")
                    TimeInput(toState)
                }
            } else if (confirm == null) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Fell asleep")
                    TimeInput(onsetState)
                    Text("Woke")
                    TimeInput(wakeState)
                    Text("Awake in the night")
                    awakeTimes.forEachIndexed { i, (a, b) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${a.format(hmFormat)} – ${b.format(hmFormat)}", modifier = Modifier.weight(1f))
                            TextButton(onClick = { awakeTimes.removeAt(i); error = null }) { Text("Remove") }
                        }
                    }
                    TextButton(onClick = { adding = true }) { Text("Add awake time") }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = HealthType.Small) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    adding -> {
                        awakeTimes += LocalTime.of(fromState.hour, fromState.minute) to LocalTime.of(toState.hour, toState.minute)
                        adding = false
                        error = null
                    }
                    confirm != null -> save()
                    else -> when (val check = checkEdit(onset, wake, awake)) {
                        EditCheck.Ok -> save()
                        is EditCheck.Confirm -> confirm = check.message
                        is EditCheck.Invalid -> error = check.message
                    }
                }
            }) { Text(if (adding) "Add" else "Save") }
        },
        dismissButton = {
            TextButton(onClick = {
                when {
                    adding -> adding = false
                    confirm != null -> confirm = null
                    else -> onClose()
                }
            }) { Text(if (adding) "Back" else "Cancel") }
        }
    )
}

private val hmFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Consecutive same-stage minutes as (start minute, length, level 0=awake 1=REM 2=light 3=deep); unknown codes are skipped. */
internal fun stageRuns(
    epochs: List<SleepAndReadinessEngine.SleepEpochMinute>,
    start: LocalDateTime
): List<Triple<Float, Float, Int>> {
    fun level(code: Int): Int? = when (code) {
        J2208Protocol.STAGE_AWAKE, SleepAndReadinessEngine.STAGE_NO_DATA -> 0
        J2208Protocol.STAGE_REM -> 1
        J2208Protocol.STAGE_LIGHT -> 2
        J2208Protocol.STAGE_DEEP -> 3
        else -> null
    }
    val out = mutableListOf<Triple<Float, Float, Int>>()
    var runStart = 0L
    var runLvl: Int? = null
    var prev = Long.MIN_VALUE
    for (e in epochs) {
        val m = Duration.between(start, e.timestamp).toMinutes()
        val lvl = level(e.stageCode)
        if (lvl != runLvl || m != prev + 1) {
            runLvl?.let { out += Triple(runStart.toFloat(), (prev - runStart + 1).toFloat(), it) }
            runStart = m
            runLvl = lvl
        }
        prev = m
    }
    runLvl?.let { out += Triple(runStart.toFloat(), (prev - runStart + 1).toFloat(), it) }
    return out
}
