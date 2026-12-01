package de.autoapp.obd.ui

import androidx.compose.foundation.Canvas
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
    // Messung endet von selbst (60 s) – dann auswerten
    var wasRecording by remember { mutableStateOf(false) }
    if (wasRecording && !dyno.recording) { wasRecording = false; finish() }
    if (dyno.recording) wasRecording = true

    ScreenColumn {
        ScreenHeader("Leistung messen", "PS und Drehmoment wie auf dem Prüfstand", onBack = onBack)

        AppCard {
            Label("So geht's")
            Text(
                "1. Nur auf freier, gerader Strecke, wo es erlaubt ist – nicht aufs Handy schauen, Handy in die Halterung.\n" +
                    "2. Im 3. Gang bei ca. 1.200 1/min „Messung starten“ tippen.\n" +
                    "3. Vollgas bis kurz vor den roten Bereich, dann Gas weg. Nicht schalten, nicht kuppeln.\n" +
                    "4. „Fertig“ tippen, sobald du sicher kannst – oder die Messung stoppt nach 60 s selbst.",
                color = c.text, fontSize = 14.sp, lineHeight = 20.sp,
            )
            ListRow(
                "Gewicht mit Fahrer", "Fließt direkt in das Ergebnis ein",
                trailingText = "${data.profile.massKg.de()} kg", onClick = { editMass = true },
            )
        }

        AppCard {
            when {
                dyno.recording -> {
                    Label("Messung läuft")
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Column { Label("Drehzahl"); BigValue(dyno.rpm?.roundToInt()?.de() ?: "–", "1/min") }
                        Column { Label("Tempo"); BigValue(dyno.speedKmh?.roundToInt()?.toString() ?: "–", "km/h") }
                    }
                    Text(
                        "${dyno.samples} Messpunkte" + (dyno.rate?.let { " · ${it.de(1)} pro Sekunde" } ?: ""),
                        color = c.muted, fontSize = 12.sp,
                    )
                    PillButton("Fertig – auswerten", onClick = { finish() }, modifier = Modifier.fillMaxWidth())
                }
                ready -> {
                    Label("Bereit")
                    PillButton("Messung starten", onClick = { error = null; obd.startDyno() }, modifier = Modifier.fillMaxWidth())
                }
                else -> {
                    Label("Adapter nicht bereit")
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
