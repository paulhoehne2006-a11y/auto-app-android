package de.autoapp.obd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.LocationResult
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.FuelPrices
import de.autoapp.obd.data.FuelStation
import de.autoapp.obd.data.de
import de.autoapp.obd.update.PlatformKind
import de.autoapp.obd.update.platformKind

private val FUEL_TYPES = listOf("Diesel", "Super E5", "Super E10")

private sealed interface Load {
    data object Busy : Load
    data class Done(val stations: List<FuelStation>, val nearParking: Boolean) : Load
    data class Failed(val message: String) : Load
}

/** Tankstellen in der Nähe – mit Preisen, wenn verfügbar. Nichts einzurichten. */
@Composable
fun TankenScreen(data: AppData, locate: suspend () -> LocationResult) {
    val c = colors()
    val uri = LocalUriHandler.current
    var type by remember { mutableIntStateOf(FUEL_TYPES.indexOfFirst { data.profile.fuelType.contains(it.removePrefix("Super "), true) }.coerceAtLeast(0)) }
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<Load>(Load.Busy) }

    LaunchedEffect(type, reload) {
        state = Load.Busy
        val here = locate() as? LocationResult.Ok
        val lat = here?.lat ?: data.parking?.lat
        val lon = here?.lon ?: data.parking?.lon
        state = if (lat == null || lon == null) {
            Load.Failed("Standort nicht verfügbar. Bitte Ortung für die App erlauben.")
        } else {
            val list = FuelPrices.around(lat, lon, FUEL_TYPES[type], data.tankerkoenigKey)
            if (list.isEmpty()) Load.Failed("Keine Tankstellen gefunden – Internet an?") else Load.Done(list, here == null)
        }
    }

    ScreenColumn {
        ScreenHeader("Tanken", subtitle = "Tankstellen in deiner Nähe")
        SegmentedControl(FUEL_TYPES, type, onSelect = { type = it })

        when (val s = state) {
            Load.Busy -> AppCard { LoadingRow("Suche Tankstellen …") }
            is Load.Failed -> AppCard {
                Text(s.message, color = c.muted, fontSize = 14.sp, lineHeight = 20.sp)
                PillButton("Nochmal versuchen", onClick = { reload++ }, primary = false)
            }
            is Load.Done -> {
                val withPrice = s.stations.any { it.price != null }
                val sorted = if (withPrice) s.stations.sortedWith(compareBy({ it.price == null }, { it.price }, { it.distKm })) else s.stations
                if (s.nearParking) Text("Ohne aktuellen Standort – gezeigt wird die Umgebung des Parkplatzes.", color = c.muted, fontSize = 12.sp)
                sorted.firstOrNull { it.price != null }?.let { best ->
                    AppCard {
                        Label("Am günstigsten in 5 km")
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            BigValue(best.price!!.de(3), "€/l", color = c.accent)
                        }
                        Text("${best.name} · ${best.distKm.de(1)} km", color = c.text, fontSize = 14.sp)
                    }
                }
                AppCard(spacing = 8.dp) {
                    Label(if (withPrice) "Nach Preis sortiert" else "Nach Entfernung sortiert")
                    sorted.take(20).forEachIndexed { i, st ->
                        if (i > 0) CardDivider()
                        StationRow(st) {
                            val url = if (platformKind == PlatformKind.IOS) "https://maps.apple.com/?daddr=${st.lat},${st.lon}"
                            else "https://www.google.com/maps/dir/?api=1&destination=${st.lat},${st.lon}"
                            uri.openUri(url)
                        }
                    }
                }
                Text(
                    if (withPrice) "Preise: Tankerkönig / Markttransparenzstelle für Kraftstoffe (CC BY 4.0). Antippen = Route."
                    else "Preise gerade nicht verfügbar – Tankstellen aus OpenStreetMap (© OpenStreetMap-Mitwirkende). Antippen = Route.",
                    color = c.muted, fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun StationRow(s: FuelStation, onClick: () -> Unit) {
    val c = colors()
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(s.name, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            val sub = listOfNotNull(s.address.takeIf { it.isNotEmpty() }, "${s.distKm.de(1)} km", if (s.open == false) "geschlossen" else null)
            Text(sub.joinToString(" · "), color = if (s.open == false) c.warn else c.muted, fontSize = 12.sp)
        }
        Text(s.price?.let { "${it.de(3)} €" } ?: "", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}
