package de.autoapp.obd.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Karte mit dem Parkplatz. iPhone: Apple Karten (MapKit), sonst OpenStreetMap.
 * [interactive] = verschieben und zoomen (Vollbild); sonst nur Vorschau, Tippen geht an die Karte darüber.
 */
@Composable
expect fun ParkingMap(lat: Double, lon: Double, modifier: Modifier = Modifier, interactive: Boolean = false)
