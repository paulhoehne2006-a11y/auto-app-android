package de.autoapp.obd.ui

import kotlin.math.roundToInt
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.SideEffect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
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
    onRefresh: (suspend () -> Unit)? = null,
) {
    val c = colors()
    ScreenColumn(onRefresh = onRefresh) {
        // 1. Kopf: Begrüßung, Name, Modell, Verbindungsstatus
        val live = obd.conn == ConnState.CONNECTED
        StartHeader(data, obd, live, onOpenSettings)

        // 2. Das Auto (wenn ein Bild gewählt ist)
        val hasCar = data.heroImage == "golf" || (data.heroImage == "own" && data.heroPhoto != null)
        if (hasCar) CarPicture(data, store)

        // 3. Cockpit: Tank-Ring mit Reichweite, Kilometerstand, Tank, Verbrauch
        val range = Consumption.rangeKm(data)
        val fuel = data.fuelLiters
        val tank = data.profile.tankCapacityL
        val fraction = if (fuel != null && tank > 0) (fuel / tank).toFloat() else 0f
        AppCard(spacing = 14.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TankRing(
                    fraction = fraction,
                    range = range,
                    low = fuel != null && fraction < 0.15f,
                    modifier = Modifier.size(128.dp)
                        .then(if (range == null) Modifier.clickable(role = Role.Button, onClick = onOpenSettings) else Modifier),
                )
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(
                        Modifier.fillMaxWidth()
                            .then(if (data.odometerKm == null) Modifier.clickable(role = Role.Button, onClick = onOpenSettings) else Modifier),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Label("Kilometerstand")
                        BigValue(data.odometerKm?.de() ?: "–", "km", size = 24)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Label("Tank · ${data.profile.fuelType}")
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.Bold)) { append(if (fuel != null) "ca. ${fuel.de(0)}" else "unbekannt") }
                                if (fuel != null) withStyle(SpanStyle(color = c.muted, fontWeight = FontWeight.Medium)) { append(" / ${tank.de(0)} l") }
                            },
                            fontSize = 16.sp, lineHeight = 21.sp,
                        )
                    }
                    val upd = data.fuelUpdated
                    if (upd != null) Text("Stand ${upd.hhmm()} Uhr", color = c.muted, fontSize = 11.sp)
                }
            }
            CardDivider()
            val avg = Consumption.shownAverage(data)
            val fromDash = Consumption.dashAverage(data) != null
            val press = rememberPress(0.98f)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).then(press.scaleModifier)
                    .then(press.clickModifier(onClick = onOpenVerbrauch)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = buildAnnotatedString {
                            append("Ø Verbrauch ")
                            withStyle(SpanStyle(color = c.accent, fontWeight = FontWeight.Bold)) {
                                append(if (avg != null) "${avg.de(1)} l/100 km" else "–")
                            }
                        },
                        color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    )
                    val hint = when {
                        fromDash -> "laut Tacho"
                        avg == null -> "Reichweite mit ${Consumption.rangeAverage(data).de(1)} geschätzt"
                        else -> null
                    }
                    if (hint != null) Text(hint, color = c.muted, fontSize = 11.sp)
                }
                Text("Details", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Icon(AppIcons.ChevronRight, null, tint = c.accent, modifier = Modifier.size(16.dp))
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
        else if (adapterLine.isNotEmpty()) Text(adapterLine, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))

        // Erste Schritte: noch nie ein Adapter verbunden
        if (obd.remembered == null && data.vehicle == null && !live) {
            ActionCard(
                icon = AppIcons.Bluetooth,
                title = "OBD2-Adapter verbinden",
                subtitle = "Adapter in die Buchse unter dem Lenkrad stecken, Zündung an, hier antippen. " +
                    "Danach liest die App Tank, Kilometer und Fehler von selbst.",
                onClick = onOpenAdapter,
                highlight = true,
            )
        }

        // Rußfilter (VW-Diesel): Reinigung läuft / Beladung
        val v = data.vehicle
        if (v != null && (v.dpfSootG != null || v.dpfKmSinceRegen != null)) {
            val regen = v.dpfRegenActive == true && live
            AppCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(AppIcons.Filter, tint = if (regen) c.warn else c.accent)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Rußfilter", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (regen) "Reinigt sich gerade – bitte weiterfahren, nicht abstellen"
                            else listOfNotNull(
                                v.dpfSootG?.let { "Ruß ca. ${it.de(1)} g" },
                                v.dpfKmSinceRegen?.let { "letzte Reinigung vor ${it.roundToInt().de()} km" },
                            ).joinToString(" · "),
                            color = if (regen) c.warn else c.muted, fontSize = 12.sp, lineHeight = 16.sp,
                        )
                    }
                    PulseDot(if (regen) c.warn else c.ok, pulse = regen, size = 9.dp)
                }
            }
        }

        // Parkplatz
        SectionTitle("Parkplatz")
        ParkingCard(parking = data.parking, store = store)
        if (!backgroundLocationOk && obd.remembered != null) {
            Text(
                "Damit der Parkplatz auch mit dem Handy in der Tasche gespeichert wird: iPhone-Einstellungen → Auto App → " +
                    "Standort → „Immer“.",
                color = c.warn, fontSize = 12.sp, lineHeight = 17.sp,
            )
        }

        // 5. Nächste Erinnerung
        val next = data.reminders.minByOrNull { it.due }
        if (next != null) {
            val days = today().daysUntil(next.due)
            AppCard(onClick = onOpenService) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(AppIcons.Bell, tint = if (days <= 0) c.warn else c.accent)
                    Spacer(Modifier.width(14.dp))
                    ListRow(
                        title = "Nächste Erinnerung: ${next.title}",
                        subtitle = next.due.de(),
                        modifier = Modifier.weight(1f),
                        trailingText = if (days <= 0) "fällig" else if (days == 1) "in 1 Tag" else "in $days Tagen",
                        trailingColor = if (days <= 0) c.warn else c.accent,
                    )
                }
            }
        }

        // Fahrtenbuch, Kosten, Leistung
        SectionTitle("Mehr")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val lastTrip = data.trips.firstOrNull()
            TileCard(
                icon = AppIcons.Route,
                title = "Fahrtenbuch",
                subtitle = when {
                    data.currentTrip != null -> "unterwegs seit ${data.currentTrip.start.hhmm()}"
                    lastTrip != null -> "zuletzt ${lastTrip.km ?: "–"} km" + (lastTrip.litersPer100?.let { " · ${it.de(1)} l" } ?: "")
                    else -> "automatisch ab der nächsten Fahrt"
                },
                onClick = onOpenTrips,
                modifier = Modifier.weight(1f),
            )
            val thisYear = de.autoapp.obd.data.Costs.year(data, today().year)
            TileCard(
                icon = AppIcons.Euro,
                title = "Kosten",
                subtitle = if (thisYear.total > 0) "${thisYear.total.de(0)} € dieses Jahr" + (thisYear.perKm?.let { " · ${it.de(2)} €/km" } ?: "")
                else "Übersicht nach Monat und Jahr",
                onClick = onOpenCosts,
                modifier = Modifier.weight(1f),
            )
        }

        // Leistungsmessung (Prüfstand)
        val lastRun = data.dynoRuns.firstOrNull()
        ActionCard(
            icon = AppIcons.Gauge,
            title = "Leistung messen",
            subtitle = lastRun?.let { "Zuletzt ${it.peakPs.roundToInt()} PS · ${it.peakNm.roundToInt()} Nm" } ?: "PS und Drehmoment wie auf dem Prüfstand",
            onClick = onOpenDyno,
        )

        // Warnung, bevor die 7-Tage-Signatur von Xcode abläuft (danach startet die App nicht mehr)
        SignatureWarning()

        // 7. Hinweis auf Beispielwerte
        if (data.isSample) SampleHint()
    }
}

/** Kopf der Startseite: Begrüßung, Name (beim Scrollen oben klein), Modell und Verbindungsstatus. */
@Composable
private fun StartHeader(data: AppData, obd: ObdUiState, live: Boolean, onOpenSettings: () -> Unit) {
    val c = colors()
    val header = LocalHeaderState.current
    SideEffect { header?.title = data.profile.name; header?.onBack = null }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(greeting(), color = c.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    data.profile.name, color = c.text, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(data.profile.model + if (data.isSample) " · Beispielwerte" else "", color = c.muted, fontSize = 13.sp)
            }
            IconCircleButton(AppIcons.Settings, "Einstellungen", onOpenSettings)
        }
        // Verbindungsstatus als kleine Pille
        Row(
            Modifier.height(32.dp).clip(PillShape).background(if (live) c.live.copy(alpha = 0.12f) else c.cardHigh)
                .border(0.75.dp, if (live) c.live.copy(alpha = 0.3f) else c.border, PillShape).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PulseDot(if (live) c.live else c.muted, pulse = live, size = 7.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    live && obd.ecuOnline && oilCold(obd, data) != null -> "Zündung an · Öl noch kalt (${oilCold(obd, data)} °C) – schonend fahren"
                    live && obd.ecuOnline -> "Live verbunden · Zündung an"
                    live -> "Adapter verbunden"
                    data.vehicle != null -> "Zuletzt gesehen ${ageText(data.vehicle.time)}"
                    else -> "Noch nicht verbunden"
                },
                color = if (live) c.text else c.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            )
        }
    }
}

/**
 * Das Auto groß und frei, mit weichem Schatten darunter. Gleitet beim ersten Öffnen kurz herein
 * und bleibt beim Scrollen etwas zurück (Parallaxe) – ruhig, wie in den Apps der Hersteller.
 */
@Composable
private fun CarPicture(data: AppData, store: AppStore) {
    val c = colors()
    val scroll = LocalScreenScroll.current
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(650, easing = Motion.Decelerate)) }
    Box(
        Modifier.fillMaxWidth().height(196.dp).graphicsLayer {
            val y = scroll?.value?.toFloat() ?: 0f
            translationY = y * 0.25f
        },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val rx = w * 0.40f
            val ry = h * 0.07f
            val cy = h * 0.9f
            drawOval(
                Brush.radialGradient(listOf(Color.Black.copy(alpha = if (c.isDark) 0.6f else 0.16f), Color.Transparent), Offset(w / 2, cy), rx),
                topLeft = Offset(w / 2 - rx, cy - ry), size = Size(rx * 2, ry * 2),
            )
        }
        HeroPicture(
            data, store,
            Modifier.fillMaxSize().padding(horizontal = 8.dp).padding(bottom = 8.dp)
                .graphicsLayer {
                    val p = enter.value
                    alpha = p
                    translationX = (1f - p) * -48.dp.toPx()
                },
        )
    }
}

/** Rundinstrument: Tankfüllung als Bogen, in der Mitte die Reichweite. Füllt sich beim Öffnen. */
@Composable
private fun TankRing(fraction: Float, range: Int?, low: Boolean, modifier: Modifier = Modifier) {
    val c = colors()
    val shown = remember { Animatable(0f) }
    LaunchedEffect(fraction) { shown.animateTo(fraction.coerceIn(0f, 1f), tween(900, easing = Motion.Decelerate)) }
    val arc = if (low) c.warn else c.accent
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2 + 2.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            drawArc(c.track, 135f, 270f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            val sweep = 270f * shown.value
            if (sweep > 0.5f) drawArc(arc, 135f, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RollingText(
                range?.de() ?: "–",
                TextStyle(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp, fontFeatureSettings = TABULAR),
                if (low) c.warn else c.text,
            )
            Text("km Reichweite", color = c.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text("${(fraction * 100).roundToInt()} % Tank", color = c.muted, fontSize = 11.sp)
        }
    }
}

/** Karte mit Plakette, Titel, Text und Pfeil – antippbar. */
@Composable
private fun ActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    highlight: Boolean = false,
) {
    val c = colors()
    AppCard(onClick = onClick, modifier = if (highlight) Modifier.border(0.75.dp, c.accent.copy(alpha = 0.28f), CardShape) else Modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = c.muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.width(8.dp))
            Icon(AppIcons.ChevronRight, null, tint = c.muted, modifier = Modifier.size(18.dp))
        }
    }
}

/** Kachel für das Raster unten: Plakette oben, Titel, kurzer Text. */
@Composable
private fun TileCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = colors()
    AppCard(modifier, onClick = onClick, spacing = 2.dp, padding = PaddingValues(16.dp)) {
        IconBadge(icon)
        Spacer(Modifier.height(10.dp))
        Text(title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = c.muted, fontSize = 12.sp, lineHeight = 17.sp, minLines = 2)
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
            Box(Modifier.fillMaxWidth().height(170.dp)) {
                ParkingMap(lat = lat!!, lon = lon!!, modifier = Modifier.matchParentSize())
                if (parking != null) {
                    Row(
                        Modifier.align(Alignment.TopStart).padding(12.dp).height(28.dp).clip(PillShape).background(c.card).border(0.75.dp, c.border, PillShape).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AppIcons.Pin, null, tint = c.accent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(ageText(parking.time), color = c.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                // Tippen öffnet die Karte im Vollbild (die Vorschau selbst lässt sich nicht verschieben)
                Box(Modifier.matchParentSize().clickable(role = Role.Button) { fullscreen = true })
            }
        } else {
            Box(
                Modifier.fillMaxWidth().height(90.dp)
                    .background(c.cardHigh),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Pin, null, tint = c.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (parking == null) "Noch kein Parkplatz gespeichert" else "Für diesen Parkplatz gibt es keine Position",
                        color = c.muted, fontSize = 12.sp,
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 18.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (parking != null) {
                    val t = parking.time
                    val day = if (t.date == today()) "Heute" else t.date.de()
                    Text("Hier geparkt · ${ageText(t)}", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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
                IconCircleButton(AppIcons.Close, "Schließen", { fullscreen = false }, Modifier.align(Alignment.TopStart).padding(12.dp))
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
