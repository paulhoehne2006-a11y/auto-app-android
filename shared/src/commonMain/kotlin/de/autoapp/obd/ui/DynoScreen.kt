package de.autoapp.obd.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import de.autoapp.obd.DynoCheck
import de.autoapp.obd.ObdPids
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.ConnState
import de.autoapp.obd.Dyno
import de.autoapp.obd.ObdController
import de.autoapp.obd.ObdUiState
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.DynoRun
import de.autoapp.obd.data.de
import de.autoapp.obd.data.now
import kotlin.math.roundToInt

/** Leistungsmessung wie auf dem Prüfstand: im 3. Gang von niedriger Drehzahl voll durchbeschleunigen. */
@Composable
fun DynoScreen(data: AppData, store: AppStore, obd: ObdController, state: ObdUiState, onBack: () -> Unit, onOpenAdapter: () -> Unit) {
    val c = colors()
    val dyno by obd.dyno.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var editMass by remember { mutableStateOf(false) }
    val ready = state.conn == ConnState.CONNECTED && state.ecuOnline

    fun finish() {
        val samples = obd.stopDyno()
        when (val o = Dyno.compute(samples, Dyno.Params(massKg = data.profile.massKg.toDouble()))) {
            is Dyno.Outcome.Failed -> error = o.reason
            is Dyno.Outcome.Ok -> {
                error = null
                val r = o.result
                store.addDynoRun(
                    DynoRun(
                        now(), r.peakPs, r.peakPsRpm, r.peakNm, r.peakNmRpm,
                        r.points.map { it.rpm }, r.points.map { it.ps }, r.points.map { it.nm }, data.profile.massKg,
                    )
                )
            }
        }
    }
    // Messung endet von selbst (bei 4.000 1/min oder nach 3 min) – dann auswerten
    var wasRecording by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    if (wasRecording && !dyno.recording) { wasRecording = false; finish(); done = error == null }
    if (dyno.recording) { wasRecording = true; done = false }

    fun live(p: de.autoapp.obd.Pid) = state.live.firstOrNull { it.pid == p }?.value
    val rpm = if (dyno.recording) dyno.rpm else live(ObdPids.RPM)
    val speed = if (dyno.recording) dyno.speedKmh else live(ObdPids.SPEED)
    val items = DynoCheck.items(ready, state.ecuOnline, live(ObdPids.COOLANT), speed, rpm, data.profile.massKg)
    val allSet = DynoCheck.ready(items)
    // Lauf hat begonnen: Drehzahl deutlich über dem Tiefpunkt beim Rollen
    val rising = dyno.recording && rpm != null && dyno.minRpm != null && rpm > dyno.minRpm!! + 300

    ScreenColumn {
        ScreenHeader("Leistung messen", "PS und Drehmoment wie auf dem Prüfstand", onBack = onBack)

        AppCard {
            CardTitle("So geht's")
            Text(
                "1. Handy in die Halterung – nur auf freier, gerader Strecke, wo es erlaubt ist.\n" +
                    "2. „Messung starten“ tippen, am besten noch im Stand.\n" +
                    "3. Im 3. Gang mit ca. 1.200–1.500 1/min rollen, dann Vollgas. Nicht schalten, nicht kuppeln.\n" +
                    "4. Bei ${DynoCheck.STOP_RPM.de()} 1/min stoppt die Messung von selbst – Gas weg, fertig.",
                color = c.text, fontSize = 14.sp, lineHeight = 20.sp,
            )
        }

        AppCard {
            val req = items.filter { it.required }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CardTitle("Checkliste", Modifier.weight(1f))
                Text(
                    "${req.count { it.state == DynoCheck.State.OK }} von ${req.size} Pflichtpunkten",
                    color = if (allSet) c.ok else c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            items.forEach { item ->
                CheckRow(item, onClick = if (item.title.startsWith("Gewicht")) ({ editMass = true }) else null)
            }
            ReadyBanner(allSet && !rising, if (dyno.recording) "Bereit – jetzt Vollgas!" else "Alles erfüllt – Messung starten")
        }

        AppCard {
            when {
                dyno.recording -> {
                    Label(if (rising) "Vollgas halten …" else if (allSet) "Bereit" else "Messung wartet auf die Checkliste")
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Column { Label("Drehzahl"); BigValue(rpm?.roundToInt()?.de() ?: "–", "1/min") }
                        Column { Label("Tempo"); BigValue(speed?.roundToInt()?.toString() ?: "–", "km/h") }
                    }
                    val from = dyno.minRpm ?: 1000.0
                    val frac = rpm?.let { ((it - from) / (DynoCheck.STOP_RPM - from)).toFloat().coerceIn(0f, 1f) } ?: 0f
                    RpmBar(frac, if (rising) c.accent else c.track)
                    Text(
                        "Ziel ${DynoCheck.STOP_RPM.de()} 1/min · ${dyno.samples} Messpunkte" +
                            (dyno.rate?.let { " · ${it.de(1)} pro Sekunde" } ?: ""),
                        color = c.muted, fontSize = 12.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Abbrechen", onClick = { obd.stopDyno(); wasRecording = false }, primary = false, modifier = Modifier.weight(1f))
                        PillButton("Jetzt auswerten", onClick = { wasRecording = false; finish(); done = error == null }, modifier = Modifier.weight(1f))
                    }
                }
                ready -> {
                    if (done) ReadyBanner(true, "Messung fertig – Ergebnis unten")
                    PillButton(
                        if (done || error != null) "Neue Messung starten" else "Messung starten",
                        onClick = { error = null; done = false; obd.startDyno() }, modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Die Messung wartet nach dem Start, bis die Checkliste erfüllt ist – du musst nicht aufs Handy schauen.",
                        color = c.muted, fontSize = 12.sp, lineHeight = 17.sp,
                    )
                }
                else -> {
                    CardTitle("Adapter nicht bereit")
                    Text("Mit dem Adapter verbinden und Motor starten.", color = c.muted, fontSize = 14.sp)
                    PillButton("Zum Adapter", onClick = onOpenAdapter, primary = false, modifier = Modifier.fillMaxWidth())
                }
            }
            error?.let { Text(it, color = c.warn, fontSize = 13.sp, lineHeight = 18.sp) }
        }

        data.dynoRuns.firstOrNull()?.let { run -> DynoResultCard(run, latest = true, onDelete = { store.removeDynoRun(run.time) }) }
        data.dynoRuns.drop(1).forEach { run -> DynoResultCard(run, latest = false, onDelete = { store.removeDynoRun(run.time) }) }

        Text(
            "Geschätzte Motorleistung aus Beschleunigung, Gewicht, Luft- und Rollwiderstand und 15 % Antriebsverlust. " +
                "Wind, Steigung und Beladung verändern das Ergebnis – zum Vergleichen immer gleich messen.",
            color = c.muted, fontSize = 12.sp, lineHeight = 17.sp,
        )
    }

    if (editMass) {
        var text by remember { mutableStateOf(data.profile.massKg.toString()) }
        var err by remember { mutableStateOf<String?>(null) }
        FormDialog("Gewicht mit Fahrer", onDismiss = { editMass = false }, error = err, onConfirm = {
            val kg = text.filter(Char::isDigit).toIntOrNull()
            if (kg == null || kg < 500 || kg > 4000) { err = "Bitte kg eingeben (Leergewicht + Fahrer)"; false } else { store.setMassKg(kg); true }
        }) {
            AppTextField(text, { text = it }, "kg (Golf 7 TDI ca. 1.400 + Fahrer)", keyboardType = KeyboardType.Number)
        }
    }
}

@Composable
private fun DynoResultCard(run: DynoRun, latest: Boolean, onDelete: () -> Unit) {
    val c = colors()
    AppCard {
        Row(Modifier.fillMaxWidth()) {
            Label(if (latest) "Letzte Messung · ${run.time.date.de()}" else run.time.date.de(), Modifier.weight(1f))
            Text("Löschen", color = c.muted, fontSize = 12.sp, modifier = Modifier.clickable(role = Role.Button, onClick = onDelete))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column {
                BigValue(run.peakPs.roundToInt().toString(), "PS", color = c.accent)
                Text("bei ${run.peakPsRpm.de()} 1/min", color = c.muted, fontSize = 12.sp)
            }
            Column {
                BigValue(run.peakNm.roundToInt().toString(), "Nm")
                Text("bei ${run.peakNmRpm.de()} 1/min", color = c.muted, fontSize = 12.sp)
            }
        }
        if (latest && run.rpm.size >= 3) {
            DynoChart(run, c.accent, c.text, c.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("━ PS", color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("━ Nm", color = c.text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("${run.rpm.first().de()}–${run.rpm.last().de()} 1/min", color = c.muted, fontSize = 12.sp)
            }
        }
    }
}

/** Ein Punkt der Checkliste: Kreis wird grün mit Haken, sobald erfüllt (kurzes „Aufploppen“). */
@Composable
private fun CheckRow(item: DynoCheck.Item, onClick: (() -> Unit)?) {
    val c = colors()
    val target = when (item.state) { DynoCheck.State.OK -> c.ok; DynoCheck.State.HINT -> c.warn; DynoCheck.State.WAIT -> Color.Transparent }
    val fill by animateColorAsState(target, tween(300))
    val scale by animateFloatAsState(if (item.state == DynoCheck.State.OK) 1f else 0.85f, spring(dampingRatio = 0.4f, stiffness = 500f))
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(26.dp).scale(scale).clip(CircleShape).background(fill)
                .then(if (item.state == DynoCheck.State.WAIT) Modifier.border(2.dp, c.muted, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            val mark = when (item.state) { DynoCheck.State.OK -> "✓"; DynoCheck.State.HINT -> "!"; DynoCheck.State.WAIT -> "" }
            Text(mark, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(item.title + if (item.required) "" else "  · empfohlen", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(item.value, color = if (item.state == DynoCheck.State.HINT) c.warn else c.muted, fontSize = 12.sp)
        }
    }
}

/** Grüne Bestätigung, wenn alles passt. */
@Composable
private fun ReadyBanner(visible: Boolean, text: String) {
    val c = colors()
    AnimatedVisibility(visible, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(16.dp)).background(c.ok.copy(alpha = 0.14f))
                .border(0.75.dp, c.ok.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("✓", color = c.ok, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(text, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Fortschritt bis zur Abschaltdrehzahl, ohne Verzögerung (folgt der Drehzahl direkt). */
@Composable
private fun RpmBar(fraction: Float, color: Color) {
    val c = colors()
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(c.track)) {
        Box(
            Modifier.fillMaxWidth(fraction).height(10.dp).clip(RoundedCornerShape(5.dp))
                .background(if (color == c.accent) Brush.horizontalGradient(listOf(c.fillStart, c.accent2)) else SolidColor(color))
        )
    }
}

/** Zwei Kurven über der Drehzahl, jede auf ihre eigene Höhe skaliert (wie ein Prüfstandsblatt). */
@Composable
private fun DynoChart(run: DynoRun, psColor: Color, nmColor: Color, grid: Color) {
    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        val minR = run.rpm.first().toFloat()
        val maxR = run.rpm.last().toFloat().coerceAtLeast(minR + 1)
        fun x(r: Int) = (r - minR) / (maxR - minR) * size.width
        for (i in 0..3) {
            val y = size.height * i / 3f
            drawLine(grid.copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), 1f)
        }
        fun curve(values: List<Double>, color: Color) {
            val max = (values.maxOrNull() ?: 1.0) * 1.1
            val path = Path()
            values.forEachIndexed { i, v ->
                val px = x(run.rpm[i]); val py = size.height - (v / max * size.height).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, color, style = Stroke(width = 5f))
        }
        curve(run.nm, nmColor)
        curve(run.ps, psColor)
    }
}
