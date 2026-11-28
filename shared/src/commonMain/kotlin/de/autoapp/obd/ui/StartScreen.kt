package de.autoapp.obd.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.ConnState
import de.autoapp.obd.ObdUiState
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.Consumption
import de.autoapp.obd.data.Parking
import de.autoapp.obd.data.de
import de.autoapp.obd.data.now
import de.autoapp.obd.data.today
import de.autoapp.obd.resources.Res
import de.autoapp.obd.resources.golf
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.daysUntil
import org.jetbrains.compose.resources.painterResource

private fun two(n: Int) = n.toString().padStart(2, '0')

private fun LocalDateTime.hhmm() = "${two(hour)}:${two(minute)}"

@Composable
fun StartScreen(
    data: AppData,
    store: AppStore,
    obd: ObdUiState,
    onOpenVerbrauch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAdapter: () -> Unit,
) {
    val c = colors()
    ScreenColumn {
        // 1. Kopfzeile
        ScreenHeader(
            title = data.profile.name,
            subtitle = data.profile.model + if (data.isSample) " · Beispielwerte" else "",
            trailing = { IconCircleButton(AppIcons.Settings, "Einstellungen", onOpenSettings) },
        )

        // 2. Fotokarte
        val photoShape = RoundedCornerShape(24.dp)
        val gradient = if (c.isDark) {
            Brush.radialGradient(listOf(Color(0xFF243445), Color(0xFF111922), Color(0xFF0D131A)))
        } else {
            Brush.radialGradient(listOf(c.card, c.bg))
        }
        Box(
            Modifier.fillMaxWidth().height(196.dp)
                .clip(photoShape)
                .background(gradient)
                .border(1.dp, c.border, photoShape),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Image(
                painter = painterResource(Res.drawable.golf),
                contentDescription = "Weißer Golf 7",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
                alignment = Alignment.BottomCenter,
            )
        }

        // 3. Kilometerstand und Reichweite
        val range = Consumption.rangeKm(data)
        AppCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.weight(1f).heightIn(min = 44.dp)
                        .then(if (data.odometerKm == null) Modifier.clickable(role = Role.Button, onClick = onOpenSettings) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Label("Kilometerstand")
                    BigValue(data.odometerKm?.de() ?: "–", "km")
                }
                Column(
                    Modifier.weight(1f).heightIn(min = 44.dp)
                        .then(if (range == null) Modifier.clickable(role = Role.Button, onClick = onOpenSettings) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Label("Restreichweite ca.")
                    BigValue(range?.de() ?: "–", "km", color = c.accent)
                }
            }
            val fuel = data.fuelLiters
            val tank = data.profile.tankCapacityL
            ProgressBar(if (fuel != null && tank > 0) (fuel / tank).toFloat() else 0f)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (fuel != null) "${data.profile.fuelType} · ca. ${fuel.de(0)} von ${tank.de(0)} l"
                    else "${data.profile.fuelType} · Tankinhalt unbekannt",
                    color = c.muted, fontSize = 12.sp, modifier = Modifier.weight(1f),
                )
                val upd = data.fuelUpdated
                if (upd != null) Text("Stand ${upd.hhmm()}", color = c.muted, fontSize = 12.sp)
            }
            CardDivider()
            val avg = Consumption.average(data.refuels)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClick = onOpenVerbrauch),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = buildAnnotatedString {
                        append("Ø Verbrauch ")
                        withStyle(SpanStyle(color = c.accent, fontWeight = FontWeight.Bold)) {
                            append(if (avg != null) "${avg.de(1)} l/100 km" else "–")
                        }
                    },
                    color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f),
                )
                Text("Details ›", color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // 4. Status-Chips
        val connected = obd.conn == ConnState.CONNECTED
        val dtcs = obd.dtcs
        val (errText, errDot) = when {
            connected && dtcs != null && dtcs.isEmpty() -> "Keine Fehler" to c.ok
            connected && dtcs != null -> "${dtcs.size} Fehler" to c.warn
            else -> "Fehler: unbekannt" to c.muted
        }
        val volts = obd.batteryVolts
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusChip(errText, errDot, Modifier.weight(1f), onClick = onOpenAdapter)
            if (volts != null) {
                StatusChip("Batterie ${volts.de(1)} V", if (volts >= 12.2) c.ok else c.warn, Modifier.weight(1f), onClick = onOpenAdapter)
            } else {
                StatusChip("Batterie: unbekannt", c.muted, Modifier.weight(1f), onClick = onOpenAdapter)
            }
        }

        // 5. Nächste Erinnerung
        val next = data.reminders.minByOrNull { it.due }
        if (next != null) {
            val days = today().daysUntil(next.due)
            AppCard {
                ListRow(
                    title = "Nächste Erinnerung: ${next.title}",
                    subtitle = next.due.de(),
                    trailingText = if (days <= 0) "fällig" else if (days == 1) "in 1 Tag" else "in $days Tagen",
                    trailingColor = if (days <= 0) c.warn else c.accent,
                )
            }
        }

        // 6. Parkplatz
        val parking = data.parking
        val uriHandler = LocalUriHandler.current
        AppCard(padding = PaddingValues(0.dp), spacing = 0.dp) {
            val mapBg = c.mapBg
            val road = c.mapRoad
            val minor = c.mapRoadMinor
            val block = c.mapBlock
            Box(Modifier.fillMaxWidth().height(128.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(mapBg)
                    val w = size.width
                    val h = size.height
                    // Blöcke
                    drawRoundRect(block, Offset(w * 0.06f, h * 0.12f), Size(w * 0.24f, h * 0.30f), CornerRadius(8.dp.toPx()))
                    drawRoundRect(block, Offset(w * 0.68f, h * 0.60f), Size(w * 0.26f, h * 0.28f), CornerRadius(8.dp.toPx()))
                    // Nebenstraßen
                    val thin = 5.dp.toPx()
                    drawLine(minor, Offset(w * 0.36f, 0f), Offset(w * 0.36f, h), thin, StrokeCap.Round)
                    drawLine(minor, Offset(w * 0.78f, 0f), Offset(w * 0.78f, h * 0.5f), thin, StrokeCap.Round)
                    drawLine(minor, Offset(0f, h * 0.18f), Offset(w * 0.36f, h * 0.18f), thin, StrokeCap.Round)
                    // Hauptstraßen
                    val thick = 10.dp.toPx()
                    drawLine(road, Offset(0f, h * 0.55f), Offset(w, h * 0.45f), thick, StrokeCap.Round)
                    drawLine(road, Offset(w * 0.55f, 0f), Offset(w * 0.5f, h), thick, StrokeCap.Round)
                }
                Box(Modifier.size(50.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
                        Text("P", color = c.onAccent, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (parking != null) {
                            Text("Hier geparkt", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            val t = parking.time
                            val line = if (t.date == today()) "Heute, ${t.hhmm()} Uhr" else "${t.date.de()}, ${t.hhmm()} Uhr"
                            Text(line, color = c.muted, fontSize = 12.sp)
                        } else {
                            Text("Kein Parkplatz gespeichert", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("GPS kommt im nächsten Schritt", color = c.muted, fontSize = 12.sp)
                        }
                    }
                    if (parking != null) {
                        val hasCoords = parking.lat != null && parking.lon != null
                        PillButton(
                            text = "Zum Auto",
                            enabled = hasCoords,
                            onClick = {
                                if (hasCoords) uriHandler.openUri("https://maps.apple.com/?daddr=${parking.lat},${parking.lon}")
                            },
                        )
                    } else {
                        PillButton("Hier geparkt", onClick = { store.setParking(Parking(now(), note = "ohne GPS")) })
                    }
                }
                if (parking != null) {
                    PillButton(
                        text = "Neu setzen",
                        primary = false,
                        onClick = { store.setParking(Parking(now(), note = "ohne GPS")) },
                    )
                }
            }
        }

        // 7. Hinweis auf Beispielwerte
        if (data.isSample) SampleHint()
    }
}
