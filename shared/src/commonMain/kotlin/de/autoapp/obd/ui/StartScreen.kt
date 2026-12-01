package de.autoapp.obd.ui

import kotlin.math.roundToInt
import kotlinx.datetime.toLocalDateTime
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.autoapp.obd.LocationResult
import de.autoapp.obd.rememberLocationProvider
import de.autoapp.obd.update.PlatformKind
import de.autoapp.obd.update.platformKind
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.daysUntil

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
    onOpenDyno: () -> Unit = {},
    onOpenTrips: () -> Unit = {},
    onOpenCosts: () -> Unit = {},
    onOpenService: () -> Unit = {},
    backgroundLocationOk: Boolean = true,
) {
    val c = colors()
    ScreenColumn {
        // 1.+2. Bühne der Startseite: Begrüßung, Name, Live-Status und das Auto auf einer leuchtenden Fläche.
        // So hebt sich „Zuhause“ klar von den anderen Seiten ab (die haben nur eine schlichte Kopfzeile).
        val live = obd.conn == ConnState.CONNECTED
        val stageShape = RoundedCornerShape(28.dp)
        Column(
            Modifier.fillMaxWidth()
                .clip(stageShape)
                .background(Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.26f), c.accent.copy(alpha = 0.08f), c.card)))
                .border(1.dp, c.accent.copy(alpha = 0.35f), stageShape)
                .padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(greeting().uppercase(), color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Text(data.profile.name, color = c.text, fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                    Text(data.profile.model + if (data.isSample) " · Beispielwerte" else "", color = c.muted, fontSize = 15.sp, lineHeight = 20.sp)
                }
                IconCircleButton(AppIcons.Settings, "Einstellungen", onOpenSettings)
            }
            // Live-Status direkt sichtbar: verbunden (grün, pulsiert) oder letzter Stand
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                val dotAlpha by breathing(if (live) 0.35f else 1f, 1f, if (live) 900 else 3200)
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background((if (live) c.ok else c.muted).copy(alpha = dotAlpha)))
                Text(
                    when {
                        live && obd.ecuOnline && oilCold(obd, data) != null -> "  Zündung an · Öl noch kalt (${oilCold(obd, data)} °C) – schonend fahren"
                        live && obd.ecuOnline -> "  Live verbunden · Zündung an"
                        live -> "  Adapter verbunden"
                        data.vehicle != null -> "  Zuletzt gesehen ${ageText(data.vehicle.time)}"
                        else -> "  Noch nicht verbunden"
                    },
                    color = if (live) c.text else c.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
            }

            // Das Auto frei auf der Bühne, darunter ein Leuchten
            Box(
                Modifier.fillMaxWidth().height(220.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                // Leuchten unter dem Auto: ruhig, atmet stärker, solange der Adapter verbunden ist
                val glow by breathing(if (live) 0.28f else 0.14f, if (live) 0.65f else 0.24f, if (live) 1600 else 3200)
                val glowColor = c.glow
                Box(Modifier.matchParentSize().drawBehind {
                    val w = size.width
                    val h = size.height
                    drawOval(
                        Brush.radialGradient(listOf(glowColor.copy(alpha = glow), Color.Transparent), center = Offset(w / 2, h * 0.86f), radius = w * 0.46f),
                        topLeft = Offset(w * 0.04f, h * 0.62f), size = Size(w * 0.92f, h * 0.44f),
                    )
                })
                // Das Auto fährt beim Öffnen herein
                val drive = remember { Animatable(0f) }
                LaunchedEffect(Unit) { drive.animateTo(1f, tween(1200, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) }
                HeroPicture(
                    data, store,
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            translationX = (1f - drive.value) * -size.width * 0.75f
                            alpha = (drive.value * 1.8f).coerceAtMost(1f)
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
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
                    BigValue(animatedCount(data.odometerKm)?.de() ?: "–", "km")
                }
                Column(
                    Modifier.weight(1f).heightIn(min = 44.dp)
                        .then(if (range == null) Modifier.clickable(role = Role.Button, onClick = onOpenSettings) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Label("Restreichweite ca.")
                    BigValue(animatedCount(range)?.de() ?: "–", "km", color = c.accent)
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
            val avg = Consumption.shownAverage(data)
            val fromDash = Consumption.dashAverage(data) != null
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
                        if (fromDash) append("  laut Tacho")
                        if (avg == null) append("  (Reichweite mit ${Consumption.rangeAverage(data).de(1)} geschätzt)")
                    },
                    color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f),
                )
                Text("Details ›", color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Parkplatz – gleich unter Tank und Reichweite
        ParkingCard(parking = data.parking, store = store)
        if (!backgroundLocationOk && obd.remembered != null) {
            Text(
                "Damit der Parkplatz auch mit dem Handy in der Tasche gespeichert wird: iPhone-Einstellungen → Auto App → " +
                    "Standort → „Immer“.",
                color = c.warn, fontSize = 12.sp, lineHeight = 17.sp,
            )
        }


        // Erste Schritte: noch nie ein Adapter verbunden
        if (obd.remembered == null && data.vehicle == null && !live) {
            AppCard(onClick = onOpenAdapter) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("OBD2-Adapter verbinden", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Adapter in die Buchse unter dem Lenkrad stecken, Zündung an, hier antippen. " +
                                "Danach liest die App Tank, Kilometer und Fehler von selbst.",
                            color = c.muted, fontSize = 12.sp, lineHeight = 16.sp,
                        )
                    }
                    Text("›", color = c.accent, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 4. Status-Chips: live vom Adapter, sonst der zuletzt gelesene Stand
        val connected = obd.conn == ConnState.CONNECTED
        val saved = data.vehicle
        val dtcs = obd.dtcs.takeIf { connected } ?: saved?.dtcs
        val (errText, errDot) = when {
            dtcs != null && dtcs.isEmpty() -> "Keine Fehler" to c.ok
            dtcs != null -> "${dtcs.size} Fehler" to c.warn
            else -> "Fehler: unbekannt" to c.muted
        }
        val volts = obd.batteryVolts.takeIf { connected } ?: saved?.batteryVolts
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusChip(errText, errDot, Modifier.weight(1f), onClick = onOpenService, pulse = connected && obd.ecuOnline)
            if (volts != null) {
                StatusChip("Batterie ${volts.de(1)} V", if (volts >= 12.2) c.ok else c.warn, Modifier.weight(1f), onClick = onOpenAdapter, pulse = connected)
            } else {
                StatusChip("Batterie: unbekannt", c.muted, Modifier.weight(1f), onClick = onOpenAdapter)
            }
        }
        val adapterLine = listOfNotNull(
            when (obd.conn) {
                ConnState.CONNECTING -> "Verbinde mit dem Adapter …"
                ConnState.WAITING -> "Wartet auf den Adapter im Auto"
                else -> null
            },
        ).joinToString(" · ")
        if (obd.conn == ConnState.CONNECTING) LoadingRow(adapterLine, c.muted)
        else if (adapterLine.isNotEmpty()) Text(adapterLine, color = c.muted, fontSize = 12.sp)

        // Rußfilter (VW-Diesel): Reinigung läuft / Beladung
        val v = data.vehicle
        if (v != null && (v.dpfSootG != null || v.dpfKmSinceRegen != null)) {
            AppCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Rußfilter", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (v.dpfRegenActive == true && live) "Reinigt sich gerade – bitte weiterfahren, nicht abstellen"
                            else listOfNotNull(
                                v.dpfSootG?.let { "Ruß ca. ${it.de(1)} g" },
                                v.dpfKmSinceRegen?.let { "letzte Reinigung vor ${it.roundToInt().de()} km" },
                            ).joinToString(" · "),
                            color = if (v.dpfRegenActive == true && live) c.warn else c.muted, fontSize = 12.sp,
                        )
                    }
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(if (v.dpfRegenActive == true && live) c.warn else c.ok))
                }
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

        // Fahrtenbuch und Kosten
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val lastTrip = data.trips.firstOrNull()
            AppCard(Modifier.weight(1f), onClick = onOpenTrips, spacing = 2.dp) {
                Text("Fahrtenbuch", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        data.currentTrip != null -> "unterwegs seit ${data.currentTrip.start.hhmm()}"
                        lastTrip != null -> "zuletzt ${lastTrip.km ?: "–"} km" + (lastTrip.litersPer100?.let { " · ${it.de(1)} l" } ?: "")
                        else -> "automatisch ab der nächsten Fahrt"
                    },
                    color = c.muted, fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
            val thisYear = de.autoapp.obd.data.Costs.year(data, today().year)
            AppCard(Modifier.weight(1f), onClick = onOpenCosts, spacing = 2.dp) {
                Text("Kosten", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (thisYear.total > 0) "${thisYear.total.de(0)} € dieses Jahr" + (thisYear.perKm?.let { " · ${it.de(2)} €/km" } ?: "")
                    else "Übersicht nach Monat und Jahr",
                    color = c.muted, fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
        }

        // Leistungsmessung (Prüfstand)
        val lastRun = data.dynoRuns.firstOrNull()
        AppCard(onClick = onOpenDyno) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Leistung messen", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        lastRun?.let { "Zuletzt ${it.peakPs.roundToInt()} PS · ${it.peakNm.roundToInt()} Nm" } ?: "PS und Drehmoment wie auf dem Prüfstand",
                        color = c.muted, fontSize = 12.sp,
                    )
                }
                Text("›", color = c.accent, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Warnung, bevor die 7-Tage-Signatur von Xcode abläuft (danach startet die App nicht mehr)
        SignatureWarning()

        // 7. Hinweis auf Beispielwerte
        if (data.isSample) SampleHint()
    }
}

/** Öltemperatur unter 60 °C bei laufendem Motor (VW), sonst null. */
private fun oilCold(obd: ObdUiState, data: AppData): Int? {
    val oil = obd.live.firstOrNull { it.pid == de.autoapp.obd.VwExtras.OIL }?.value ?: data.vehicle?.oilC ?: return null
    return oil.roundToInt().takeIf { it < 60 }
}

/** Begrüßung nach Tageszeit – nur auf der Startseite. */
private fun greeting(): String = when (now().hour) {
    in 5..10 -> "Guten Morgen"
    in 11..17 -> "Guten Tag"
    in 18..22 -> "Guten Abend"
    else -> "Gute Nacht"
}

private fun ageText(t: LocalDateTime): String {
    val tz = TimeZone.currentSystemDefault()
    val min = (now().toInstant(tz).toEpochMilliseconds() - t.toInstant(tz).toEpochMilliseconds()) / 60_000
    return when {
        min < 1 -> "gerade eben"
        min < 60 -> "vor $min Min."
        min < 24 * 60 -> "vor ${min / 60} Std."
        else -> "vor ${min / (24 * 60)} Tg."
    }
}

@Composable
private fun ParkingCard(parking: Parking?, store: AppStore) {
    val c = colors()
    val uriHandler = LocalUriHandler.current
    val locationProvider = rememberLocationProvider()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var fullscreen by remember { mutableStateOf(false) }
    val lat = parking?.lat
    val lon = parking?.lon
    val hasCoords = lat != null && lon != null

    AppCard(padding = PaddingValues(0.dp), spacing = 0.dp) {
        if (hasCoords) {
            Box(Modifier.fillMaxWidth().height(160.dp)) {
                ParkingMap(lat = lat!!, lon = lon!!, modifier = Modifier.matchParentSize())
                // Tippen öffnet die Karte im Vollbild (die Vorschau selbst lässt sich nicht verschieben)
                Box(Modifier.matchParentSize().clickable(role = Role.Button) { fullscreen = true })
            }
        } else {
            Box(Modifier.fillMaxWidth().height(80.dp).background(c.mapBg), contentAlignment = Alignment.Center) {
                Text(
                    if (parking == null) "Noch kein Parkplatz gespeichert" else "Für diesen Parkplatz gibt es keine Position",
                    color = c.muted, fontSize = 12.sp,
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (parking != null) {
                    val t = parking.time
                    val day = if (t.date == today()) "Heute" else t.date.de()
                    Text("Hier geparkt · ${ageText(t)}", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("$day, ${t.hhmm()} Uhr", color = c.muted, fontSize = 12.sp)
                    if (parking.note.isNotBlank() && parking.note != "ohne GPS") {
                        Text(parking.note, color = c.muted, fontSize = 12.sp)
                    }
                    // Abgleich: Stand beim Abstellen
                    val snap = listOfNotNull(
                        parking.odometerKm?.let { "${it.de()} km" },
                        parking.fuelLiters?.let { "Tank ca. ${it.de(0)} l" },
                        parking.rangeKm?.let { "Reichweite ca. ${it.de()} km" },
                    )
                    if (snap.isNotEmpty()) Text("Beim Abstellen: " + snap.joinToString(" · "), color = c.text, fontSize = 13.sp)
                } else {
                    Text("Kein Parkplatz gespeichert", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Die App speichert den Standort, wenn du den Adapter trennst.", color = c.muted, fontSize = 12.sp)
                }
                if (busy) LoadingRow("Standort wird ermittelt …")
                message?.let { Text(it, color = c.warn, fontSize = 12.sp) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(
                    text = "Auto hier geparkt",
                    icon = AppIcons.Pin,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        busy = true
                        message = null
                        scope.launch {
                            when (val r = locationProvider.current()) {
                                is LocationResult.Ok -> store.setParking(Parking(now(), r.lat, r.lon, note = "Manuell gespeichert"))
                                LocationResult.Denied -> message = "Standort nicht freigegeben – in den Einstellungen erlauben"
                                is LocationResult.Unavailable -> message = r.message
                            }
                            busy = false
                        }
                    },
                )
                if (hasCoords) {
                    PillButton(
                        text = "Route",
                        icon = AppIcons.External,
                        primary = false,
                        onClick = {
                            val url = if (platformKind == PlatformKind.IOS) "https://maps.apple.com/?daddr=$lat,$lon"
                            else "https://www.google.com/maps/dir/?api=1&destination=$lat,$lon"
                            uriHandler.openUri(url)
                        },
                    )
                }
            }
        }
    }

    if (fullscreen && hasCoords) {
        Dialog(onDismissRequest = { fullscreen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(c.bg)) {
                ParkingMap(lat = lat!!, lon = lon!!, modifier = Modifier.fillMaxSize(), interactive = true)
                Box(
                    Modifier.align(Alignment.TopStart).padding(12.dp).size(40.dp).clip(CircleShape)
                        .background(c.card).border(1.dp, c.border, CircleShape)
                        .clickable(role = Role.Button) { fullscreen = false },
                    contentAlignment = Alignment.Center,
                ) { Icon(AppIcons.Close, contentDescription = "Schließen", tint = c.text, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

@Composable
private fun SignatureWarning() {
    val c = colors()
    val expiry = remember { de.autoapp.obd.update.appSignatureExpiresAt() } ?: return
    val hours = de.autoapp.obd.update.hoursUntil(expiry)
    if (hours >= 72) return
    val local = expiry.toLocalDateTime(TimeZone.currentSystemDefault())
    AppCard {
        ListRow(
            title = if (hours <= 0) "Installation abgelaufen" else "App läuft am ${local.date.de()} um ${local.hhmm()} ab",
            subtitle = "Apple erlaubt ohne bezahltes Entwicklerkonto nur 7 Tage. Danach startet die App nicht mehr. " +
                "Vorher neu installieren: iPhone an den Mac, im Projekt scripts/iphone-install.sh ausführen oder in Xcode ▶ drücken.",
            trailingText = if (hours <= 0) "jetzt" else if (hours < 24) "< 1 Tag" else "${hours / 24} Tg.",
            trailingColor = c.warn,
        )
    }
}
