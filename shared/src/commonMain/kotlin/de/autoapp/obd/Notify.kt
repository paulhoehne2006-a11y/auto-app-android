package de.autoapp.obd

import androidx.compose.runtime.Composable
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.de

/** Lokale Mitteilungen auf dem Handy (kein Server nötig). */
interface Notifier {
    /** Fragt einmal nach der Erlaubnis (iOS/Android 13+). */
    fun requestPermission()
    /** Zeigt eine Mitteilung; gleiche [id] ersetzt eine ältere. */
    fun notify(id: String, title: String, body: String)
}

@Composable
expect fun rememberNotifier(): Notifier

/**
 * Wann eine Mitteilung kommt – bewusst selten:
 * - nach dem Abstellen höchstens eine pro 30 Minuten (Ort, km, Tank, Reichweite),
 * - beim erkannten Nachtanken,
 * - einmal, wenn die Reichweite unter 60 km fällt (bis zum nächsten Tanken).
 */
object Notices {
    const val PARK_GAP_MS = 30 * 60_000L
    const val LOW_RANGE_KM = 60

    data class Notice(val id: String, val title: String, val body: String)

    fun parked(d: AppData, nowMs: Long, hasGps: Boolean): Notice? {
        if (!d.notifyEnabled || nowMs - d.lastParkNoticeMs < PARK_GAP_MS) return null
        val parts = listOfNotNull(
            d.odometerKm?.let { "${it.de()} km" },
            d.fuelLiters?.let { "Tank ca. ${it.de(0)} l" },
            de.autoapp.obd.data.Consumption.rangeKm(d)?.let { "ca. ${it.de()} km Reichweite" },
        )
        val title = if (hasGps) "${d.profile.name} geparkt – Standort gespeichert" else "${d.profile.name} abgestellt"
        return Notice("park", title, parts.joinToString(" · ").ifEmpty { "Werte gespeichert" })
    }

    fun refuel(d: AppData, liters: Double, price: Double?): Notice? {
        if (!d.notifyEnabled) return null
        val p = price?.takeIf { it > 0 }?.let { " zu ${it.de(3)} €/l" } ?: " – Preis in „Verbrauch“ antippen"
        return Notice("refuel", "Tanken erkannt", "${liters.de(1)} l eingetragen$p")
    }

    fun lowRange(d: AppData): Notice? {
        if (!d.notifyEnabled || d.lowRangeNotified) return null
        val r = de.autoapp.obd.data.Consumption.rangeKm(d) ?: return null
        if (r >= LOW_RANGE_KM) return null
        return Notice("range", "Bald tanken", "Noch ca. ${r.de()} km Reichweite")
    }
}
