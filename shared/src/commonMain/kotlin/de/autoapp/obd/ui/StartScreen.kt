package de.autoapp.obd.ui

import kotlinx.datetime.toLocalDateTime
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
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
            // Leuchten unter dem Auto, solange der Adapter verbunden ist
            if (obd.conn == ConnState.CONNECTED) {
                val glow by breathing(0.16f, 0.5f)
                val accent = c.accent
                Box(Modifier.matchParentSize().drawBehind {
                    val w = size.width
                    val h = size.height
                    drawOval(
                        Brush.radialGradient(listOf(accent.copy(alpha = glow), Color.Transparent), center = Offset(w / 2, h * 0.84f), radius = w * 0.42f),
                        topLeft = Offset(w * 0.08f, h * 0.64f), size = Size(w * 0.84f, h * 0.38f),
                    )
                })
            }
            // Das Auto fährt beim Öffnen herein
            val drive = remember { Animatable(0f) }
            LaunchedEffect(Unit) { drive.animateTo(1f, tween(1200, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) }
            Image(
                painter = painterResource(Res.drawable.golf),
                contentDescription = "Weißer Golf 7",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer {
                        translationX = (1f - drive.value) * -size.width * 0.75f
                        alpha = (drive.value * 1.8f).coerceAtMost(1f)
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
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
            StatusChip(errText, errDot, Modifier.weight(1f), onClick = onOpenAdapter, pulse = connected && obd.ecuOnline)
            if (volts != null) {
                StatusChip("Batterie ${volts.de(1)} V", if (volts >= 12.2) c.ok else c.warn, Modifier.weight(1f), onClick = onOpenAdapter, pulse = connected)
            } else {
                StatusChip("Batterie: unbekannt", c.muted, Modifier.weight(1f), onClick = onOpenAdapter)
            }
        }
        val adapterLine = listOfNotNull(
            when (obd.conn) {
                ConnState.CONNECTED -> if (obd.ecuOnline) "Adapter verbunden · Zündung an" else "Adapter verbunden · Zündung aus"
                ConnState.CONNECTING -> "Verbinde mit dem Adapter …"
                ConnState.WAITING -> "Wartet auf den Adapter im Auto"
                else -> null
            },
            saved?.takeIf { !connected }?.let { "Werte vom Adapter ${ageText(it.time)}" },
        ).joinToString(" · ")
        if (obd.conn == ConnState.CONNECTING) LoadingRow(adapterLine, c.muted)
        else if (adapterLine.isNotEmpty()) Text(adapterLine, color = c.muted, fontSize = 12.sp)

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
        ParkingCard(parking = data.parking, store = store)

        // Warnung, bevor die 7-Tage-Signatur von Xcode abläuft (danach startet die App nicht mehr)
        SignatureWarning()

        // 7. Hinweis auf Beispielwerte
        if (data.isSample) SampleHint()
    }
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
