package com.jcwear.coach.ui.sky

import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jcwear.coach.ai.ClaudeCoachRepository
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.MorningCheck
import com.jcwear.coach.domain.TodayModels
import com.jcwear.coach.ui.MainTab
import com.jcwear.coach.ui.SkyGlassLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import java.time.LocalTime

/**
 * The page's frame on the sky, edge to edge (the boards' 412 × 915 frame includes the status bar and the gesture area): the page
 * height, the status bar, the tab bar (at least 64 dp, over the gesture bar) and the pinned header (the boards' y 108).
 */
data class SkyFrame(val pageH: Dp, val statusH: Dp, val navH: Dp, val headerH: Dp, val gestureH: Dp = 0.dp)

/** Coach's chat as the dashboard holds it (the repository keeps the last four messages). */
class SkyCoachChat(
    val messages: List<ClaudeCoachRepository.ChatMessage>, val pending: Boolean, val input: String,
    val onInput: (String) -> Unit, val onAsk: (String) -> Unit, val onHandoff: (String) -> Unit,
)

/**
 * The tabs drawn on the sky behind "Sky (preview)" (lock plan step 5): Today, Sleep, Trends and Coach for now. One [SkyHost] for all of them, so
 * switching tabs keeps the renderer, its bake and the measured glass (a new renderer costs 0.8 s of init, then a decode or a
 * 6 s live converge, RP1); each tab keeps its own scroll. One glass for every tab at an hour (CO3: "one strength for every
 * screen at that hour"), measured with good/bad counted, as Today shows them.
 */
@Composable
fun SkyTabs(
    tab: MainTab, days: List<DayMetrics>, check: MorningCheck?, syncFailed: String?, coach: SkyCoachChat, onSaveLabel: (com.jcwear.coach.domain.SleepLabel) -> Unit,
    onSelectTab: (MainTab) -> Unit, onStartCheck: () -> Unit, onRetrySync: () -> Unit, onOpenMetric: (String) -> Unit,
    onOpenCalendar: () -> Unit,
    /** A metric's page over the tab it was opened from (MD1–MD4), its range and picked day, and back. */
    metric: String? = null, range: String = "Month", onRange: (String) -> Unit = {}, selIdx: Int = Int.MAX_VALUE, onSelIdx: (Int) -> Unit = {}, onBack: () -> Unit = {},
    loadDay: suspend (String) -> com.jcwear.coach.domain.DayReadings.Day? = { null },
    /** The Calendar sheet (MD1) and a past day opened from it, under its own sky (BD4). */
    calendarOpen: Boolean = false, onCloseCalendar: () -> Unit = {}, onOpenDay: (Int) -> Unit = {}, pastIdx: Int? = null, onBackToToday: () -> Unit = {},
    /** Settings, from the gear on Today (SE1). */
    settings: SkySettingsArgs? = null,
    /** The morning check's sheet over Today (MC1 B, MC2), and the header line that reopens its result. */
    checkSheet: SkyCheckArgs? = null, onOpenCheck: () -> Unit = {},
    /** The band's battery, beside the cog on Today (the user, 2026-12-04). */
    battery: Int? = null,
    /** The last sync under the battery: the short text shown, and the full one for TalkBack. */
    sync: Pair<String, String>? = null,
    /** A night to open in the Sleep tab's times editor (the morning notification's Edit). */
    editNight: String? = null, onEditOpened: () -> Unit = {},
) {
    val todayScroll = rememberScrollState()
    val coachScroll = rememberScrollState()
    val sleepScroll = rememberScrollState()
    val trendsScroll = rememberScrollState()
    val settingsScroll = rememberScrollState()
    val metricScroll = remember(metric) { androidx.compose.foundation.ScrollState(0) }
    // the clock's hour, for the pages' words (the sky follows the clock in SkyHost); re-read on each minute
    val ctx = LocalContext.current
    val hour by produceState(LocalTime.now().let { it.hour + it.minute / 60.0 }) {
        while (true) { value = withContext(Dispatchers.IO) { skyHour(ctx) }; delay(60_000L - (System.currentTimeMillis() % 60_000L)) }
    }
    // the whole body's sky (BL1)
    val body = remember(days, pastIdx) { if (pastIdx != null) TodayModels.bodyInputs(days, days[pastIdx].date) else TodayModels.bodyInputs(days) }
    val density = LocalDensity.current
    SkyHost(body, if (metric != null) metricScroll else when (tab) { MainTab.COACH -> coachScroll; MainTab.SLEEP -> sleepScroll; MainTab.TRENDS -> trendsScroll; MainTab.SETTINGS -> settingsScroll; else -> todayScroll }) { pageH ->
        val look = LocalSkyGlass.current?.look ?: SkyGlassLook.DEFAULT
        val statusH = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
        val gestureH = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val navH = maxOf(64.dp, 48.dp + gestureH)
        val frame = SkyFrame(pageH, statusH, navH, statusH + 72.dp, gestureH)   // the board's header ends at y 108 under a 36 dp status bar
        if (metric == null && pastIdx != null) SkyTodayPage(days.subList(0, pastIdx + 1), body, null, null, hour, todayScroll, frame, onStartCheck, onRetrySync, onOpenMetric,
            lookingBackFrom = days.last().date, onBackToToday = onBackToToday)
        else if (metric != null) SkyMetricPage(metric, days, hour, metricScroll, frame, range, onRange, selIdx, onSelIdx, onBack, loadDay)
        else when (tab) {
            MainTab.COACH -> SkyCoachPage(days, body, hour, coach, coachScroll, frame)
            MainTab.SLEEP -> SkySleepPage(days, sleepScroll, frame, onSaveLabel, editNight, onEditOpened)
            MainTab.SETTINGS -> settings?.let { SkySettingsPage(it, settingsScroll, frame, onRetrySync) }
            MainTab.TRENDS -> SkyTrendsPage(days, hour, trendsScroll, frame, onOpenMetric, { onSelectTab(MainTab.SLEEP) }, onOpenCalendar)
            else -> SkyTodayPage(days, body, check, syncFailed, hour, todayScroll, frame, onStartCheck, onRetrySync, onOpenMetric,
                onOpenSettings = { onSelectTab(MainTab.SETTINGS) }, onOpenCheck = onOpenCheck, battery = battery, sync = sync)
        }
        GlassNav(tab, look, onSelectTab, navH, gestureH, Modifier.align(Alignment.BottomCenter))
        if (calendarOpen) SkyCalendarSheet(days, look, navH, onOpenDay, onCloseCalendar)
        if (checkSheet != null) SkyCheckSheet(checkSheet, days, look, gestureH)
        // Log weight on the glass (WL1, WT1 B): the logger draws no bottom sheet of its own while the sky is shown
        val weightScope = androidx.compose.runtime.rememberCoroutineScope()
        com.jcwear.coach.ui.LocalWeightLogger.current?.let { logger ->
            androidx.compose.runtime.DisposableEffect(logger) { logger.skySheet = true; onDispose { logger.skySheet = false } }
            androidx.activity.compose.BackHandler(enabled = logger.sheet != null) { logger.close() }   // back closed the app (S21, 2026-12-14)
            logger.sheet?.let { SkyWeightSheet(it, logger, look, gestureH, weightScope) }
        }
    }
}
