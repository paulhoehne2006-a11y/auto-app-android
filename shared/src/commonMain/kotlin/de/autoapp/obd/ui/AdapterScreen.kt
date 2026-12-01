package de.autoapp.obd.ui

import kotlin.math.roundToInt
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import de.autoapp.obd.ConnState
import de.autoapp.obd.ObdController
import de.autoapp.obd.ObdPids
import de.autoapp.obd.ObdUiState
import de.autoapp.obd.RememberedAdapter
import de.autoapp.obd.VwTests
import de.autoapp.obd.platformHint
import androidx.compose.foundation.layout.imePadding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Adapter verbinden, Live-Werte, Diagnose und Konsole (die bisherige OBD-Basis). */
@Composable
fun AdapterScreen(controller: ObdController, state: ObdUiState, onBack: () -> Unit) {
    val C = colors()
    Column(
        Modifier.fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("Adapter & Diagnose", "OBD2 · nur lesend", onBack = onBack)
        ConnectionCard(state, controller)
        state.remembered?.let { CarAdapterCard(it, state, controller) }
        if (state.conn == ConnState.CONNECTED) {
            LiveCard(state, controller)
            DiagnosisCard(state, controller)
        }
        ConsoleCard(state, controller)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ObdCard(title: String, trailing: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    val C = colors()
    Column(
        Modifier.fillMaxWidth()
            .background(C.card, RoundedCornerShape(18.dp))
            .border(1.dp, C.border, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            trailing()
        }
        content()
    }
}

@Composable
private fun StatusDot(color: Color) = Box(Modifier.size(10.dp).background(color, CircleShape))

@Composable
private fun ConnectionCard(state: ObdUiState, c: ObdController) {
    val C = colors()
    var host by remember { mutableStateOf("192.168.0.10") }
    var port by remember { mutableStateOf("35000") }
    var showWifi by remember { mutableStateOf(false) }

    ObdCard("Adapter", trailing = {
        val (color, label) = when (state.conn) {
            ConnState.IDLE -> C.muted to "getrennt"
            ConnState.WAITING -> C.accent to "wartet auf Adapter"
            ConnState.CONNECTING -> C.warn to "verbinde …"
            ConnState.CONNECTED -> C.ok to "verbunden"
            ConnState.ERROR -> C.bad to "Fehler"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(color); Spacer(Modifier.width(6.dp)); Text(label, color = C.muted, fontSize = 13.sp)
        }
    }) {
        if (state.conn == ConnState.WAITING) {
            Text(state.adapterLabel, color = C.text)
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadingSpinner(18.dp)
                Spacer(Modifier.width(8.dp))
                Text("Verbindet sich von selbst, sobald das Auto an ist – auch wenn die App im Hintergrund ist.",
                    color = C.muted, fontSize = 13.sp)
            }
            OutlinedButton(onClick = c::disconnect) { Text("Nicht mehr warten", color = C.text) }
        } else if (state.conn == ConnState.CONNECTED || state.conn == ConnState.CONNECTING) {
            Text(state.adapterLabel, color = C.text)
            if (state.elmVersion.isNotEmpty()) Text("${state.elmVersion} · ${state.protocol}", color = C.muted, fontSize = 13.sp)
            if (state.conn == ConnState.CONNECTED) {
                Text(if (state.ecuOnline) "Zündung an – Werte werden gelesen" else "Zündung aus – nur Batteriespannung",
                    color = C.muted, fontSize = 13.sp)
            }
            if (state.conn == ConnState.CONNECTING) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LoadingSpinner(18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Initialisiere ELM327 …", color = C.muted, fontSize = 13.sp)
                }
            }
            OutlinedButton(onClick = c::disconnect) { Text("Trennen", color = C.text) }
        } else {
            Text(platformHint, color = C.muted, fontSize = 13.sp)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                c.discovery?.let { d ->
                    Button(onClick = { if (state.scanning) c.stopScan() else c.startScan() }) {
                        Text(if (state.scanning) "Suche stoppen" else "${d.label} suchen")
                    }
                }
                OutlinedButton(onClick = { showWifi = !showWifi }) { Text("WLAN-Adapter", color = C.text) }
                OutlinedButton(onClick = c::connectDemo) { Text("Demo-Modus", color = C.text) }
            }
            if (showWifi) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(host, { host = it }, label = { Text("IP") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true, modifier = Modifier.width(100.dp))
                }
                Button(onClick = { c.connectWifi(host.trim(), port.toIntOrNull() ?: 35000) }) { Text("Verbinden") }
            }
            if (state.scanning) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LoadingSpinner(18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Suche läuft … (${state.found.size} gefunden)", color = C.muted, fontSize = 13.sp)
                }
            }
            state.found.forEach { a ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (a.looksLikeObd) C.accent.copy(alpha = 0.10f) else Color.Transparent, RoundedCornerShape(12.dp))
                        .border(1.dp, C.border, RoundedCornerShape(12.dp))
                        .clickable { c.connect(a) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, color = C.text, fontWeight = if (a.looksLikeObd) FontWeight.SemiBold else FontWeight.Normal)
                        Text(listOfNotNull(a.kind.label, a.rssi?.let { "$it dBm" }, if (a.looksLikeObd) "OBD-Adapter?" else null).joinToString(" · "),
                            color = C.muted, fontSize = 12.sp)
                    }
                    Text("Verbinden", color = C.accent, fontSize = 13.sp)
                }
            }
        }
        state.error?.let { Text(it, color = C.bad, fontSize = 13.sp) }
    }
}

@Composable
private fun LiveCard(state: ObdUiState, c: ObdController) {
    val C = colors()
    ObdCard("Live-Werte", trailing = {
        OutlinedButton(onClick = { if (state.polling) c.stopPolling() else c.startPolling() }) {
            Text(if (state.polling) "Pause" else "Start", color = C.text)
        }
    }) {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
            Tile("Batterie (Adapter)", state.batteryVolts?.let { ObdPids.format(ObdPids.MODULE_VOLTAGE, it) }, "V", true, Modifier.weight(1f))
            val map = state.live.firstOrNull { it.pid == ObdPids.MAP }
            if (map != null && map.supported) {
                val baro = state.live.firstOrNull { it.pid == ObdPids.BARO }?.value
                val boost = ObdPids.boostBar(map.value, baro)
                Tile("Ladedruck", boost?.let { ((it * 100).roundToInt() / 100.0).toString() }, "bar", true, Modifier.weight(1f))
            }
            // Nur zeigen, was das Auto liefert (vor der ersten Antwort: alle mit „–“)
            state.live.filter { it.supported }.forEach { lv ->
                Tile(lv.pid.name, lv.value?.let { ObdPids.format(lv.pid, it) }, lv.pid.unit, lv.supported, Modifier.weight(1f))
            }
        }
        if (state.adapterLabel.startsWith("Demo")) Text("Beispielwerte aus dem Demo-Modus", color = C.warn, fontSize = 12.sp)
    }
}

@Composable
private fun Tile(label: String, value: String?, unit: String, supported: Boolean, modifier: Modifier) {
    val C = colors()
    Column(
        modifier.widthIn(min = 140.dp)
            .background(C.bg, RoundedCornerShape(14.dp))
            .border(1.dp, C.border, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Text(label, color = C.muted, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                when { !supported -> "n. v."; value == null -> "–"; else -> value },
                color = if (supported) C.text else C.muted, fontSize = 24.sp, fontWeight = FontWeight.Bold,
            )
            if (supported) { Spacer(Modifier.width(4.dp)); Text(unit, color = C.muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 3.dp)) }
        }
    }
}

@Composable
private fun DiagnosisCard(state: ObdUiState, c: ObdController) {
    val C = colors()
    ObdCard("Diagnose") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = c::readDtcs) { Text("Fehlercodes lesen") }
            OutlinedButton(onClick = c::readVin) { Text("FIN lesen", color = C.text) }
        }
        state.milOn?.let { Text(if (it) "Motorkontrollleuchte: AN" else "Motorkontrollleuchte: aus", color = if (it) C.warn else C.ok) }
        state.dtcs?.let { codes ->
            if (codes.isEmpty()) Text("Keine gespeicherten Fehlercodes", color = C.ok)
            else codes.forEach { Text(it, color = C.text, fontFamily = FontFamily.Monospace, fontSize = 16.sp) }
        }
        state.vin?.let { Text("FIN: $it", color = C.text, fontFamily = FontFamily.Monospace) }
        Text("Fehlercodes werden nur gelesen, nie gelöscht.", color = C.muted, fontSize = 12.sp)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ConsoleCard(state: ObdUiState, c: ObdController) {
    val C = colors()
    var cmd by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    ObdCard("Konsole", trailing = {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (copied) "kopiert ✓" else "kopieren", color = C.accent, fontSize = 13.sp, modifier = Modifier.clickable {
                clipboard.setText(AnnotatedString(state.log.joinToString("\n")))
                copied = true
            })
            Text("leeren", color = C.accent, fontSize = 13.sp, modifier = Modifier.clickable { c.clearLog(); copied = false })
        }
    }) {
        if (state.conn == ConnState.CONNECTED) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(cmd, { cmd = it.uppercase() }, label = { Text("z. B. 22295A nach ATSH7E0") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = { if (cmd.isNotBlank()) c.sendRaw(cmd) }, colors = ButtonDefaults.buttonColors()) { Text("Senden") }
            }
        }
        val connected = state.conn == ConnState.CONNECTED
        Text(
            if (connected) "VW-Werte testen (nur lesen, Zündung an):" else "VW-Werte testen – erst oben einen Adapter verbinden (oder Demo-Modus):",
            color = C.muted, fontSize = 12.sp,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { c.runVwScan() }, enabled = connected) { Text("Alle Kennungen suchen", fontSize = 12.sp) }
            VwTests.all.forEach { t ->
                OutlinedButton(onClick = { c.runVwTest(t) }, enabled = connected) {
                    Text(t.label, color = if (connected) C.text else C.muted, fontSize = 12.sp)
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().height(320.dp).background(C.bg, RoundedCornerShape(10.dp)).padding(8.dp)
                .verticalScroll(rememberScrollState(), reverseScrolling = true)
        ) {
            if (state.log.isEmpty()) Text("Noch keine Kommunikation", color = C.muted, fontSize = 12.sp)
            state.log.forEach { Text(it, color = C.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
        }
    }
}

/** Der Adapter, der im Auto steckt: automatisch verbinden oder vergessen. */
@Composable
private fun CarAdapterCard(adapter: RememberedAdapter, state: ObdUiState, c: ObdController) {
    val C = colors()
    ObdCard("Adapter im Auto") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(adapter.name, color = C.text, fontWeight = FontWeight.SemiBold)
                Text("Automatisch verbinden", color = C.muted, fontSize = 13.sp)
            }
            Switch(checked = adapter.auto, onCheckedChange = c::setAutoConnect)
        }
        Text(
            if (adapter.auto) "Sobald das Auto an ist, verbindet sich die App und liest Batterie, Tank, Kühlwasser, " +
                "Fehlercodes und – falls das Auto ihn meldet – den Kilometerstand. Beim Abstellen merkt sie sich den Parkplatz. " +
                "Dafür die App nicht wegwischen und beim Standort „Immer erlauben“ wählen."
            else "Die App verbindet sich nur, wenn du oben auf Verbinden tippst.",
            color = C.muted, fontSize = 13.sp,
        )
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (adapter.auto && (state.conn == ConnState.IDLE || state.conn == ConnState.ERROR)) {
                Button(onClick = c::startAuto) { Text("Jetzt verbinden") }
            }
            OutlinedButton(onClick = c::forgetAdapter) { Text("Vergessen", color = C.text) }
        }
    }
}
