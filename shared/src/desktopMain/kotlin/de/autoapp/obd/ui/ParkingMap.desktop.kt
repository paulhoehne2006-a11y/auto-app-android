package de.autoapp.obd.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun ParkingMap(lat: Double, lon: Double, modifier: Modifier, interactive: Boolean) =
    OsmMap(lat = lat, lon = lon, modifier = modifier, zoom = if (interactive) 17 else 16, interactive = interactive)
