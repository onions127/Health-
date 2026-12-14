package com.jcwear.coach.ui

import com.jcwear.coach.domain.Status
import com.jcwear.coach.domain.unitSystemOf
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.provider.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.jcwear.coach.ble.MorningCheckResult
import com.jcwear.coach.ble.SyncCoordinator
import com.jcwear.coach.domain.MorningCheck
import com.jcwear.coach.domain.localDateOf
import java.time.LocalDate
import java.time.ZoneId
import com.jcwear.coach.ble.SyncFailureReason
import com.jcwear.coach.ble.SyncState
import org.json.JSONArray
import kotlin.math.abs
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcwear.coach.ai.ClaudeCoachRepository
import com.jcwear.coach.ble.J2208BleManager
import com.jcwear.coach.data.AppSettings
import androidx.activity.compose.BackHandler
import com.jcwear.coach.domain.MetricInsights
import com.jcwear.coach.domain.parseHeightCm
import com.jcwear.coach.domain.parseWeightKg
import com.jcwear.coach.domain.Metrics
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainDashboardScreen(
    viewModel: DashboardViewModel,
    settings: AppSettings,
    bleManager: J2208BleManager,
    syncCoordinator: SyncCoordinator,
    coachRepo: ClaudeCoachRepository,
    cleanupPending: Boolean,
    companionPaired: Boolean,
    onPairCompanion: () -> Unit,
    onForgetBand: () -> Unit,
    onRequestBlePermissions: () -> Unit,
    morningNotifyOn: Boolean,
    onToggleMorningNotify: () -> Unit,
    bedtime: BedtimeUi,
    openNightKey: String?,
    onNightOpened: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val connState by bleManager.connectionState.collectAsState()
    val batteryPct by bleManager.batteryPct.collectAsState()
    val liveFrames by bleManager.liveFrames.collectAsState()
    val loadFailed by viewModel.loadFailed.collectAsState()
    val syncState by syncCoordinator.state.collectAsState()
    val recentSyncsJson by syncCoordinator.recentSyncsJson.collectAsState()
    // Re-render "N min ago" texts every 30 s.
    val nowMs by produceState(System.currentTimeMillis()) {
        while (true) { delay(30_000); value = System.currentTimeMillis() }
    }
    val syncing = syncState is SyncState.Connecting || syncState is SyncState.Syncing
    val syncPill = syncPillText(syncState, nowMs)
    val pullState = rememberPullToRefreshState()
    if (pullState.isRefreshing) {
        LaunchedEffect(Unit) {
            syncCoordinator.sync("PULL").join()
            pullState.endRefresh()
        }
    }

    // Navigation & UI state
    var currentTab by remember { mutableStateOf(MainTab.TODAY) }
    var activeDetailMetric by remember { mutableStateOf<String?>(null) }
    var sleepNightIdx by remember { mutableStateOf<Int?>(null) } // a night opened from Sleep Trends
    var editNightKey by remember { mutableStateOf<String?>(null) } // open that night's editor (notification Edit)
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var checkStep by remember { mutableStateOf(CheckFlowStep.NONE) }
    var checkCountdown by remember { mutableStateOf(60) }
    var checkResult by remember { mutableStateOf<MorningCheckResult?>(null) }
    // A check saved a moment ago, shown until the reloaded series has it (so the start card doesn't flash back).
    var savedCheck by remember { mutableStateOf<Pair<LocalDate, MorningCheck>?>(null) }
    // readiness when the check began (MC2's "79 → 90"); null when the result is reopened from Today's header line
    var checkBefore by remember { mutableStateOf<Int?>(null) }
    var checkReopened by remember { mutableStateOf(false) }
    fun onCheckResult(r: MorningCheckResult) {
        checkResult = r
        if (r is MorningCheckResult.Saved) savedCheck = localDateOf(r.check.measuredAtMs, ZoneId.systemDefault()) to r.check
    }

    // A series loaded yesterday is reloaded when the app comes back, so the morning check card returns.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshIfDateChanged() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var dailyExpanded by remember { mutableStateOf(false) }
    var recoveryExpanded by remember { mutableStateOf(false) }
    var viewingHistoryDayIndex by remember { mutableStateOf<Int?>(null) }
    var activeSheet by remember { mutableStateOf(ActiveSheet.NONE) }

    // Detail chart state
    var selectedRange by remember { mutableStateOf("Month") }
    var selectedChartDayIdx by remember { mutableStateOf(Int.MAX_VALUE) }

    // Settings state (persisted in AppSettings)
    var homelabUrl by remember { mutableStateOf(settings.homelabBaseUrl) }
    var homelabToken by remember { mutableStateOf(settings.homelabApiToken) }
    var anthropicKey by remember { mutableStateOf(settings.anthropicApiKey) }
    var useMetricUnits by remember { mutableStateOf(settings.useMetricUnits) }

    var profileName by remember { mutableStateOf(settings.profileName) }
    var skyPreview by remember { mutableStateOf(settings.skyPreview) }
    var syncMin by remember { mutableStateOf(settings.backgroundSyncMin) }
    var showSky by remember { mutableStateOf(false) }

    // System back (button or edge swipe) does what the on-screen back does, innermost screen first.
    BackHandler(
        enabled = activeSheet != ActiveSheet.NONE || checkStep != CheckFlowStep.NONE || activeDetailMetric != null ||
            viewingHistoryDayIndex != null || currentTab != MainTab.TODAY
    ) {
        when {
            activeSheet != ActiveSheet.NONE -> activeSheet = ActiveSheet.NONE
            checkStep != CheckFlowStep.NONE -> checkStep = CheckFlowStep.NONE
            sleepNightIdx != null -> sleepNightIdx = null
            activeDetailMetric != null -> activeDetailMetric = null
            viewingHistoryDayIndex != null -> viewingHistoryDayIndex = null
            else -> currentTab = MainTab.TODAY
        }
    }

    var chatMessages by remember { mutableStateOf(listOf<ClaudeCoachRepository.ChatMessage>()) }
    var customCoachInput by remember { mutableStateOf("") }
    var coachPending by remember { mutableStateOf(false) }

    // Countdown while measuring; the BLE callback moves the flow to the result.
    LaunchedEffect(checkStep) {
        if (checkStep == CheckFlowStep.MEASURING) {
            checkCountdown = 60
            checkResult = null
            val ticker = launch {
                while (checkCountdown > 0) {
                    delay(1000)
                    checkCountdown--
                }
            }
            // debug builds without a band: `adb shell setprop debug.check fail|unsaved|noband|<HRV ms>` plays that outcome after 6 s (a number is saved)
            val fake = if ((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) try { Runtime.getRuntime().exec(arrayOf("getprop", "debug.check")).inputStream.bufferedReader().readText().trim() } catch (_: Exception) { "" } else ""
            if (fake.isNotEmpty()) { delay(6_000); val c = MorningCheck(fake.toDoubleOrNull() ?: 64.0, System.currentTimeMillis(), MorningCheck.SOURCE_HRV)
                onCheckResult(when (fake) { "fail" -> MorningCheckResult.MeasureFailed; "noband" -> MorningCheckResult.NoBand; "unsaved" -> MorningCheckResult.SaveFailed(c)
                    else -> syncCoordinator.retrySaveMorningCheck(MorningCheckResult.SaveFailed(c)) }) }
            else onCheckResult(syncCoordinator.morningCheck()) // saved inside, even if this screen is left meanwhile
            ticker.cancel()
            if (checkStep == CheckFlowStep.MEASURING) checkStep = CheckFlowStep.RESULT
        }
    }

    // DS3 loading state: a quiet line, no full-screen spinner
    val days = viewModel.state.collectAsState().value
    if (days == null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(HealthColors.BgDeep)
                .padding(16.dp)
        ) {
            Text("Loading your data…", color = HealthColors.TextSecondary, fontSize = HealthType.Small)
        }
        return
    }

    val today = days.last()
    if (showSky) {   // Sky (preview), full screen
        com.jcwear.coach.ui.sky.SkyPreviewScreen(readiness = today.readiness, onBack = { showSky = false })
        return
    }
    LaunchedEffect(openNightKey, days) {
        val key = openNightKey ?: return@LaunchedEffect
        val idx = days.indexOfLast { it.sleep?.sessionKey == key }
        if (idx >= 0) {
            activeDetailMetric = "sleepTrends"
            sleepNightIdx = idx
            editNightKey = key
        }
        onNightOpened()
    }
    val activeDay = viewingHistoryDayIndex?.let { days.getOrNull(it) } ?: today
    // Coach and backup get real days only, newest first.
    val recentReal = days.filter { it.hasData }.reversed().take(30)

    CompositionLocalProvider(LocalUnitSystem provides unitSystemOf(useMetricUnits), com.jcwear.coach.ui.sky.LocalCheckIn provides viewModel::saveCheckIn) {
    WeightLogScope(viewModel, days, settings.weightKg) {
    // Coach: a question goes to the repository with the last 14 real days; the answer (Claude, or the offline fallback) follows
    val askCoach: (String) -> Unit = askCoach@{ question ->
        if (coachPending) return@askCoach   // one paid call at a time (A02)
        val updated = (chatMessages + ClaudeCoachRepository.ChatMessage("user", question)).takeLast(4)
        chatMessages = updated
        customCoachInput = ""
        coachPending = true
        scope.launch {
            try {
                val reply = coachRepo.askClaudeCoach(
                    messages = updated,
                    includeHealthContext = true,
                    recentReports = recentReal,
                    homelabBaseUrl = homelabUrl,
                    apiToken = homelabToken,
                    anthropicApiKey = anthropicKey
                )
                chatMessages = (updated + ClaudeCoachRepository.ChatMessage("assistant", reply)).takeLast(4)
            } finally { coachPending = false }
        }
    }
    val handOffToClaude: (String) -> Unit = { question ->
        val prompt = coachRepo.buildClaudeProPrompt(
            userQuestion = question.ifBlank { "Based on my last 14 days, how should I train today?" },
            recentReports = recentReal
        )
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Health++ Claude Pro Brief", prompt))
        Toast.makeText(context, "Copied 14-day brief! Paste in Claude Pro.", Toast.LENGTH_LONG).show()
        launchClaudeProAppOrWeb(context)
    }
    // Settings, built once for the shipped page and the sky's (SE1)
    val settingsUi = SettingsUi(
                connectionState = connState,
                syncStatusText = syncPill.first,
                batteryPct = batteryPct,
                bandNote = settings.bandClockDriftSec?.takeIf { abs(it) > 120 }?.let { "Band clock is ${abs(it) / 60} min off" },
                lastBackupText = remember(recentSyncsJson, homelabUrl, nowMs) { // re-read after each recorded event
                    when {
                        homelabUrl.isBlank() -> "Set up backup"
                        settings.lastBackupError.isNotBlank() -> "Backup failed: ${settings.lastBackupError} · Retry"
                        settings.lastBackupAt > 0 -> "Backed up ${agoText(settings.lastBackupAt, nowMs)}"
                        else -> "Not backed up yet"
                    }
                },
                cleanupPending = cleanupPending,
                recentSyncs = remember(recentSyncsJson) {
                    val arr = JSONArray(recentSyncsJson)
                    (0 until arr.length()).map { recentSyncLine(arr.getJSONObject(it)) }
                },
                onForgetBand = onForgetBand,
                companionPaired = companionPaired,
                onPairCompanion = onPairCompanion,
                homelabUrl = homelabUrl,
                useMetricUnits = useMetricUnits,
                historyDays = days.count { it.hasData },
                onOpenSyncSheet = { activeSheet = ActiveSheet.SYNC },
                onBackupNow = {
                    if (homelabUrl.isBlank()) activeSheet = ActiveSheet.SERVER_CONFIG
                    else syncCoordinator.backupNow()
                },
                onEditServerUrl = { activeSheet = ActiveSheet.SERVER_CONFIG },
                onToggleUnits = {
                    useMetricUnits = !useMetricUnits
                    settings.useMetricUnits = useMetricUnits
                },
                profileName = profileName,
                heightText = settings.heightCm?.let { String.format(java.util.Locale.US, "%.0f", if (useMetricUnits) it else it / 2.54) } ?: "",
                weightText = settings.weightKg?.let { String.format(java.util.Locale.US, "%.0f", if (useMetricUnits) it else it / 0.45359237) } ?: "",
                onSaveName = { profileName = it; settings.profileName = it },
                onSaveHeight = { settings.heightCm = parseHeightCm(it, useMetricUnits); viewModel.refresh() },
                onSaveWeight = { settings.weightKg = parseWeightKg(it, useMetricUnits); viewModel.refresh() },
                morningNotifyOn = morningNotifyOn,
                onToggleMorningNotify = onToggleMorningNotify,
                bedtime = bedtime,
                exportStatus = exportStatus,
                skyPreviewOn = skyPreview,
                onToggleSkyPreview = { skyPreview = !skyPreview; settings.skyPreview = skyPreview },
                onOpenSky = { showSky = true },
                syncMin = syncMin,
                onSetSyncMin = { syncMin = it; settings.backgroundSyncMin = it; com.jcwear.coach.ble.SyncWorker.schedule(context, changed = true) },
                onExportAll = {
                    if (exportStatus != EXPORTING) scope.launch {
                        exportStatus = EXPORTING
                        exportStatus = try {
                            val zip = viewModel.exportAll(context.cacheDir, days)
                            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", zip)
                            context.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                    "Share Health++ export"
                                )
                            )
                            null
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            "Export failed: ${e.message ?: e.javaClass.simpleName}. Free space and try again."
                        }
                    }
                }
    )
    // lock plan step 5: with "Sky (preview)" on, Today, Sleep, Trends and Coach are drawn on the sky (API 29+; the other tabs keep Instrument
    // until theirs land)
    // a metric's page is on the sky too (MD1–MD4); Sleep's night pages are not yet
    val skyMetric = activeDetailMetric?.takeIf { it != "sleep" && it != "sleepTrends" && sleepNightIdx == null }
    val skyTab = skyPreview && (currentTab == MainTab.TODAY || currentTab == MainTab.SLEEP || currentTab == MainTab.TRENDS || currentTab == MainTab.COACH || currentTab == MainTab.SETTINGS) &&
        (activeDetailMetric == null || skyMetric != null)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HealthColors.BgDeep)
            .nestedScroll(pullState.nestedScrollConnection)
    ) {
        if (skyTab) com.jcwear.coach.ui.sky.SkyTabs(
            tab = currentTab,
            days = days,
            battery = batteryPct,
            onSaveLabel = viewModel::saveLabel,
            coach = com.jcwear.coach.ui.sky.SkyCoachChat(chatMessages, coachPending, customCoachInput, { customCoachInput = it }, askCoach, handOffToClaude),
            check = today.morningCheck ?: savedCheck?.takeIf { it.first == today.date }?.second,
            syncFailed = syncPill.first.takeIf { syncPill.second },
            onSelectTab = { tab -> currentTab = tab },
            onStartCheck = { checkStep = CheckFlowStep.INTRO },
            onRetrySync = {
                when ((syncState as? SyncState.Failed)?.reason) {
                    SyncFailureReason.PERMISSION_MISSING -> onRequestBlePermissions()
                    SyncFailureReason.BLUETOOTH_OFF -> context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    else -> syncCoordinator.sync("RETRY")
                }
            },
            // on the sky, Sleep opens the Sleep tab (its night is drawn there, SL1)
            onOpenMetric = { metricId -> if (metricId == "sleep") currentTab = MainTab.SLEEP else { selectedChartDayIdx = days.lastIndex; activeDetailMetric = metricId } },
            onOpenCalendar = { activeSheet = ActiveSheet.CALENDAR },
            metric = skyMetric, range = selectedRange, onRange = { selectedRange = it },
            selIdx = selectedChartDayIdx, onSelIdx = { selectedChartDayIdx = it }, onBack = { activeDetailMetric = null },
            loadDay = { id -> viewModel.dayReadings(id, days) },
            calendarOpen = activeSheet == ActiveSheet.CALENDAR, onCloseCalendar = { activeSheet = ActiveSheet.NONE },
            onOpenDay = { idx -> viewingHistoryDayIndex = idx.takeIf { it != days.lastIndex }; activeSheet = ActiveSheet.NONE; currentTab = MainTab.TODAY },
            pastIdx = viewingHistoryDayIndex, onBackToToday = { viewingHistoryDayIndex = null },
            settings = com.jcwear.coach.ui.sky.SkySettingsArgs(settingsUi, when (val st = syncState) {
                is SyncState.Failed -> if (st.reason == SyncFailureReason.BLUETOOTH_OFF) com.jcwear.coach.domain.SettingsPage.Band.BLUETOOTH_OFF else com.jcwear.coach.domain.SettingsPage.Band.NOT_FOUND
                is SyncState.Connecting, is SyncState.Syncing -> com.jcwear.coach.domain.SettingsPage.Band.SYNCING
                else -> com.jcwear.coach.domain.SettingsPage.Band.CONNECTED
            }, settings.lastSyncAt, nowMs, onBack = { currentTab = MainTab.TODAY }),
            checkSheet = if (checkStep == CheckFlowStep.NONE) null else com.jcwear.coach.ui.sky.SkyCheckArgs(
                checkStep, checkCountdown, liveFrames.mapNotNull { f -> f.hrBpm.takeIf { it > 0 } }, checkResult, checkBefore, checkReopened,
                onBegin = { checkBefore = today.readiness; checkReopened = false; onRequestBlePermissions(); checkStep = CheckFlowStep.MEASURING },
                onClose = { checkStep = CheckFlowStep.NONE },
                onRetrySave = { failed -> scope.launch { onCheckResult(syncCoordinator.retrySaveMorningCheck(failed)) } },
                onRedo = { checkReopened = false; checkStep = CheckFlowStep.INTRO }),
            onOpenCheck = {
                (today.morningCheck ?: savedCheck?.takeIf { it.first == today.date }?.second)?.let { c ->
                    checkResult = MorningCheckResult.Saved(c); checkBefore = null; checkReopened = true; checkStep = CheckFlowStep.RESULT }
            }
        ) else Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (loadFailed) {
                HealthCard(onClick = { viewModel.refresh() }) {
                    Text("Couldn't load data · Retry", color = HealthColors.ScoreCoral, fontSize = HealthType.Small, fontWeight = FontWeight.Medium)
                }
            }
            when {
                checkStep != CheckFlowStep.NONE -> {
                    MorningCheckFlowView(
                        step = checkStep,
                        secondsRemaining = checkCountdown,
                        liveHrBpm = liveFrames.lastOrNull()?.hrBpm?.takeIf { it > 0 },
                        result = checkResult,
                        today = today,
                        days = days,
                        onBeginMeasuring = {
                            onRequestBlePermissions()
                            checkStep = CheckFlowStep.MEASURING
                        },
                        onDone = { checkStep = CheckFlowStep.NONE },
                        onRetrySave = { failed -> scope.launch { onCheckResult(syncCoordinator.retrySaveMorningCheck(failed)) } },
                        onCancel = { checkStep = CheckFlowStep.NONE }
                    )
                }

                activeDetailMetric != null -> {
                    val metricId = activeDetailMetric!!
                    val night = sleepNightIdx
                    if (night != null) {
                        val nightDay = days[night.coerceAtMost(days.lastIndex)]
                        SleepDetailView(
                            day = nightDay, days = days, onSaveLabel = viewModel::saveLabel,
                            onBack = { sleepNightIdx = null; editNightKey = null },
                            openEditor = editNightKey != null && editNightKey == nightDay.sleep?.sessionKey,
                            lastSyncAt = settings.lastSyncAt
                        )
                    } else if (metricId == "sleepTrends") {
                        SleepTrendsView(days = days, onOpenNight = { sleepNightIdx = it }, onBack = { activeDetailMetric = null })
                    } else if (metricId == "sleep") {
                        SleepDetailView(day = activeDay, days = days, onSaveLabel = viewModel::saveLabel, onBack = { activeDetailMetric = null }, lastSyncAt = settings.lastSyncAt)
                    } else {
                        MetricDetailView(
                            metricId = metricId,
                            days = days,
                            selectedRange = selectedRange.takeIf { it != "Today" } ?: "Month",   // the old page has no Today range
                            selectedDayIndex = selectedChartDayIdx,
                            onSelectRange = { selectedRange = it },
                            onSelectDayIndex = { selectedChartDayIdx = it },
                            onBack = { activeDetailMetric = null }
                        )
                    }
                }

                currentTab == MainTab.TODAY -> {
                    TodayTabView(
                        day = activeDay,
                        days = days,
                        isHistoricalView = viewingHistoryDayIndex != null,
                        morningCheck = today.morningCheck ?: savedCheck?.takeIf { it.first == today.date }?.second,
                        dailyExpanded = dailyExpanded,
                        recoveryExpanded = recoveryExpanded,
                        syncPill = syncPill,
                        syncing = syncing,
                        batteryPct = batteryPct,
                        useMetricUnits = useMetricUnits,
                        userName = profileName,
                        onSyncPillClick = {
                            when ((syncState as? SyncState.Failed)?.reason) {
                                SyncFailureReason.PERMISSION_MISSING -> onRequestBlePermissions() // sync starts once granted
                                SyncFailureReason.BLUETOOTH_OFF -> context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                else -> syncCoordinator.sync("RETRY")
                            }
                        },
                        onExitHistory = { viewingHistoryDayIndex = null },
                        onStartMorningCheck = { checkStep = CheckFlowStep.INTRO },
                        onOpenVerdictSheet = { activeSheet = ActiveSheet.VERDICT },
                        onToggleDailyExpand = { dailyExpanded = !dailyExpanded },
                        onToggleRecoveryExpand = { recoveryExpanded = !recoveryExpanded },
                        lastSyncAt = settings.lastSyncAt,
                        onOpenMetricDetail = { metricId ->
                            selectedChartDayIdx = viewingHistoryDayIndex ?: days.lastIndex
                            activeDetailMetric = metricId
                        }
                    )
                }

                // the Sleep tab exists on the sky only; with the switch off (or API < 29) it shows the shipped Sleep Trends
                currentTab == MainTab.SLEEP -> SleepTrendsView(days = days, onOpenNight = { sleepNightIdx = it; activeDetailMetric = "sleepTrends" }, onBack = { currentTab = MainTab.TODAY })

                currentTab == MainTab.TRENDS -> {
                    TrendsTabView(
                        days = days,
                        onOpenCalendar = { activeSheet = ActiveSheet.CALENDAR },
                        onOpenMetricDetail = { metricId ->
                            selectedChartDayIdx = days.lastIndex
                            activeDetailMetric = metricId
                        }
                    )
                }

                currentTab == MainTab.COACH -> {
                    CoachTabView(
                        messages = chatMessages,
                        recoveryChip = today.recovery?.let { r ->
                            MetricInsights.chip(Metrics.recovery, days, today.date, unitSystemOf(useMetricUnits)).let { (t, _) -> "Recovery $r · $t" to Status.NORMAL }
                        },
                        inputText = customCoachInput,
                        onInputChange = { customCoachInput = it },
                        onAskQuestion = askCoach,
                        onAskInClaudeProApp = handOffToClaude
                    )
                }

                currentTab == MainTab.SETTINGS -> {
                    SettingsTabView(settingsUi)
                }
            }
        }

        if (!skyTab) PullToRefreshContainer(state = pullState, modifier = Modifier.align(Alignment.TopCenter))

        // Bottom Navigation Bar (4 tabs: Today · Trends · Coach · Settings); the sky Today draws its own on glass
        if (!skyTab) BottomNavBar(
            activeTab = currentTab,
            onSelectTab = { tab ->
                activeDetailMetric = null
                sleepNightIdx = null
                checkStep = CheckFlowStep.NONE
                currentTab = tab
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        val saveServerConfig = { url: String, token: String, key: String ->
            settings.homelabBaseUrl = url
            settings.homelabApiToken = token
            settings.anthropicApiKey = key
            homelabUrl = settings.homelabBaseUrl
            homelabToken = settings.homelabApiToken
            anthropicKey = settings.anthropicApiKey
        }
        // on the sky the Calendar is its own glass sheet (SkyTabs), and the server is a dialog like Settings' other edits (ST1)
        if (skyTab && activeSheet == ActiveSheet.SERVER_CONFIG)
            ServerConfigDialog(homelabUrl, homelabToken, anthropicKey, saveServerConfig) { activeSheet = ActiveSheet.NONE }
        else if (activeSheet != ActiveSheet.NONE && !(skyTab && activeSheet == ActiveSheet.CALENDAR)) {
            BottomSheetOverlay(
                sheet = activeSheet,
                connectionState = connState,
                syncStatusText = syncPill.first,
                batteryPct = batteryPct,
                day = activeDay,
                days = days,
                homelabUrl = homelabUrl,
                homelabToken = homelabToken,
                anthropicKey = anthropicKey,
                onSaveServerConfig = saveServerConfig,
                onTriggerSync = {
                    onRequestBlePermissions()
                    syncCoordinator.sync("MANUAL")
                    activeSheet = ActiveSheet.NONE
                },
                onSelectHistoryDay = { idx ->
                    viewingHistoryDayIndex = idx.takeIf { it != days.lastIndex }
                    activeSheet = ActiveSheet.NONE
                    currentTab = MainTab.TODAY
                },
                onDismiss = { activeSheet = ActiveSheet.NONE }
            )
        }
    }
    }
    }
}

internal fun launchClaudeProAppOrWeb(context: Context) {
    try {
        val pkgIntent = context.packageManager.getLaunchIntentForPackage("com.anthropic.claude")
        if (pkgIntent != null) {
            pkgIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(pkgIntent)
            return
        }
    } catch (_: Exception) {}
    try {
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/new")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(webIntent)
    } catch (_: Exception) {}
}

private const val EXPORTING = "Exporting…"
