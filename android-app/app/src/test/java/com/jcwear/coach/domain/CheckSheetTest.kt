package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** The morning check's sheet over Today (MC1 B, MC2, BD6). */
class CheckSheetTest {
    private val z = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 23)
    private fun at(d: LocalDate, h: Int, m: Int) = LocalDateTime.of(d, java.time.LocalTime.of(h, m)).toInstant(z).toEpochMilli()
    private val check = MorningCheck(64.4, at(today, 7, 11), MorningCheck.SOURCE_HRV)
    /** 40 days: HRV 54–64 (alternating), resting HR 52; today has [last]. */
    private fun days(last: (DayMetrics) -> DayMetrics = { it }) = (0 until 40).map { i ->
        DayMetrics(date = today.minusDays((39 - i).toLong()), hrvMs = if (i % 2 == 0) 54.0 else 64.0, rhrBpm = 52.0, readiness = 81)
    }.let { it.dropLast(1) + last(it.last()) }

    @Test fun intro() {
        val s = CheckSheet.intro(days(), z)
        assertEquals("Begin 60-second check", s.primary); assertEquals("Not now", s.quiet)
        assertNull("no check before today", s.note)
        val withLast = days().mapIndexed { i, d -> if (i == 38) d.copy(morningCheck = MorningCheck(58.2, at(d.date, 7, 4), "hrv")) else d }
        assertEquals("Last check · yesterday 07:04 · 58 ms", CheckSheet.intro(withLast, z).note)
    }

    @Test fun measuring() {
        assertEquals(CheckSheet.Sheet("Keep still", right = "42 s left", primary = "Stop", outlined = true), CheckSheet.measuring(42))
    }

    @Test fun resultSaysWhatTheSkyDid() {
        val d = days { it.copy(morningCheck = check, rhrBpm = 52.0, readiness = 90) }
        val s = CheckSheet.result(d, check, before = 79, reopened = false, zone = z)
        assertEquals("Check done · 07:11", s.title)
        assertEquals(CheckSheet.Row("HRV", "64 ms", "Within your normal (54–64 ms)"), s.rows[0])
        assertEquals(CheckSheet.Row("Resting heart rate", "52 bpm", "Within your normal (52–52 bpm)").label, s.rows[1].label)
        assertEquals(CheckSheet.Row("Readiness", "79 → 90", "The sky cleared with it"), s.rows[2])
        assertNull(s.quiet)
        assertEquals("More cloud with it", CheckSheet.result(days { it.copy(morningCheck = check, readiness = 62) }, check, 70, false, z).rows[2].sub)
        assertEquals("The sky stays as it was", CheckSheet.result(days { it.copy(morningCheck = check, readiness = 84) }, check, 82, false, z).rows[2].sub)
    }

    @Test fun reopenedAndBeforeTheReload() {
        val reopened = CheckSheet.result(days { it.copy(morningCheck = check, readiness = 90) }, check, null, reopened = true, zone = z)
        assertEquals(CheckSheet.Row("Readiness", "90", "With this morning’s check"), reopened.rows.last())
        assertEquals("Redo", reopened.quiet)
        // saved, but the day is not reloaded with it yet
        assertEquals(CheckSheet.Row("Readiness", "…", "Updating with this check"), CheckSheet.result(days(), check, 79, false, z).rows.last())
    }

    @Test fun failures() {
        assertEquals("Readiness stays at 79, from last night, until a check works.", CheckSheet.failed(79).note)
        assertEquals("Try again", CheckSheet.failed(null).primary)
        assertEquals("Readiness stays at 96, from your earlier check, until a check works.", CheckSheet.failed(96, redo = true).note)
        val u = CheckSheet.unsaved(check)
        assertEquals(CheckSheet.Row("HRV this morning", "64 ms", "On this phone, not stored yet"), u.rows.single())
        assertEquals("Later: retry on the next sync", u.quiet)
        assertEquals("Band not found", CheckSheet.noBand().title)
    }
}
