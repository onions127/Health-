package com.jcwear.coach.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Settings on the sky (boards se1 A, UH1): the band as the hero. Its battery large, its state as the word, when it last synced
 * and when it will next; the button over the sky does what the state needs (Sync now, Retry, Turn on).
 */
object SettingsPage {
    enum class Band { CONNECTED, SYNCING, NOT_FOUND, BLUETOOTH_OFF }
    data class Hero(val number: String, val word: String, val detail: String, val button: String)

    /** Under 20% the band asks to be charged (UH1). */
    const val LOW_BATTERY = 20
    private val HM = DateTimeFormatter.ofPattern("HH:mm")

    fun hero(band: Band, battery: Int?, lastSyncMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Hero {
        val last = if (lastSyncMs > 0) Instant.ofEpochMilli(lastSyncMs).atZone(zone).format(HM) else null
        val next = if (lastSyncMs > 0) Instant.ofEpochMilli(maxOf(lastSyncMs + 30 * 60_000L, nowMs)).atZone(zone).format(HM) else null
        val n = battery?.toString() ?: "—"
        return when (band) {
            Band.BLUETOOTH_OFF -> Hero(n, "Bluetooth is off", "Turn it on to sync" + (last?.let { " · last $it" } ?: ""), "Turn on")
            Band.NOT_FOUND -> Hero(n, "Band not found", last?.let { "Battery when last seen, $it" } ?: "Keep the band near the phone", "Retry")
            Band.SYNCING -> Hero(n, "Syncing…", "Battery" + (last?.let { " · last synced $it" } ?: ""), "Sync now")
            Band.CONNECTED -> if (battery != null && battery < LOW_BATTERY) Hero(n, "Charge your band", "Battery low" + (last?.let { " · synced $it" } ?: ""), "Sync now")
                else Hero(n, if (last == null) "Not synced yet" else "Band connected",
                    if (last == null) "Open the app near your band" else "Battery · synced $last · next sync $next", "Sync now")
        }
    }
}
