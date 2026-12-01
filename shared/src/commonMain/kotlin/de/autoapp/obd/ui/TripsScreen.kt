package de.autoapp.obd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.Consumption
import de.autoapp.obd.data.Trip
import de.autoapp.obd.data.TripExport
import de.autoapp.obd.data.de
import de.autoapp.obd.data.hhmm
import de.autoapp.obd.data.today
import de.autoapp.obd.openWithSystem
import kotlinx.datetime.number
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/** Fahrtenbuch: jede Fahrt automatisch vom Losfahren bis zum Abstellen. */
@Composable
fun TripsScreen(data: AppData, store: AppStore, onBack: () -> Unit) {
    val c = colors()
    var message by remember { mutableStateOf<String?>(null) }
    ScreenColumn {
        ScreenHeader("Fahrtenbuch", "Jede Fahrt automatisch – Start, Ziel, km, Verbrauch", onBack = onBack)

        val now = today()
        val month = data.trips.filter { it.start.year == now.year && it.start.month.number == now.month.number }
        AppCard {
            Label("${Consumption.monthLabel(now.month.number)} ${now.year}")
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column { Label("Fahrten"); BigValue(month.size.toString(), null) }
                Column { Label("Strecke"); BigValue(month.sumOf { it.km ?: 0 }.de(), "km") }
                Column { Label("dienstlich"); BigValue(month.filter { it.business }.sumOf { it.km ?: 0 }.de(), "km") }
            }
            data.currentTrip?.let {
                Text("Gerade unterwegs seit ${it.start.hhmm()}" + (it.startAddress.takeIf { a -> a.isNotEmpty() }?.let { a -> " ab $a" } ?: ""),
                    color = c.ok, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            if (data.trips.isNotEmpty()) {
                PillButton("Als Tabelle exportieren (CSV)", primary = false, modifier = Modifier.fillMaxWidth(), onClick = {
                    val dir = store.dataDir
                    if (dir == null) { message = "Export geht auf diesem Gerät nicht"; return@PillButton }
                    val path = Path(dir, "Fahrtenbuch.csv")
                    runCatching { SystemFileSystem.sink(path).buffered().use { it.writeString("﻿" + TripExport.csv(data.trips)) } }
                        .onFailure { message = "Export fehlgeschlagen: ${it.message}" }
                        .onSuccess { if (!openWithSystem(path.toString())) message = "Gespeichert als Fahrtenbuch.csv im App-Ordner" }
                })
            }
            message?.let { Text(it, color = c.muted, fontSize = 12.sp) }
        }

        if (data.trips.isEmpty()) {
            AppCard {
                Text(
                    "Noch keine Fahrten. Mit verbundenem Adapter wird jede Fahrt automatisch eingetragen – " +
                        "vom Starten bis zum Abstellen, mit Adresse, Kilometern und Verbrauch.",
                    color = c.muted, fontSize = 14.sp, lineHeight = 20.sp,
                )
            }
        }

        data.trips.groupBy { it.start.date }.entries.take(60).forEach { (date, trips) ->
            Label(date.de())
            AppCard(spacing = 8.dp) {
                trips.forEachIndexed { i, t ->
                    if (i > 0) CardDivider()
                    TripRow(t, onToggle = { store.setTripBusiness(t.id, !t.business) }, onDelete = { store.removeTrip(t.id) })
                }
            }
        }

        Text(
            "Für das Finanzamt zählt ein Fahrtenbuch nur, wenn es zeitnah und vollständig geführt wird (Zweck/Kunde bei " +
                "Dienstfahrten). Die Liste hilft dabei, ersetzt aber keine Beratung.",
            color = c.muted, fontSize = 12.sp, lineHeight = 17.sp,
        )
    }
}

@Composable
private fun TripRow(t: Trip, onToggle: () -> Unit, onDelete: () -> Unit) {
    val c = colors()
    var confirm by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${t.start.hhmm()}–${t.end?.hhmm() ?: "…"}", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(t.km?.let { "$it km" } ?: "– km", color = c.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        val route = listOf(t.startAddress.ifEmpty { "Start" }, t.endAddress.ifEmpty { "Ziel" }).joinToString(" → ")
        Text(route, color = c.text, fontSize = 13.sp, lineHeight = 18.sp)
        val facts = listOfNotNull(
            t.litersPer100?.let { "${it.de(1)} l/100 km" } ?: t.liters?.let { "${it.de(1)} l" },
            t.maxKmh?.let { "max. $it km/h" },
            t.startKm?.let { "ab ${it.de()} km" },
        ).joinToString(" · ")
        if (facts.isNotEmpty()) Text(facts, color = c.muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                if (t.business) "● dienstlich" else "○ privat", color = if (t.business) c.accent else c.muted, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(role = Role.Button, onClick = onToggle),
            )
            Text(
                if (confirm) "wirklich löschen?" else "löschen", color = if (confirm) c.warn else c.muted, fontSize = 13.sp,
                modifier = Modifier.clickable(role = Role.Button) { if (confirm) onDelete() else confirm = true },
            )
        }
    }
}
