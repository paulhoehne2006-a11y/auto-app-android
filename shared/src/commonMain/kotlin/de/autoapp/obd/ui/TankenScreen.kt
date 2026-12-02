package de.autoapp.obd.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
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
fun TankenScreen(data: AppData, locate: suspend () -> LocationResult, onSaveKey: (String) -> Unit = {}) {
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
            Load.Busy -> {
                // Platzhalter mit Schimmer, bis die Preise da sind
                AppCard {
                    ShimmerBox(Modifier.width(140.dp).height(12.dp))
                    ShimmerBox(Modifier.width(190.dp).height(40.dp))
                    ShimmerBox(Modifier.width(220.dp).height(12.dp))
                }
                AppCard(spacing = 16.dp) {
                    repeat(5) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ShimmerBox(Modifier.size(34.dp), RoundedCornerShape(12.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ShimmerBox(Modifier.fillMaxWidth(0.6f).height(12.dp))
                                ShimmerBox(Modifier.fillMaxWidth(0.4f).height(10.dp))
                            }
                            ShimmerBox(Modifier.width(56.dp).height(16.dp))
                        }
                    }
                }
                LoadingRow("Suche Tankstellen …", c.muted)
            }
            is Load.Failed -> EmptyState(
                icon = AppIcons.Fuel,
                title = "Gerade keine Preise",
                text = s.message,
                action = "Nochmal versuchen",
                onAction = { reload++ },
            )
            is Load.Done -> {
                val withPrice = s.stations.any { it.price != null }
                val sorted = if (withPrice) s.stations.sortedWith(compareBy({ it.price == null }, { it.price }, { it.distKm })) else s.stations
                if (s.nearParking) Text("Ohne aktuellen Standort – gezeigt wird die Umgebung des Parkplatzes.", color = c.muted, fontSize = 12.sp)
                if (!withPrice) PriceKeyCard(onOpen = { uri.openUri("https://onboarding.tankerkoenig.de/") }) { key ->
                    onSaveKey(key)
                    reload++
                }
                sorted.firstOrNull { it.price != null }?.let { best ->
                    AppCard(
                        Modifier.border(0.75.dp, c.accent.copy(alpha = 0.28f), CardShape),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label("Am günstigsten in 5 km", Modifier.weight(1f))
                            IconBadge(AppIcons.Fuel, size = 34.dp)
                        }
                        BigValue(best.price!!.de(3), "€/l", size = 38)
                        Text("${best.name} · ${best.distKm.de(1)} km", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
                AppCard(spacing = 6.dp) {
                    CardTitle(if (withPrice) "Nach Preis sortiert" else "Nach Entfernung sortiert")
                    sorted.take(20).forEachIndexed { i, st ->
                        if (i > 0) CardDivider()
                        StationRow(st, rank = i + 1, cheapest = withPrice && i == 0) {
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
private fun StationRow(s: FuelStation, rank: Int, cheapest: Boolean, onClick: () -> Unit) {
    val c = colors()
    val press = rememberPress(0.97f)
    Row(
        Modifier.fillMaxWidth().then(press.scaleModifier).then(press.clickModifier(onClick = onClick)).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(12.dp))
                .background(if (cheapest) c.accentSoft else c.cardHigh),
            contentAlignment = Alignment.Center,
        ) {
            Text("$rank", color = if (cheapest) c.accent else c.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(s.name, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            val sub = listOfNotNull(s.address.takeIf { it.isNotEmpty() }, "${s.distKm.de(1)} km", if (s.open == false) "geschlossen" else null)
            Text(sub.joinToString(" · "), color = if (s.open == false) c.warn else c.muted, fontSize = 12.sp)
        }
        Text(
            s.price?.let { "${it.de(3)} €" } ?: "", color = if (cheapest) c.accent else c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = TABULAR),
        )
    }
}

/** Ohne Schlüssel gibt es nur Tankstellen aus OpenStreetMap. Mit einem kostenlosen Tankerkönig-Schlüssel kommen Live-Preise dazu. */
@Composable
private fun PriceKeyCard(onOpen: () -> Unit, onSave: (String) -> Unit) {
    val c = colors()
    var key by remember { mutableStateOf("") }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AppIcons.Euro, size = 34.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                CardTitle("Live-Preise freischalten")
                Text("Einmal kostenlos einen Tankerkönig-Schlüssel holen (1 Minute) und hier einfügen.", color = c.muted, fontSize = 13.sp)
            }
        }
        AppTextField(key, { key = it.trim() }, "API-Schlüssel", placeholder = "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Schlüssel holen", onClick = onOpen, primary = false)
            PillButton("Speichern", onClick = { onSave(key) }, enabled = key.length >= 30)
        }
    }
}
