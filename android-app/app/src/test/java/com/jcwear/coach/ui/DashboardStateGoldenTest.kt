package com.jcwear.coach.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jcwear.coach.ble.J2208Protocol.HrRecord
import com.jcwear.coach.ble.J2208Protocol.HrvRecord
import com.jcwear.coach.ble.J2208Protocol.SleepBlockRecord
import com.jcwear.coach.ble.J2208Protocol.Spo2Record
import com.jcwear.coach.ble.J2208Protocol.StepEpochRecord
import com.jcwear.coach.ble.J2208Protocol.TempRecord
import com.jcwear.coach.data.LocalHealthDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Regression guard (plan D23): the values the dashboard derives from a fixed DB and a fixed date.
 * To change them on purpose, delete the golden file, re-run to re-record, and review the diff.
 *
 * The fixture is synthetic on purpose: the real band dump is personal data and stays out of git.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DashboardStateGoldenTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = LocalHealthDatabase(context)
    private val golden = File("src/test/resources/golden/dashboard_state.txt")

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase("jcwear_local_health.db")
    }

    @Test
    fun dashboardStateMatchesGolden() {
        seedFixture(today = LocalDate.of(2026, 11, 12))

        val days = buildDashboardState(db, today = LocalDate.of(2026, 11, 12))
        val actual = days.filter { it.hasData }.joinToString("\n") { d ->
            // Per-minute epochs are left out; times and stage totals pin the session.
            val s = d.sleep?.let { "${it.startTime}..${it.endTime} asleep=${it.totalSleepMin} deep=${it.deepMin} rem=${it.remMin} awake=${it.awakeMin}" }
            // Breakdowns are checked below; the golden keeps the pre-S3 projection.
            "${d.copy(sleep = null, sleepParts = null, recoveryParts = null, dailyParts = null, readinessParts = null, stepsByHour = null)}".replace(", sleepParts=null, recoveryParts=null, dailyParts=null, readinessParts=null", "").replace(", stepsByHour=null", "") + " sleep=$s"
        } + "\n"
        // S3: every shown score is its breakdown's score, so the sheet can't disagree with the number.
        days.forEach { d ->
            // StepsPace: the day by the hour adds up to the day (checked here, kept out of the golden)
            assertEquals(d.steps, d.stepsByHour?.get(24))
            assertEquals(d.sleepScore, d.sleepParts?.score)
            assertEquals(d.recovery, d.recoveryParts?.score)
            assertEquals(d.daily, d.dailyParts?.score)
            assertEquals(d.readiness, d.readinessParts?.score)
        }
        assertEquals("Gap days stay empty, not filled", 90 - 21, days.count { !it.hasData })

        if (!golden.exists()) {
            golden.parentFile?.mkdirs()
            golden.writeText(actual)
            fail("Golden recorded at ${golden.path}; review it and re-run.")
        }
        assertEquals(golden.readText(), actual)
    }

    private fun seedFixture(today: LocalDate) {
        val hrv = mutableListOf<HrvRecord>()
        val hr = mutableListOf<HrRecord>()
        val spo2 = mutableListOf<Spo2Record>()
        val temp = mutableListOf<TempRecord>()
        val steps = mutableListOf<StepEpochRecord>()
        val sleep = mutableListOf<SleepBlockRecord>()
        for (d in 20 downTo 0) {
            val date = today.minusDays(d.toLong())
            val day = date.toString()
            hrv += HrvRecord("${day}T03:30:00", 55 + d % 7, 1, 52 + d % 3, 30, 0, 0, "fixture")
            hr += HrRecord("${day}T04:00:00", 50 + d % 4, "fixture")
            hr += HrRecord("${day}T14:00:00", 80 + d % 9, "fixture")
            spo2 += Spo2Record("${day}T03:00:00", 95 + d % 4, "fixture")
            temp += TempRecord("${day}T03:00:00", 36.0 + (d % 5) / 10.0, "fixture")
            steps += StepEpochRecord("${day}T18:00:00", 6000 + d * 150, 250.0, 4.5, List(10) { 60 }, "fixture")
            val stages = List(420) { i -> when (i % 90) { in 15..35 -> 1; in 65..85 -> 3; else -> 2 } }
            sleep += SleepBlockRecord(
                deviceTime = date.minusDays(1).atTime(23, (d % 6) * 10).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                unitMinutes = 1,
                count = stages.size,
                deepMin = stages.count { it == 1 },
                lightMin = stages.count { it == 2 },
                remMin = stages.count { it == 3 },
                awakeMin = 0,
                stages = stages,
                rawHex = "fixture"
            )
        }
        db.upsertHrvRecords(hrv)
        db.upsertHrRecords(hr)
        db.upsertSpo2Records(spo2)
        db.upsertTempRecords(temp)
        db.upsertStepRecords(steps)
        db.upsertSleepBlocks(sleep)
    }
}
