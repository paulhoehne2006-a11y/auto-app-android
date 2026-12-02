@file:OptIn(ExperimentalUuidApi::class)

package de.autoapp.obd

import kotlin.uuid.ExperimentalUuidApi
import com.juul.kable.DiscoveredCharacteristic
import com.juul.kable.Peripheral
import com.juul.kable.Scanner
import com.juul.kable.State
import com.juul.kable.WriteType
import com.juul.kable.indicate
import com.juul.kable.notify
import com.juul.kable.read
import com.juul.kable.toIdentifier
import com.juul.kable.write
import com.juul.kable.writeWithoutResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * ELM327 über Bluetooth LE (z. B. vLinker, OBDLink CX, Vgate iCar Pro).
 * Die Kanäle (UUIDs) sind je Hersteller verschieden. Deshalb: auf allen Notify-Kanälen mithören,
 * dann nacheinander auf jedem Schreib-Kanal „ATI“ senden und den nehmen, auf dem eine Antwort kommt.
 * Alles, was dabei passiert, landet in der Konsole (Adapter & Diagnose).
 */
class BleTransport(private val peripheral: Peripheral, private val name: String) : ObdTransport {
    override val description = "Bluetooth LE · $name"
    private val bytes = Channel<ByteArray>(Channel.UNLIMITED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val observers = mutableListOf<Job>()
    private var writeChar: DiscoveredCharacteristic? = null
    private var writeType = WriteType.WithResponse
    /** Manche Adapter mit eigenem ARM-Chip erwarten „\r\n“ statt nur „\r“ am Zeilenende. */
    private var crlf = false
    private var log: (String) -> Unit = {}

    /** Während der Kanalsuche landen Antworten hier statt beim ELM327-Treiber. */
    @kotlin.concurrent.Volatile
    private var probe: Channel<ByteArray>? = null

    override val incoming: Flow<ByteArray> = bytes.receiveAsFlow()

    override fun setLogger(log: (String) -> Unit) { this.log = log }

    override suspend fun open() {
        // Verbinden darf warten (iPhone: bis der Adapter im Auto aufwacht), die Kanalsuche danach höchstens 90 s
        peripheral.connect()
        withTimeoutOrNull(90_000) { openInner() }
            ?: run {
                runCatching { peripheral.disconnect() }
                throw ObdException("Der Adapter reagiert nicht (Zeitüberschreitung beim Verbinden). Details in der Konsole.")
            }
    }

    private suspend fun openInner() {
        val services = peripheral.services.value ?: throw ObdException("Keine BLE-Dienste gefunden")
        val chars = services.flatMap { it.characteristics }

        // GATT-Tabelle in die Konsole: zeigt, was der Adapter anbietet
        log("BLE verbunden: $name")
        // Verbindungsabbrüche sichtbar machen (z. B. wenn der Adapter selbst trennt)
        val started = kotlin.time.TimeSource.Monotonic.markNow()
        observers += scope.launch {
            peripheral.state.collect { st ->
                if (st is State.Disconnected) log("⚠ Bluetooth getrennt nach ${started.elapsedNow().inWholeMilliseconds} ms (${st.status ?: "ohne Grund"})")
            }
        }
        services.forEach { s ->
            log("Dienst ${short(s.serviceUuid.toString())}")
            s.characteristics.forEach { c -> log("  Kanal ${short(c.characteristicUuid.toString())} [${props(c)}]") }
        }

        // Keine Werte auslesen (read): Beim Carly-Adapter hängt ein Lesezugriff minutenlang bzw. trennt die Verbindung.

        // Nie anfassen: Standarddienste und Firmware-Update-Dienste der Bluetooth-Chips
        // (TI OAD f000ffc0, Nordic DFU fe59 / 00001530). Dorthin wird nichts geschrieben.
        val excluded = listOf("00001800", "00001801", "0000180a", "0000180f", "f000ffc0", "0000fe59", "00001530")
        val candidates = chars.filterNot { c -> excluded.any { svc(c).startsWith(it) } }
        val known = listOf(
            Triple("0000fff0", "0000fff1", "0000fff2"),
            Triple("0000ffe0", "0000ffe1", "0000ffe1"),
            Triple("000018f0", "00002af0", "00002af1"),
            Triple("e7810a71", "bef8d6c9", "bef8d6c9"),
        )
        fun rank(c: DiscoveredCharacteristic, pick: (Triple<String, String, String>) -> String): Int {
            val i = known.indexOfFirst { svc(c).startsWith(it.first) && uuid(c).startsWith(pick(it)) }
            return if (i >= 0) i else known.size
        }
        // Nur auf den Datenkanälen mithören, Firmware-Kanäle nie anfassen (so macht es auch Car Scanner,
        // mit dem der Carly-Adapter nachweislich antwortet)
        val notifyChars = candidates.filter { it.properties.notify || it.properties.indicate }.sortedBy { rank(it) { k -> k.second } }
        val writeChars = candidates.filter { it.properties.write || it.properties.writeWithoutResponse }.sortedBy { rank(it) { k -> k.third } }
        if (notifyChars.isEmpty()) throw ObdException("Kein Notify-Kanal gefunden – ist das ein BLE-OBD-Adapter?")
        if (writeChars.isEmpty()) throw ObdException("Kein Schreib-Kanal gefunden")

        // Auf allen Notify-Kanälen mithören und warten, bis iOS das Abo bestätigt
        val subscribed = notifyChars.associateWith { CompletableDeferred<Unit>() }
        notifyChars.forEach { c ->
            observers += scope.launch {
                try {
                    peripheral.observe(c, onSubscription = { subscribed.getValue(c).complete(Unit) }).collect { data ->
                        val p = probe
                        if (p != null) {
                            log("  ← ${short(uuid(c))}: ${preview(data)}")
                            p.trySend(data)
                        } else {
                            bytes.trySend(data)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    log("  Mithören auf ${short(uuid(c))} fehlgeschlagen: ${e.message}")
                }
            }
        }
        withTimeoutOrNull(5_000) { subscribed.values.forEach { it.await() } }
        subscribed.forEach { (c, d) ->
            log(if (d.isCompleted) "Mithören aktiv: ${short(uuid(c))}${if (c !in candidates) " (nur mithören)" else ""}" else "⚠ Mithören auf ${short(uuid(c))} nicht bestätigt")
        }
        // Sofort loslegen, ohne Wartezeit: Car Scanner schickt „ATZ“ direkt nach dem Abo, und der Carly-Adapter
        // antwortet darauf innerhalb einer Sekunde. Trennt ein Adapter beim Neustart, wird unten neu verbunden.
        val probes = listOf("ATZ" to 3_000L, "ATI" to 2_000L, "ATE0" to 2_000L)
        probes.forEach { ReadOnlyGuard.check(it.first) }
        val p = Channel<ByteArray>(Channel.UNLIMITED)
        probe = p
        var found = false
        var reconnected = false
        search@ for (w in writeChars) {
            // Erst „mit Bestätigung“ (wie Car Scanner), dann „ohne“
            val types = buildList {
                if (w.properties.write) add(WriteType.WithResponse)
                if (w.properties.writeWithoutResponse) add(WriteType.WithoutResponse)
            }
            // Erst Standard-Zeilenende „\r“, dann „\r\n“ (ohne zweiten Neustart)
            val variants = buildList {
                for (t in types) probes.forEach { add(Triple(t, it, false)) }
                for (t in types) probes.filter { it.first != "ATZ" }.forEach { add(Triple(t, it, true)) }
            }
            for ((t, pr, withLf) in variants) {
                val (cmd, timeout) = pr
                if (peripheral.state.value is State.Disconnected) {
                    if (reconnected) {
                        log("⚠ Adapter hat die Verbindung erneut getrennt – Suche abgebrochen")
                        break@search
                    }
                    reconnected = true
                    log("Adapter hat getrennt (vermutlich Neustart nach ATZ) – verbinde neu …")
                    val ok = withTimeoutOrNull(15_000) { runCatching { peripheral.connect() }.isSuccess } == true
                    if (!ok) { log("⚠ Neu verbinden fehlgeschlagen"); break@search }
                    delay(1_500) // Mithören wird von Kable automatisch neu eingerichtet
                }
                if (reconnected && cmd == "ATZ") continue // kein zweiter Neustart
                while (p.tryReceive().isSuccess) { /* leeren */ }
                log("→ $cmd${if (withLf) "\\r\\n" else ""} über ${short(uuid(w))} (${if (t == WriteType.WithResponse) "mit" else "ohne"} Bestätigung)")
                val sent = runCatching { peripheral.write(w, "$cmd${if (withLf) "\r\n" else "\r"}".encodeToByteArray(), t) }
                if (sent.isFailure) { log("  Schreiben fehlgeschlagen: ${sent.exceptionOrNull()?.message}"); continue }
                val answer = withTimeoutOrNull(timeout) { p.receive() }
                if (answer == null) { log("  keine Antwort"); continue }
                writeChar = w
                writeType = t
                crlf = withLf
                found = true
                // Rest der Antwort abwarten, dann verwerfen
                withTimeoutOrNull(2_000) { while (true) { if (p.receive().decodeToString().contains('>')) break } }
                break@search
            }
        }
        probe = null
        if (peripheral.state.value is State.Disconnected) {
            throw ObdException("Der Adapter hat die Bluetooth-Verbindung getrennt. Ist eine andere App (Carly, Car Scanner) " +
                "noch mit ihm verbunden? Bitte ganz schließen und erneut verbinden.")
        }
        if (!found) {
            log("⚠ Keine Antwort auf keinem Kanal und keiner Schreibart.")
            throw ObdException(
                "$name antwortet nicht auf ELM327-Befehle, obwohl die Bluetooth-Verbindung steht. " +
                    "Andere OBD-Apps (Carly, Car Scanner) ganz schließen und die Zündung einschalten. " +
                    "Bleibt er stumm, ist er vermutlich auf die eigene App des Herstellers beschränkt " +
                    "(wird bei manchen Carly-Adaptern berichtet). Sicher kompatibel sind z. B. vLinker MC+, OBDLink CX oder Vgate iCar Pro BLE."
            )
        }
        log("Kanal gefunden: ${short(uuid(writeChar!!))} (${if (writeType == WriteType.WithResponse) "mit" else "ohne"} Bestätigung" +
            "${if (crlf) ", Zeilenende \\r\\n" else ""})")
    }

    override suspend fun write(data: ByteArray) {
        val c = writeChar ?: throw ObdException("Nicht verbunden")
        val payload = if (crlf && data.isNotEmpty() && data.last() == '\r'.code.toByte()) data + '\n'.code.toByte() else data
        // BLE-Pakete klein halten (Standard-MTU 23 → 20 Byte Nutzlast)
        payload.toList().chunked(20).forEach { peripheral.write(c, it.toByteArray(), writeType) }
    }

    override suspend fun awaitClosed() {
        peripheral.state.first { it is State.Disconnected }
    }

    override suspend fun close() {
        observers.forEach { it.cancel() }
        runCatching { peripheral.disconnect() }
        scope.cancel()
    }

    private fun uuid(c: DiscoveredCharacteristic) = c.characteristicUuid.toString().lowercase()
    private fun svc(c: DiscoveredCharacteristic) = c.serviceUuid.toString().lowercase()

    /** 16-Bit-UUIDs kurz („FFF1“), andere mit den ersten 8 Zeichen. */
    private fun short(u: String): String {
        val l = u.lowercase()
        return if (l.startsWith("0000") && l.endsWith("-0000-1000-8000-00805f9b34fb")) l.substring(4, 8).uppercase() else l.take(8)
    }

    private fun props(c: DiscoveredCharacteristic) = buildList {
        if (c.properties.read) add("lesen")
        if (c.properties.write) add("schreiben")
        if (c.properties.writeWithoutResponse) add("schreiben o. B.")
        if (c.properties.notify) add("notify")
        if (c.properties.indicate) add("indicate")
    }.joinToString(", ")

    /** Lesbarer Text, sonst Hex. */
    private fun preview(data: ByteArray): String {
        val text = data.decodeToString()
        val printable = text.all { it == '\r' || it == '\n' || it == '>' || it.code in 32..126 }
        return if (printable) "\"" + text.replace("\r", "\\r").replace("\n", "\\n").take(60) + "\""
        else data.take(24).joinToString(" ") { (it.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') } +
            if (data.size > 24) " … (${data.size} Byte)" else ""
    }
}

class BleDiscovery : AdapterDiscovery {
    override val label = "Bluetooth"
    override fun scan(): Flow<DiscoveredAdapter> =
        Scanner().advertisements.map { adv ->
            val name = adv.name ?: adv.peripheralName ?: "Unbekannt (${adv.identifier.toString().take(8)})"
            DiscoveredAdapter(
                id = adv.identifier.toString(),
                name = name,
                kind = AdapterKind.BLE,
                // 127 heißt bei iOS „unbekannt“
                rssi = adv.rssi.takeIf { it < 0 },
                createTransport = { bleTransport(adv.identifier.toString(), name) { Peripheral(adv) } },
            )
        }
}

actual fun platformDiscovery(): AdapterDiscovery? = mobileDiscovery()

/** iPhone: nur Bluetooth LE; Android: Bluetooth LE und klassisches Bluetooth (SPP). */
internal expect fun mobileDiscovery(): AdapterDiscovery

/** Gemerkter Adapter, der kein BLE ist (Android: klassisches Bluetooth). null = geht hier nicht. */
internal expect fun otherReconnect(adapter: RememberedAdapter): ObdTransport?

/**
 * Gemerkten BLE-Adapter direkt ansprechen, ohne Suche. Auf dem iPhone bleibt der Verbindungswunsch
 * beim System liegen, bis der Adapter erreichbar ist (auch wenn die App im Hintergrund ist).
 */
actual fun reconnectTransport(adapter: RememberedAdapter): ObdTransport? =
    if (adapter.kind == AdapterKind.BLE) bleTransport(adapter.id, adapter.name) { Peripheral(adapter.id.toIdentifier()) } else otherReconnect(adapter)

/** iPhone: eigene CoreBluetooth-Anbindung ([IosBleTransport]); Android: Kable ([BleTransport]). */
internal expect fun bleTransport(id: String, name: String, kable: () -> Peripheral): ObdTransport
