package de.autoapp.obd.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.Consumption
import de.autoapp.obd.data.MonthStat
import de.autoapp.obd.data.Refuel
import de.autoapp.obd.data.de
import de.autoapp.obd.data.parseGermanDate
import de.autoapp.obd.data.parseGermanNumber
import de.autoapp.obd.data.today
import kotlin.math.abs

@Composable
fun VerbrauchScreen(data: AppData, store: AppStore) {
    val c = colors()
    var periodIndex by remember { mutableStateOf(1) }
    var showAdd by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Refuel?>(null) }
    var priceTarget by remember { mutableStateOf<Refuel?>(null) }

    val n = when (periodIndex) {
        0 -> 3
        1 -> 6
        else -> 12
    }

    // Aktueller Zeitraum und der gleich lange Zeitraum davor
    val all = Consumption.monthly(data.refuels, 2 * n, today())
    val cur = all.takeLast(n)
    val prev = all.take(n)

    val totalKm = cur.sumOf { it.km }
    val totalLiters = cur.sumOf { it.liters }
    val totalCost = cur.sumOf { it.cost }
    val avg: Double? = if (totalKm > 0) totalLiters / totalKm * 100 else null
    val prevKm = prev.sumOf { it.km }
    val prevAvg: Double? = if (prevKm > 0) prev.sumOf { it.liters } / prevKm * 100 else null

    val trend = when {
        n == 12 -> "Ein ganzes Jahr im Überblick"
        avg == null -> "Noch keine Daten in diesem Zeitraum"
        prevAvg == null -> "Kein Vergleich mit dem Zeitraum davor möglich"
        else -> {
            val diff = avg - prevAvg
            "${abs(diff).de(1)} l ${if (diff < 0) "weniger" else "mehr"} als im Zeitraum davor"
        }
    }

    ScreenColumn {
        ScreenHeader(
            title = "Verbrauch",
            subtitle = data.profile.fuelType + if (data.isSample) " · Beispielwerte" else "",
            trailing = { PillButton("+ Tankung", onClick = { showAdd = true }) },
        )

        SegmentedControl(listOf("3 Monate", "6 Monate", "12 Monate"), periodIndex, { periodIndex = it })

        // Durchschnitt und Balkendiagramm
        AppCard {
            Column {
                Text(
                    buildAnnotatedString {
                        append(animatedDouble(avg)?.de(1) ?: "–")
                        append(" ")
                        withStyle(SpanStyle(fontSize = 14.sp, color = c.muted, fontWeight = FontWeight.SemiBold)) {
                            append("l/100 km im Schnitt")
                        }
                    },
                    color = c.accent,
                    fontSize = 40.sp,
                    lineHeight = 46.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                )
                Text(trend, color = c.subtle, fontSize = 12.sp, lineHeight = 18.sp)
            }
            BarChart(cur, showValues = n < 12)
        }

        // Kacheln
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Gefahren", totalKm.de(), "km", Modifier.weight(1f))
            StatTile("Spritkosten", totalCost.de(0), "Euro", Modifier.weight(1f))
            StatTile(
                "Pro 100 km",
                if (totalKm > 0) (totalCost / totalKm * 100).de(2) else "–",
                "Euro",
                Modifier.weight(1f),
            )
        }

        // Kosten pro Monat
        val costs = cur.map { it.cost }
        val lo = costs.minOrNull() ?: 0.0
        val hi = costs.maxOrNull() ?: 0.0
        AppCard(padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), spacing = 8.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Kosten pro Monat", color = c.text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
                Text("${lo.de(0)} bis ${hi.de(0)} €", color = c.muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
            CostLine(costs)
        }

        // Tankungen
        val list = data.refuels.sortedByDescending { it.odometerKm }.take(10)
        AppCard(spacing = 0.dp) {
            Text("Tankungen", color = c.text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
            if (list.isEmpty()) {
                Text(
                    "Noch keine Tankungen. Mit „+ Tankung“ eintragen.",
                    color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                list.forEachIndexed { i, r ->
                    if (i > 0) CardDivider()
                    val noPrice = r.pricePerLiter <= 0
                    ListRow(
                        title = "${r.liters.de(if (r.auto) 1 else 2)} l · " + if (noPrice) "Preis antippen" else "${r.pricePerLiter.de(3)} €/l",
                        subtitle = "${r.date.de()} · ${r.odometerKm.de()} km" + (if (!r.fullTank) " · Teilbetankung" else "") +
                            (if (r.auto) " · automatisch" + (if (r.station.isNotBlank()) " · ${r.station}" else "") else ""),
                        trailingText = if (noPrice) "–" else "${r.total.de(2)} €",
                        onClick = { priceTarget = r },
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(22.dp))
                                .clickable(role = Role.Button) { deleteTarget = r },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(AppIcons.Trash, "Tankung löschen", tint = c.muted, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        if (data.isSample) SampleHint()
    }

    if (showAdd) {
        AddRefuelDialog(data, store, onDismiss = { showAdd = false })
    }

    priceTarget?.let { r ->
        var text by remember(r.id) { mutableStateOf(if (r.pricePerLiter > 0) r.pricePerLiter.de(3) else "") }
        var err by remember(r.id) { mutableStateOf<String?>(null) }
        FormDialog("Preis pro Liter", onDismiss = { priceTarget = null }, error = err, onConfirm = {
            val p = parseGermanNumber(text)
            if (p == null || p <= 0 || p > 5) { err = "Bitte den Literpreis eingeben, z. B. 1,659"; false }
            else { store.setRefuelPrice(r.id, p); true }
        }) {
            Text("${r.liters.de(1)} l am ${r.date.de()}" + if (r.auto) " (vom Adapter erkannt)" else "", color = c.muted, fontSize = 13.sp)
            AppTextField(text, { text = it }, "€ pro Liter", keyboardType = KeyboardType.Decimal)
        }
    }
    deleteTarget?.let { r ->
        FormDialog(
            title = "Tankung löschen?",
            confirmText = "Löschen",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                store.removeRefuel(r.id)
                true
            },
        ) {
            Text(
                "${r.date.de()} · ${r.liters.de(2)} l · ${r.odometerKm.de()} km wird gelöscht.",
                color = c.text, fontSize = 14.sp,
            )
        }
    }
}

/** Balkendiagramm: ein Balken pro Monat, wachsen gestaffelt hoch; der letzte leuchtet im Verlauf. */
@Composable
private fun BarChart(months: List<MonthStat>, showValues: Boolean) {
    val c = colors()
    val n = months.size
    val values = months.map { it.litersPer100 }
    val scaleMax = maxOf(6.5, values.filterNotNull().maxOrNull() ?: 0.0)
    Row(
        Modifier.fillMaxWidth().height(170.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(if (n < 12) 12.dp else 6.dp),
    ) {
        months.forEachIndexed { i, m ->
            val v = values[i]
            val grow by revealProgress(delayMs = 120L + i * 55L, durationMs = 1100, key = n)
            val barHeight = if (v != null) (v / scaleMax * 124).coerceIn(4.0, 124.0).dp else 6.dp
            val last = i == n - 1
            val shape = RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
            ) {
                if (showValues) {
                    Text(
                        v?.de(1) ?: "–", color = if (last) c.text else c.subtle, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
                        fontWeight = if (last) FontWeight.ExtraBold else FontWeight.SemiBold,
                        modifier = Modifier.graphicsLayer { alpha = grow; translationY = (1f - grow) * 10.dp.toPx() },
                    )
                }
                Box(
                    Modifier.fillMaxWidth().height(barHeight)
                        .graphicsLayer {
                            scaleY = grow
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                        }
                        .then(if (last && v != null) Modifier.glow(shape, c.accent2, radius = 14.dp, alpha = { 0.55f * grow }, offsetY = 2.dp) else Modifier)
                        .clip(shape)
                        .background(
                            when {
                                v == null -> SolidColor(c.track)
                                last -> Brush.verticalGradient(listOf(c.accent2, c.fillStart))
                                else -> Brush.verticalGradient(listOf(c.barDim, c.barDim.copy(alpha = 0.35f)))
                            },
                        ),
                )
                Text(m.label, color = if (last) c.accent else c.muted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, fontWeight = if (last) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

/** Liniendiagramm der Monatskosten: weiche Kurve mit Verlauf, zeichnet sich beim Öffnen von links nach rechts. */
@Composable
private fun CostLine(costs: List<Double>) {
    val c = colors()
    val grid = c.border
    val draw by revealProgress(delayMs = 250, durationMs = 1500, key = costs.size)
    val lineBrush = Brush.horizontalGradient(listOf(c.fillStart, c.accent2))
    val area = c.accent
    val head = c.accent2
    Canvas(Modifier.fillMaxWidth().height(96.dp)) {
        val w = size.width
        val h = size.height
        val gridWidth = 1.dp.toPx()
        listOf(0.2f, 0.5f, 0.8f).forEach { y ->
            drawLine(grid, Offset(0f, h * y), Offset(w, h * y), strokeWidth = gridWidth, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx())))
        }
        if (costs.size < 2) return@Canvas
        val lo = costs.min()
        val hi = costs.max()
        val span = if (hi - lo == 0.0) 1.0 else hi - lo
        val pad = 8.dp.toPx()
        val pts = costs.mapIndexed { i, cost ->
            Offset(pad + i * (w - 2 * pad) / (costs.size - 1), h * (0.85f - ((cost - lo) / span * 0.65).toFloat()))
        }
        // weiche Kurve durch alle Punkte
        val path = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) {
                val p0 = pts[i - 1]
                val p1 = pts[i]
                val mx = (p0.x + p1.x) / 2
                cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
            }
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(pts.last().x, h)
            lineTo(pts.first().x, h)
            close()
        }
        val visible = pad + (w - 2 * pad) * draw
        clipRect(right = visible + 2.dp.toPx()) {
            drawPath(fill, Brush.verticalGradient(listOf(area.copy(alpha = 0.32f), area.copy(alpha = 0f))))
            drawPath(path, lineBrush, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // Punkte erscheinen, sobald die Linie sie erreicht; der letzte leuchtet
        pts.forEachIndexed { i, p ->
            if (p.x > visible) return@forEachIndexed
            val last = i == pts.lastIndex
            if (last) drawCircle(Brush.radialGradient(listOf(head.copy(alpha = 0.6f), Color.Transparent), p, 14.dp.toPx()), 14.dp.toPx(), p)
            drawCircle(c.card, (if (last) 5.5f else 3.5f).dp.toPx(), p)
            drawCircle(if (last) head else c.accent, (if (last) 3.5f else 2f).dp.toPx(), p)
        }
    }
}

/** Dialog zum Eintragen einer Tankung mit Prüfung der Eingaben. */
@Composable
private fun AddRefuelDialog(data: AppData, store: AppStore, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(today().de()) }
    var km by remember { mutableStateOf(data.odometerKm?.toString() ?: "") }
    var liters by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var full by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    FormDialog(
        title = "Tankung eintragen",
        onDismiss = onDismiss,
        error = error,
        onConfirm = {
            val d = parseGermanDate(date)
            val odo = km.replace(".", "").replace(" ", "").toIntOrNull()
            val l = parseGermanNumber(liters)
            val p = parseGermanNumber(price)
            val maxOdo = data.refuels.maxOfOrNull { it.odometerKm }
            val maxLiters = data.profile.tankCapacityL * 1.2
            when {
                d == null -> { error = "Bitte ein gültiges Datum eingeben (TT.MM.JJJJ)."; false }
                odo == null -> { error = "Bitte den Kilometerstand eingeben."; false }
                maxOdo != null && odo <= maxOdo -> {
                    error = "Der Kilometerstand muss größer sein als bei der letzten Tankung (${maxOdo.de()} km)."
                    false
                }
                l == null || l < 1.0 || l > maxLiters -> {
                    error = "Die Liter müssen zwischen 1 und ${maxLiters.de(0)} liegen."
                    false
                }
                p == null || p <= 0.0 || p > 10.0 -> { error = "Bitte einen gültigen Preis pro Liter eingeben."; false }
                else -> {
                    store.addRefuel(d, odo, l, p, full)
                    true
                }
            }
        },
    ) {
        DateField(date, { date = it }, "Datum")
        AppTextField(km, { km = it }, "Kilometerstand", keyboardType = KeyboardType.Number)
        AppTextField(liters, { liters = it }, "Liter", keyboardType = KeyboardType.Decimal)
        AppTextField(price, { price = it }, "Preis pro Liter in €", keyboardType = KeyboardType.Decimal)
        SwitchRow("Vollgetankt", "Für die Verbrauchsberechnung wichtig", full) { full = it }
    }
}
