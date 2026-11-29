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
}

@Composable
expect fun rememberLocationProvider(): LocationProvider
