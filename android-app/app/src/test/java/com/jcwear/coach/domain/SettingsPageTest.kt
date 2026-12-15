package com.jcwear.coach.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Settings (se1 A, UH1): the band's state as the hero, and the button it needs. */
class SettingsPageTest {
    private val z = ZoneOffset.UTC
    private val synced = LocalDateTime.of(2026, 11, 23, 15, 2).toInstant(z).toEpochMilli()
    private val now = LocalDateTime.of(2026, 11, 23, 15, 10).toInstant(z).toEpochMilli()

    @Test fun states() {
        assertEquals(SettingsPage.Hero("61", "Band connected", "Battery · synced 15:02 · next sync 15:32", "Sync now"),
            SettingsPage.hero(SettingsPage.Band.CONNECTED, 61, synced, now, z))
        assertEquals(SettingsPage.Hero("61", "Band not found", "Battery when last seen, 15:02", "Retry"),
            SettingsPage.hero(SettingsPage.Band.NOT_FOUND, 61, synced, now, z))
        assertEquals("Turn on", SettingsPage.hero(SettingsPage.Band.BLUETOOTH_OFF, 61, synced, now, z).button)
        assertEquals("Charge your band", SettingsPage.hero(SettingsPage.Band.CONNECTED, 14, synced, now, z).word)
        assertEquals("Not synced yet", SettingsPage.hero(SettingsPage.Band.CONNECTED, null, 0L, now, z).word)
    }

    /** Background sync's interval (2026-12-04): the next sync follows it; off shows none. */
    @Test fun syncInterval() {
        assertEquals("Battery · synced 15:02 · next sync 17:02", SettingsPage.hero(SettingsPage.Band.CONNECTED, 61, synced, now, z, syncMin = 120).detail)
        assertEquals("Battery · synced 15:02", SettingsPage.hero(SettingsPage.Band.CONNECTED, 61, synced, now, z, syncMin = 0).detail)
        assertEquals(listOf("Off", "Every 30 min", "Every 1 h", "Every 2 h", "Every 4 h"), SettingsPage.SYNC_CHOICES.map(SettingsPage::syncLabel))
    }
}
