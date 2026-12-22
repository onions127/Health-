package com.jcwear.coach.ui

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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcwear.coach.ai.ClaudeCoachRepository
import com.jcwear.coach.ble.J2208BleManager
import com.jcwear.coach.data.LocalHealthDatabase
import com.jcwear.coach.domain.SleepAndReadinessEngine
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.MetricDef
import com.jcwear.coach.domain.MetricInsights
import com.jcwear.coach.domain.Metrics
import com.jcwear.coach.domain.Status
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ============================================================================
// REUSABLE PRIMITIVES & CHARTS
// ============================================================================
@Composable
internal fun HealthCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        color = HealthColors.BgCard,
        shape = HealthShapes.Panel
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
internal fun AmberActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(HealthShapes.Panel)
            .background(HealthColors.AccentAmber)
            .clickable { onClick() }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = HealthColors.TextInverse,
            fontSize = HealthType.Small,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
internal fun SecondaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(HealthShapes.Panel)
            .background(HealthColors.FillSubtle)
            .clickable { onClick() }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = HealthColors.TextPrimary,
            fontSize = HealthType.Small,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** Band battery: fill level + number, red under 20% with "Charge your band", "—" when unknown. */
@Composable
internal fun BatteryBadge(pct: Int?) {
    val low = pct != null && pct < 20
    val color = if (low) HealthColors.AlertRed else HealthColors.TextSecondary
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = pct?.let { "Band battery $it percent" + if (low) ", charge your band" else "" } ?: "Band battery unknown"
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(Modifier.size(width = 22.dp, height = 12.dp)) {
            val stroke = 1.5.dp.toPx()
            drawRoundRect(color, topLeft = Offset(0f, 0f), size = Size(size.width - 3.dp.toPx(), size.height),
                cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(stroke))
            drawRect(color, topLeft = Offset(size.width - 2.dp.toPx(), size.height * 0.3f), size = Size(2.dp.toPx(), size.height * 0.4f))
            if (pct != null) drawRect(
                color,
                topLeft = Offset(stroke * 1.5f, stroke * 1.5f),
                size = Size((size.width - 3.dp.toPx() - stroke * 3) * pct.coerceIn(0, 100) / 100f, size.height - stroke * 3)
            )
        }
        Text(
            text = pct?.let { if (low) "$it% · Charge your band" else "$it%" } ?: "—",
            color = color, fontSize = HealthType.Small, fontWeight = FontWeight.Medium
        )
    }
}

/** The home server's three fields, being edited. */
internal class ServerDraft(url: String, token: String, key: String) {
    val url = mutableStateOf(url); val token = mutableStateOf(token); val key = mutableStateOf(key)
}

@Composable
internal fun ServerConfigFields(d: ServerDraft, note: androidx.compose.ui.graphics.Color) {
    OutlinedTextField(value = d.url.value, onValueChange = { d.url.value = it }, label = { Text("Server URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = d.token.value, onValueChange = { d.token.value = it }, label = { Text("API token") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
    Text("Sends weight and skin temperature to Anthropic with your other metrics.", color = note, fontSize = HealthType.Small)
    OutlinedTextField(value = d.key.value, onValueChange = { d.key.value = it }, label = { Text("Anthropic API key (optional)") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
}

/** On the sky: the home server in a dialog, as Settings' other edits (ST1). */
@Composable
internal fun ServerConfigDialog(url: String, token: String, key: String, onSave: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    val d = remember { ServerDraft(url, token, key) }
    androidx.compose.material3.AlertDialog(onDismissRequest = onDismiss, title = { Text("Home server") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { ServerConfigFields(d, androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant) } },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onSave(d.url.value, d.token.value, d.key.value); onDismiss() }) { Text("Save") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } })
}
