package com.jcwear.coach.ui

import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jcwear.coach.ble.J2208BleManager
import com.jcwear.coach.data.CsvExporter
import com.jcwear.coach.data.LocalHealthDatabase
import com.jcwear.coach.domain.DayMetrics
import com.jcwear.coach.domain.SleepLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Loads dashboard data off the main thread; null until the first load finishes. */
class DashboardViewModel(
    private val database: LocalHealthDatabase,
    private val bleManager: J2208BleManager,
    private val settings: com.jcwear.coach.data.AppSettings
) : ViewModel() {

    private val refreshTick = MutableStateFlow(0)
    private var last: List<DayMetrics>? = null
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<List<DayMetrics>?> =
        refreshTick
            // mapLatest drops a stale load when a newer refresh arrives
            .mapLatest {
                try {
                    withContext(Dispatchers.IO) {
                        val t0 = System.nanoTime()
                        buildDashboardState(database, LocalDate.now(), settings.heightCm, settings.weightKg)
                            .also { Log.i("DashboardViewModel", "series_load_ms=${(System.nanoTime() - t0) / 1_000_000} days=${it.size}") }
                    }
                        .also { last = it; _loadFailed.value = false }
                } catch (e: SQLiteException) {
                    Log.e("DashboardViewModel", "Load failed; keeping last good state", e)
                    _loadFailed.value = true
                    last
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        bleManager.onDataUpdated = { refresh() }
    }

    fun refresh() = refreshTick.update { it + 1 }

    /** CK1: stores the morning's check-in and reloads, so the sleep score and readiness take it at once. */
    fun saveCheckIn(date: LocalDate, c: com.jcwear.coach.domain.CheckIn) {
        viewModelScope.launch(Dispatchers.IO) { if (database.putCheckIn(date, c)) refresh() }
    }

    /** A metric page's Today range (MD2, MD4): today's readings from the band's timed records; null for a metric without them. */
    suspend fun dayReadings(metricId: String, days: List<DayMetrics>): com.jcwear.coach.domain.DayReadings.Day? = withContext(Dispatchers.IO) {
        val day = days.lastOrNull() ?: return@withContext null
        val t = com.jcwear.coach.domain.SleepAndReadinessEngine::parseDateTime
        fun <R> recs(all: List<R>, time: (R) -> String, v: (R) -> Double?) = all.mapNotNull { r -> t(time(r))?.let { at -> v(r)?.let { at to it } } }
        try { when (metricId) {
            // the same plausible ranges the daily series keeps (DailySeriesRepository)
            "hrv" -> com.jcwear.coach.domain.DayReadings.readings(recs(database.getAllHrvRecords(), { it.deviceTime }) { r -> r.hrvMs.takeIf { it in 15..200 }?.toDouble() }, day.date, day)
            "rhr" -> com.jcwear.coach.domain.DayReadings.readings(recs(database.getAllHrRecords(), { it.deviceTime }) { r -> r.bpm.takeIf { it in 38..205 }?.toDouble() }, day.date, day.copy(morningCheck = null))
            "spo2" -> com.jcwear.coach.domain.DayReadings.readings(recs(database.getAllSpo2Records(), { it.deviceTime }) { r -> r.spo2Pct.takeIf { it in 85..100 }?.toDouble() }, day.date, day.copy(morningCheck = null))
            "skinTemp" -> com.jcwear.coach.domain.DayReadings.readings(recs(database.getAllTempRecords(), { it.deviceTime }) { r -> r.tempC.takeIf { it in 31.0..41.0 } }, day.date, day.copy(morningCheck = null))
            "steps" -> com.jcwear.coach.domain.DayReadings.steps(recs(database.getAllStepRecords(), { it.deviceTime }) { it.steps.toDouble() }, day.date, days)
            else -> null
        } } catch (e: SQLiteException) {   // the page shows no Today range instead of crashing (A04)
            Log.e("DashboardViewModel", "Today range for $metricId failed", e); null
        }
    }

    /** Called when the app comes back to the foreground: a series loaded yesterday is reloaded for the new day. */
    fun refreshIfDateChanged(today: LocalDate = LocalDate.now()) {
        val loaded = last?.lastOrNull()?.date ?: return
        if (loaded != today) refresh()
    }

    /** S4: zip of every table + daily summary in [cacheDir]/exports; throws on failure (nothing else changes). */
    suspend fun exportAll(cacheDir: java.io.File, days: List<DayMetrics>): java.io.File = withContext(Dispatchers.IO) {
        CsvExporter(database, java.io.File(cacheDir, "exports")).export(days, LocalDate.now())
    }

    /** R5: true when the row was written; the dashboard reloads on success. */
    suspend fun putWeight(date: LocalDate, log: com.jcwear.coach.domain.WeightLog): Boolean =
        withContext(Dispatchers.IO) { database.putWeight(date, log) }.also { if (it) refresh() }

    suspend fun deleteWeight(date: LocalDate): Boolean =
        withContext(Dispatchers.IO) { database.deleteWeight(date) }.also { if (it) refresh() }

    fun saveLabel(label: SleepLabel) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                database.putLabel(label)
            } catch (e: SQLiteException) {
                Log.e("DashboardViewModel", "Label save failed", e)
            }
            refresh()
        }
    }

    override fun onCleared() {
        bleManager.onDataUpdated = null
    }
}
