package com.jcwear.coach.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jcwear.coach.domain.CheckIn
import com.jcwear.coach.domain.MorningCheck
import com.jcwear.coach.domain.WeightLog
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** UB1: the user's own entries go out as JSON and come back into an empty database unchanged; local rows win. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserEntriesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val day = LocalDate.of(2026, 12, 14)
    private var db: LocalHealthDatabase? = null

    @After
    fun tearDown() { db?.close(); context.deleteDatabase("jcwear_local_health.db") }

    private fun fresh(): LocalHealthDatabase { db?.close(); context.deleteDatabase("jcwear_local_health.db"); return LocalHealthDatabase(context).also { db = it } }

    @Test
    fun roundTripIntoAnEmptyDatabase() {
        val a = fresh()
        val ci = CheckIn(sleep = 1, sore = 0, feel = CheckIn.SICK, atMs = 1_799_000_000_000L, sick = 1)
        a.putCheckIn(day, ci)
        a.putWeight(day, WeightLog(81.4, 1_799_000_100_000L))
        a.putMorningCheck(day, MorningCheck(55.5, 1_799_000_200_000L, MorningCheck.SOURCE_HRV))
        // through JSON text, as the server would hand it back
        val wire = a.userEntries().map { JSONObject(it.toString()) }
        assertEquals(3, wire.size)

        val b = fresh()
        assertEquals(3, b.insertUserEntries(wire))
        assertEquals(mapOf(day to ci), b.getAllCheckIns())
        assertEquals(81.4, b.getAllWeightLogs()[day]!!.weightKg, 0.0)
        assertEquals(55.5, b.getAllMorningChecks()[day]!!.rmssdMs, 0.0)
        assertEquals(0, b.insertUserEntries(wire))                 // already there: nothing added

        b.putCheckIn(day, ci.copy(feel = 4, sick = null))           // the phone's newer answer is kept
        b.insertUserEntries(wire)
        assertEquals(4, b.getAllCheckIns()[day]!!.feel)
    }
}
