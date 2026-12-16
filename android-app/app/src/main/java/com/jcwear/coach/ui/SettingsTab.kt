package com.jcwear.coach.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import com.jcwear.coach.domain.parseHeightCm
import com.jcwear.coach.domain.parseWeightKg

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcwear.coach.ai.ClaudeCoachRepository
import com.jcwear.coach.ble.J2208BleManager
import com.jcwear.coach.data.LocalHealthDatabase
import com.jcwear.coach.domain.SleepAndReadinessEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Saves on every valid (or cleared) edit; shows an error while the text is out of range. */
@Composable
internal fun ProfileField(label: String, initial: String, keyboard: KeyboardType, isValid: (String) -> Boolean, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val bad = text.isNotBlank() && !isValid(text)
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            if (it.isBlank() || isValid(it)) onSave(it)
        },
        label = { Text(label) },
        isError = bad,
        supportingText = if (bad) { { Text("Out of range") } } else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth()
    )
}

/** Settings state for the bedtime reminder (S6). */
data class BedtimeUi(
    val on: Boolean,
    val status: String,
    val latest: String,
    val onToggle: () -> Unit,
    val onShiftLatest: (Int) -> Unit
)

/** Everything Settings shows and does: built once in the dashboard, drawn by the sky's page (SE1). */
data class SettingsUi(
    val connectionState: String,
    val syncStatusText: String,
    val batteryPct: Int?,
    val bandNote: String?,
    val lastBackupText: String,
    val cleanupPending: Boolean,
    val recentSyncs: List<String>,
    val onForgetBand: () -> Unit,
    val companionPaired: Boolean,
    val onPairCompanion: () -> Unit,
    val homelabUrl: String,
    val useMetricUnits: Boolean,
    val historyDays: Int,
    val onBackupNow: () -> Unit,
    val onEditServerUrl: () -> Unit,
    val onToggleUnits: () -> Unit,
    val profileName: String,
    val heightText: String,
    val weightText: String,
    val onSaveName: (String) -> Unit,
    val onSaveHeight: (String) -> Unit,
    val onSaveWeight: (String) -> Unit,
    val morningNotifyOn: Boolean,
    val onToggleMorningNotify: () -> Unit,
    val bedtime: BedtimeUi,
    val exportStatus: String?,
    val onExportAll: () -> Unit,
    /** Background sync interval in minutes, 0 = off, and the way to change it. */
    val syncMin: Int = 30,
    val onSetSyncMin: (Int) -> Unit = {},
)
