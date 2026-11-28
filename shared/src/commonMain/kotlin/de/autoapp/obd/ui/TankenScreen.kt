package de.autoapp.obd.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.de
import kotlin.math.floor

// Beispielwerte, solange kein Tankerkönig-Schlüssel hinterlegt ist.
private val FUEL_TYPES = listOf("Diesel", "E5", "E10")

private val EXAMPLE_PRICES: Map<String, List<Double>> = mapOf(
    "Diesel" to listOf(1.599, 1.619, 1.649, 1.689),
    "E5" to listOf(1.739, 1.759, 1.779, 1.799),
    "E10" to listOf(1.679, 1.699, 1.719, 1.739),
)

private val EXAMPLE_DISTANCES_KM = listOf(1.2, 2.4, 3.1, 4.8)

/** Preis auf volle Cent abgerundet, z. B. 1.599 -> "1,59". */
private fun cent(price: Double): String = (floor(price * 100) / 100).de(2)

/** Tankstellen-Liste mit Beispielpreisen, Ansicht „Tanken“. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun TankenScreen(data: AppData, store: AppStore, onOpenSettings: () -> Unit) {
    val c = colors()
    // Merkt sich die gewählte Kraftstoffart; ändert nur, welche Beispielpreise gezeigt werden.
    var selected by remember { mutableIntStateOf(0) }
    val fuel = FUEL_TYPES[selected]
    val prices = EXAMPLE_PRICES[fuel] ?: emptyList()
    // Nach Preis aufsteigend sortiert: Paare aus (Preis, Entfernung).
    val stations = prices.zip(EXAMPLE_DISTANCES_KM).sortedBy { it.first }

    ScreenColumn {
        ScreenHeader("Tanken", subtitle = data.profile.fuelType + " in der Nähe")

        // Hinweis zum Tankerkönig-Schlüssel (Live-Preise sind noch nicht angebunden).
        if (data.tankerkoenigKey.isBlank()) {
            AppCard {
                Label("Live-Preise")
                Text(
                    "Für echte Preise brauchst du einen kostenlosen Tankerkönig-API-Schlüssel. Die Registrierung ist gerade pausiert.",
                    color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                )
                PillButton("Schlüssel eintragen", onClick = onOpenSettings)
            }
        } else {
            AppCard {
                Text(
                    "Schlüssel gesetzt – Live-Abfrage kommt im nächsten Schritt.",
                    color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
        }

        SegmentedControl(FUEL_TYPES, selected, onSelect = { selected = it })

        // Beispielkarte: Straßen und Blöcke auf dem Canvas, Preismarker darüber.
        AppCard(padding = PaddingValues(0.dp), spacing = 0.dp) {
            Box(Modifier.fillMaxWidth().height(160.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    drawRect(c.mapBg)
                    // Häuserblöcke zuerst, damit die Straßen obenauf liegen.
                    drawRoundRect(c.mapBlock, Offset(w * 0.08f, h * 0.1f), Size(w * 0.2f, h * 0.3f), CornerRadius(10f))
                    drawRoundRect(c.mapBlock, Offset(w * 0.56f, h * 0.62f), Size(w * 0.24f, h * 0.24f), CornerRadius(10f))
                    drawRoundRect(c.mapBlock, Offset(w * 0.4f, h * 0.08f), Size(w * 0.12f, h * 0.2f), CornerRadius(10f))
                    // Nebenstraßen
                    drawLine(c.mapRoadMinor, Offset(0f, h * 0.2f), Offset(w, h * 0.28f), strokeWidth = 6f)
                    drawLine(c.mapRoadMinor, Offset(w * 0.8f, 0f), Offset(w * 0.7f, h), strokeWidth = 6f)
                    // Hauptstraßen
                    drawLine(c.mapRoad, Offset(0f, h * 0.6f), Offset(w, h * 0.45f), strokeWidth = 14f)
                    drawLine(c.mapRoad, Offset(w * 0.35f, 0f), Offset(w * 0.5f, h), strokeWidth = 14f)
                }
                // Preismarker als Overlay über der Karte, an verschiedenen Stellen.
                listOf(Triple(56, 44, 0), Triple(150, 96, 1), Triple(220, 30, 2)).forEach { (x, y, i) ->
                    prices.getOrNull(i)?.let { p ->
                        PriceMarker(cent(p), Modifier.offset(x.dp, y.dp))
                    }
                }
            }
            Text("Beispielkarte", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
        }

        // Liste der Beispiel-Tankstellen, sortiert nach Preis.
        AppCard {
            Label("Tankstellen · Beispielwerte")
            stations.forEachIndexed { i, (price, km) ->
                if (i > 0) CardDivider()
                ListRow(
                    title = "Beispiel-Tankstelle ${i + 1}",
                    subtitle = "Musterstraße ${i + 1} · ${km.de(1)} km · geöffnet",
                    trailingText = price.de(3) + " €",
                )
            }
        }

        Text(
            "Preise: Tankerkönig (CC BY 4.0) – sobald angebunden. Beispielwerte sind keine echten Preise.",
            color = c.muted, fontSize = 12.sp, lineHeight = 16.sp,
        )
    }
}

/** Kleiner Preis-Marker auf der Beispielkarte. */
@Composable
private fun PriceMarker(text: String, modifier: Modifier) {
    val c = colors()
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(c.accent)
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        Text(text, color = c.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
