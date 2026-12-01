package de.autoapp.obd.ui

import kotlin.math.roundToInt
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
) {
    val c = colors()
    ScreenColumn {
        // 1.+2. Bühne: Begrüßung, Name, Live-Status und das Auto auf einem Drehteller mit umlaufendem Licht.
        val live = obd.conn == ConnState.CONNECTED
        HeroStage(data, store, obd, live, onOpenSettings)

        // 3. Cockpit: Tank-Rundinstrument mit Reichweite, Kilometerstand, Verbrauch
        val range = Consumption.rangeKm(data)
        val fuel = data.fuelLiters
        val tank = data.profile.tankCapacityL
        val fraction = if (fuel != null && tank > 0) (fuel / tank).toFloat() else 0f
        AppCard(spacing = 14.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TankRing(
                    fraction = fraction,
                    range = animatedCount(range),
                    low = fuel != null && fraction < 0.15f,
                    modifier = Modifier.size(138.dp)
                        .then(if (range == null) Modifier.clickable(role = Role.Button, onClick = onOpenSettings) else Modifier),
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            .then(if (data.odometerKm == null) Modifier.clickable(role = Role.Button, onClick = onOpenSettings) else Modifier),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Label("Kilometerstand")
                        BigValue(animatedCount(data.odometerKm)?.de() ?: "–", "km", size = 27)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Label("Tank · ${data.profile.fuelType}")
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.ExtraBold)) { append(if (fuel != null) "ca. ${fuel.de(0)}" else "unbekannt") }
                                if (fuel != null) withStyle(SpanStyle(color = c.muted, fontWeight = FontWeight.SemiBold)) { append(" / ${tank.de(0)} l") }
                            },
                            fontSize = 17.sp, lineHeight = 22.sp,
                        )
                    }
                    val upd = data.fuelUpdated
                    if (upd != null) Text("Stand ${upd.hhmm()} Uhr", color = c.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
            CardDivider()
            val avg = Consumption.shownAverage(data)
            val fromDash = Consumption.dashAverage(data) != null
            val press = rememberPress(0.97f)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).then(press.scaleModifier)
                    .then(press.clickModifier(onClick = onOpenVerbrauch)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(AppIcons.Chart, size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = buildAnnotatedString {
                            append("Ø Verbrauch ")
                            withStyle(SpanStyle(color = c.accent, fontWeight = FontWeight.ExtraBold)) {
                                append(if (avg != null) "${avg.de(1)} l/100 km" else "–")
                            }
                        },
                        color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    )
                    val hint = when {
                        fromDash -> "laut Tacho"
                        avg == null -> "Reichweite mit ${Consumption.rangeAverage(data).de(1)} geschätzt"
                        else -> null
                    }
                    if (hint != null) Text(hint, color = c.muted, fontSize = 11.sp)
                }
                Text("Details", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
        else if (adapterLine.isNotEmpty()) Text(adapterLine, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))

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
                        Text("Rußfilter", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            if (regen) "Reinigt sich gerade – bitte weiterfahren, nicht abstellen"
                            else listOfNotNull(
                                v.dpfSootG?.let { "Ruß ca. ${it.de(1)} g" },
                                v.dpfKmSinceRegen?.let { "letzte Reinigung vor ${it.roundToInt().de()} km" },
                            ).joinToString(" · "),
                            color = if (regen) c.warn else c.muted, fontSize = 12.sp, lineHeight = 16.sp,
                        )
                    }
                    PulseDot(if (regen) c.warn else c.ok, pulse = regen, size = 10.dp)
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
                tint = c.live,
            )
            val thisYear = de.autoapp.obd.data.Costs.year(data, today().year)
            TileCard(
                icon = AppIcons.Euro,
                title = "Kosten",
                subtitle = if (thisYear.total > 0) "${thisYear.total.de(0)} € dieses Jahr" + (thisYear.perKm?.let { " · ${it.de(2)} €/km" } ?: "")
                else "Übersicht nach Monat und Jahr",
                onClick = onOpenCosts,
                modifier = Modifier.weight(1f),
                tint = c.accent2,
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

/** Kopf der Startseite: Begrüßung, Name, Live-Status und das Auto auf dem Drehteller. Gleitet beim Scrollen langsamer weg. */
@Composable
private fun HeroStage(data: AppData, store: AppStore, obd: ObdUiState, live: Boolean, onOpenSettings: () -> Unit) {
    val c = colors()
    val scroll = LocalScreenScroll.current
    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(900, easing = Motion.ExpoOut)) }
    Column(
        Modifier.fillMaxWidth().graphicsLayer {
            // Parallaxe: die Bühne bleibt zurück und verblasst, während die Karten darüber gleiten
            val y = scroll?.value?.toFloat() ?: 0f
            translationY = y * 0.4f
            alpha = (1f - y / 1100f).coerceIn(0f, 1f) * intro.value
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Column(
                Modifier.weight(1f).graphicsLayer { translationY = (1f - intro.value) * 24.dp.toPx() },
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    greeting().uppercase(),
                    style = TextStyle(brush = c.accentBrush, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.2.sp),
                )
                Text(
                    data.profile.name,
                    style = TextStyle(brush = c.heroTextBrush, fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.4).sp),
                    maxLines = 1,
                )
                Text(data.profile.model + if (data.isSample) " · Beispielwerte" else "", color = c.muted, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
            }
            IconCircleButton(AppIcons.Settings, "Einstellungen", onOpenSettings)
        }
        // Live-Status direkt sichtbar: verbunden (cyan, pulsiert) oder letzter Stand
        Row(
            Modifier.padding(top = 14.dp).height(34.dp).glass(PillShape).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PulseDot(if (live) c.live else c.muted, pulse = live, size = 8.dp)
            Spacer(Modifier.width(9.dp))
            Text(
                when {
                    live && obd.ecuOnline && oilCold(obd, data) != null -> "Zündung an · Öl noch kalt (${oilCold(obd, data)} °C) – schonend fahren"
                    live && obd.ecuOnline -> "Live verbunden · Zündung an"
                    live -> "Adapter verbunden"
                    data.vehicle != null -> "Zuletzt gesehen ${ageText(data.vehicle.time)}"
                    else -> "Noch nicht verbunden"
                },
                color = if (live) c.text else c.subtle, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            )
        }
        CarStage(data, store, live)
    }
}

/**
 * Das Auto auf einem Drehteller: Leuchten dahinter (atmet), eine Bodenplatte mit zwei Ringen und ein Licht,
 * das um den Teller läuft – schneller, solange der Adapter live ist. Das Auto fährt beim Öffnen herein,
 * federt kurz ein, und alle paar Sekunden läuft ein Lichtstreif über den Lack.
 */
@Composable
private fun CarStage(data: AppData, store: AppStore, live: Boolean) {
    val c = colors()
    val glowAlpha by breathing(if (live) 0.55f else 0.34f, if (live) 0.95f else 0.52f, if (live) 1700 else 3800)
    val spin by looping(if (live) 2600 else 6500)
    val drive = remember { Animatable(0f) }
    val settle = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        drive.animateTo(1f, tween(1250, easing = Motion.ExpoOut))
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(620)
        settle.snapTo(0.955f)
        settle.animateTo(1f, spring(dampingRatio = 0.32f, stiffness = 260f))
    }
    Box(Modifier.fillMaxWidth().height(250.dp)) {
        // eigene Ebene: das umlaufende Licht zeichnet nur sich selbst neu
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val w = size.width
            val h = size.height
            val cx = w / 2
            val cy = h * 0.83f
            val rx = w * 0.43f
            val ry = rx * 0.2f
            // großes Leuchten hinter dem Auto
            drawOval(
                Brush.radialGradient(
                    listOf(c.glow.copy(alpha = glowAlpha * 0.75f), c.aurora2.copy(alpha = glowAlpha * 0.22f), Color.Transparent),
                    center = Offset(cx, cy - h * 0.12f), radius = w * 0.52f,
                ),
                topLeft = Offset(cx - w * 0.6f, cy - h * 0.62f), size = Size(w * 1.2f, h * 0.9f),
            )
            // Bodenplatte
            drawOval(
                Brush.radialGradient(listOf(c.accent.copy(alpha = 0.22f), c.accent.copy(alpha = 0.04f), Color.Transparent), Offset(cx, cy), rx),
                topLeft = Offset(cx - rx, cy - ry), size = Size(rx * 2, ry * 2),
            )
            drawOval(c.accent.copy(alpha = 0.28f), Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2), style = Stroke(1.2.dp.toPx()))
            val rx2 = rx * 0.72f
            val ry2 = ry * 0.72f
            drawOval(c.accent2.copy(alpha = 0.16f), Offset(cx - rx2, cy - ry2), Size(rx2 * 2, ry2 * 2), style = Stroke(1.dp.toPx()))
            // umlaufendes Licht mit Schweif
            val head = spin * 2f * PI.toFloat()
            val steps = 60
            var prev = Offset(cx + rx * cos(head - steps * 0.03f), cy + ry * sin(head - steps * 0.03f))
            for (k in steps - 1 downTo 0) {
                val f = 1f - k / steps.toFloat()
                val a = head - k * 0.03f
                val p = Offset(cx + rx * cos(a), cy + ry * sin(a))
                // hinten (oben) etwas dunkler – wirkt räumlich
                val depth = 0.5f + 0.5f * ((sin(a) + 1f) / 2f)
                drawLine(c.accent2.copy(alpha = f * f * 0.95f * depth), prev, p, strokeWidth = (0.8f + 2.6f * f).dp.toPx(), cap = StrokeCap.Round)
                prev = p
            }
            val hx = cx + rx * cos(head)
            val hy = cy + ry * sin(head)
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), c.accent2.copy(alpha = 0.5f), Color.Transparent), Offset(hx, hy), 12.dp.toPx()),
                radius = 12.dp.toPx(), center = Offset(hx, hy),
            )
            // Schatten unter dem Auto
            drawOval(
                Brush.radialGradient(listOf(Color.Black.copy(alpha = if (c.isDark) 0.55f else 0.18f), Color.Transparent), Offset(cx, cy), rx * 0.7f),
                topLeft = Offset(cx - rx * 0.7f, cy - ry * 0.55f), size = Size(rx * 1.4f, ry * 1.1f),
            )
        }
        HeroPicture(
            data, store,
            Modifier.fillMaxSize()
                .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 30.dp)
                .graphicsLayer {
                    val d = drive.value
                    translationX = (1f - d) * -size.width * 0.9f
                    alpha = (d * 2.2f).coerceAtMost(1f)
                    // beim Hereinfahren leicht gestreckt, dann federt es ein
                    scaleX = 1f + (1f - d) * 0.08f
                    scaleY = settle.value
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
                .lightSweep(strength = if (c.isDark) 0.22f else 0.35f),
        )
    }
}

/** Rundinstrument: Tankfüllung als leuchtender Bogen, in der Mitte die Reichweite. */
@Composable
private fun TankRing(fraction: Float, range: Int?, low: Boolean, modifier: Modifier = Modifier) {
    val c = colors()
    val shown = remember { Animatable(0f) }
    LaunchedEffect(fraction) { shown.animateTo(fraction.coerceIn(0f, 1f), tween(1700, easing = Motion.ExpoOut)) }
    val from = if (low) c.warn else c.fillStart
    val to = if (low) c.bad else c.accent2
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 11.dp.toPx()
            val inset = stroke / 2 + 7.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val startAngle = 135f
            val sweepAll = 270f
            // Skalenstriche außen
            val r = size.minDimension / 2
            for (i in 0..18) {
                val a = ((startAngle + sweepAll * i / 18f) * PI / 180f).toFloat()
                val major = i % 3 == 0
                val r1 = r - (if (major) 5.dp else 3.dp).toPx()
                drawLine(
                    c.muted.copy(alpha = if (major) 0.55f else 0.25f),
                    Offset(center.x + r1 * cos(a), center.y + r1 * sin(a)), Offset(center.x + r * cos(a), center.y + r * sin(a)),
                    strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round,
                )
            }
            drawArc(c.track, startAngle, sweepAll, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            val sweep = sweepAll * shown.value
            if (sweep > 0.5f) {
                rotate(startAngle) {
                    drawArc(
                        Brush.sweepGradient(0f to from, 0.75f to to, 1f to from),
                        0f, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
                // leuchtende Spitze
                val a = ((startAngle + sweep) * PI / 180f).toFloat()
                val rr = arcSize.width / 2
                val p = Offset(center.x + rr * cos(a), center.y + rr * sin(a))
                drawCircle(Brush.radialGradient(listOf(to.copy(alpha = 0.7f), Color.Transparent), p, stroke * 1.8f), stroke * 1.8f, p)
                drawCircle(Color.White.copy(alpha = 0.9f), stroke * 0.22f, p)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                range?.de() ?: "–",
                style = TextStyle(
                    brush = if (low) Brush.verticalGradient(listOf(c.warn, c.bad)) else c.accentBrush,
                    fontSize = 32.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp, fontFeatureSettings = TABULAR,
                ),
            )
            Text("km Reichweite", color = c.muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp)
            Text("ca. ${(fraction * 100).roundToInt()} % Tank", color = c.subtle, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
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
    AppCard(onClick = onClick, modifier = if (highlight) Modifier.border(1.dp, Brush.linearGradient(listOf(c.accent.copy(alpha = 0.7f), c.accent2.copy(alpha = 0.2f))), CardShape) else Modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text(subtitle, color = c.muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.width(8.dp))
            Icon(AppIcons.ChevronRight, null, tint = c.accent, modifier = Modifier.size(18.dp))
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
    tint: Color = colors().accent,
) {
    val c = colors()
    AppCard(modifier, onClick = onClick, spacing = 4.dp, padding = PaddingValues(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            IconBadge(icon, tint = tint, size = 40.dp)
            Spacer(Modifier.weight(1f))
            Icon(AppIcons.ChevronRight, null, tint = c.muted, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
        Text(subtitle, color = c.muted, fontSize = 12.sp, lineHeight = 16.sp, minLines = 2)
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
                // Karte läuft unten weich in die Karte aus
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(56.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, c.card.copy(alpha = 0.92f))))
                )
                if (parking != null) {
                    Row(
                        Modifier.align(Alignment.TopStart).padding(12.dp).height(30.dp).glass(PillShape, emphasized = true).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AppIcons.Pin, null, tint = c.accent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(ageText(parking.time), color = c.text, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                // Tippen öffnet die Karte im Vollbild (die Vorschau selbst lässt sich nicht verschieben)
                Box(Modifier.matchParentSize().clickable(role = Role.Button) { fullscreen = true })
            }
        } else {
            Box(
                Modifier.fillMaxWidth().height(90.dp)
                    .background(Brush.verticalGradient(listOf(c.accentSoft.copy(alpha = 0.45f), Color.Transparent))),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Pin, null, tint = c.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (parking == null) "Noch kein Parkplatz gespeichert" else "Für diesen Parkplatz gibt es keine Position",
                        color = c.subtle, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 18.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (parking != null) {
                    val t = parking.time
                    val day = if (t.date == today()) "Heute" else t.date.de()
                    Text("Hier geparkt · ${ageText(t)}", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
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
