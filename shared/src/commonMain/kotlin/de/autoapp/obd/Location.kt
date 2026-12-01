package de.autoapp.obd

import androidx.compose.runtime.Composable

/** Ergebnis einer Standortabfrage. */
sealed interface LocationResult {
    data class Ok(val lat: Double, val lon: Double, val accuracyM: Double?) : LocationResult
    /** Der Nutzer hat den Standort nicht freigegeben. */
    data object Denied : LocationResult
    data class Unavailable(val message: String) : LocationResult
}

interface LocationProvider {
    /** Holt die aktuelle Position des Handys (fragt bei Bedarf nach der Erlaubnis). */
    suspend fun current(): LocationResult

    /** Um den Standort auch im Hintergrund bitten (Parkplatz beim Aussteigen). Nicht überall nötig. */
    fun requestBackgroundAccess() {}

    /**
     * [Tracking.DRIVING]: laufend orten, solange das Auto an ist – die letzte Position ist dann genau der Parkplatz,
     * und iOS lässt die App im Hintergrund weiterlaufen (Abstellen wird sofort erkannt).
     * [Tracking.STANDBY]: Adapter verbunden, Motor aus – grobe Ortung läuft weiter, damit die App wach bleibt
     * und ein Neustart (Tankstelle, Einkauf) sofort erkannt wird.
     * [Tracking.WAITING]: nur grobe Ortswechsel; weckt die App, wenn man losfährt. Sparsam.
     */
    fun setTracking(mode: Tracking) {}

    /** „Immer erlauben“ ist gesetzt (nötig für den Parkplatz mit dem Handy in der Tasche). */
    val backgroundAllowed: Boolean get() = true

    /** Adresse zu einer Position (Straße, Ort), null wenn unbekannt. */
    suspend fun address(lat: Double, lon: Double): String? = null

    /** Letzte Position aus der laufenden Ortung (mit Zeitpunkt in ms seit 1970). */
    val lastFix: TimedFix? get() = null
}

enum class Tracking { OFF, WAITING, STANDBY, DRIVING }

data class TimedFix(val lat: Double, val lon: Double, val accuracyM: Double?, val timeMs: Long)

@Composable
expect fun rememberLocationProvider(): LocationProvider
