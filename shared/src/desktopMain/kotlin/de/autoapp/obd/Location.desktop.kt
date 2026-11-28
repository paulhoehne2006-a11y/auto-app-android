package de.autoapp.obd

import androidx.compose.runtime.Composable

@Composable
actual fun rememberLocationProvider(): LocationProvider = object : LocationProvider {
    override suspend fun current(): LocationResult =
        LocationResult.Unavailable("Am Computer gibt es kein GPS – Standort bitte am Handy speichern.")
}
