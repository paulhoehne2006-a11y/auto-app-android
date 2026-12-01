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
 * - nach dem Abstellen höchstens eine pro 10 Minuten (Ort, km, Tank, Reichweite),
 * - Batterie schwach / lädt nicht: höchstens einmal am Tag,
 * - Rußfilter-Reinigung läuft bzw. wurde durchs Abstellen unterbrochen: höchstens alle 30 Minuten,
 * - beim erkannten Nachtanken,
 * - einmal bei 100 km Reichweite mit Hinweis, einmal unter 60 km (jeweils bis zum nächsten Tanken).
 */
object Notices {
    const val PARK_GAP_MS = 10 * 60_000L
    const val DAY_MS = 24 * 60 * 60_000L
    const val LOW_RANGE_KM = 60
    const val PLAN_RANGE_KM = 100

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

    /** Einmal bei 100 km: rechtzeitig planen, statt auf der letzten Rille zu suchen. */
    fun planRefuel(d: AppData): Notice? {
        if (!d.notifyEnabled || d.range100Notified || d.lowRangeNotified) return null
        val r = de.autoapp.obd.data.Consumption.rangeKm(d) ?: return null
        if (r > PLAN_RANGE_KM || r < LOW_RANGE_KM) return null
        val tip = if (d.profile.fuelType.contains("Diesel", true))
            "Diesel nie leer fahren – sonst kann Luft ins System kommen und der Motor springt nicht mehr an."
        else "Ganz leer fahren schadet der Kraftstoffpumpe."
        return Notice("range", "Noch ca. ${r.de()} km Reichweite", "Zeit, den nächsten Tankstopp einzuplanen. $tip")
    }

    /**
     * Batterie: Ruhespannung (Motor seit 3 min aus) unter 12,2 V = schwach, unter 11,9 V = fast leer;
     * Ladespannung (Motor läuft) unter 13,0 V = Lichtmaschine lädt vermutlich nicht.
     */
    fun battery(d: AppData, volts: Double, engineRunning: Boolean, nowMs: Long): Notice? {
        if (!d.notifyEnabled || nowMs - d.lastBatteryNoticeMs < DAY_MS) return null
        val v = volts.de(1)
        return when {
            engineRunning && volts < 13.0 && volts > 9.0 ->
                Notice("battery", "Batterie wird kaum geladen", "Nur $v V bei laufendem Motor (normal 13,5–14,7 V). Lichtmaschine oder Kabel prüfen lassen.")
            !engineRunning && volts < 11.9 && volts > 9.0 ->
                Notice("battery", "Batterie fast leer", "Nur $v V im Stand. Bald eine längere Fahrt machen oder laden – sonst springt das Auto evtl. nicht an.")
            !engineRunning && volts < 12.2 && volts > 9.0 ->
                Notice("battery", "Batterie schwach", "$v V im Stand (voll: 12,6 V). Kurzstrecken und Kälte entladen sie – mal länger fahren oder laden.")
            else -> null
        }
    }

    /** Rußfilter reinigt sich gerade: nicht abstellen. */
    fun dpfRegen(d: AppData, nowMs: Long): Notice? {
        if (!d.notifyEnabled || nowMs - d.lastDpfNoticeMs < PARK_GAP_MS * 3) return null
        return Notice("dpf", "Rußfilter reinigt sich gerade", "Wenn möglich noch 10–15 Minuten weiterfahren und nicht abstellen.")
    }

    /** Abgestellt, während die Reinigung lief. */
    fun dpfInterrupted(d: AppData, nowMs: Long): Notice? {
        if (!d.notifyEnabled) return null
        return Notice("dpf", "Rußfilter-Reinigung unterbrochen", "Bei der nächsten Fahrt möglichst 15–20 Minuten Landstraße oder Autobahn fahren, damit sie fertig wird.")
    }
}
