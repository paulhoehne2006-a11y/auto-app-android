@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.autoapp.obd

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.CBCentralManager
import platform.CoreBluetooth.CBCentralManagerDelegateProtocol
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBCharacteristicWriteWithResponse
import platform.CoreBluetooth.CBCharacteristicWriteWithoutResponse
import platform.CoreBluetooth.CBManagerStatePoweredOn
import platform.CoreBluetooth.CBManagerStatePoweredOff
import platform.CoreBluetooth.CBManagerStateUnauthorized
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBPeripheralDelegateProtocol
import platform.CoreBluetooth.CBService
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSUUID
import platform.Foundation.dataWithBytes
import platform.darwin.NSObject
import platform.posix.memcpy

/**
 * ELM327 über Bluetooth LE, direkt mit Apples CoreBluetooth (ohne Kable).
 * Grund: Mit Kable kamen beim Carly-Adapter nie Antworten an (auch Lesezugriffe hingen),
 * obwohl derselbe Adapter in Car Scanner sofort antwortet. Ablauf wie Car Scanner:
 * verbinden, Dienste suchen, auf dem Datenkanal mithören, sofort „ATZ“ mit Bestätigung.
 */
class IosBleTransport(private val id: String, private val name: String) : ObdTransport {
    override val description = "Bluetooth LE · $name"
    private val bytes = Channel<ByteArray>(Channel.UNLIMITED)
    override val incoming: Flow<ByteArray> = bytes.receiveAsFlow()
    private var log: (String) -> Unit = {}
    override fun setLogger(log: (String) -> Unit) { this.log = log }

    private var central: CBCentralManager? = null
    private var peripheral: CBPeripheral? = null
    private var writeChar: CBCharacteristic? = null
    private var withResponse = true
    private var crlf = false

    @kotlin.concurrent.Volatile private var probe: Channel<ByteArray>? = null
    @kotlin.concurrent.Volatile private var closed = CompletableDeferred<Unit>()

    // Rückmeldungen von CoreBluetooth
    private val powered = CompletableDeferred<Long>()
    @kotlin.concurrent.Volatile private var connected = CompletableDeferred<Unit>()
    @kotlin.concurrent.Volatile private var servicesFound = CompletableDeferred<NSError?>()
    private val charsFound = Channel<String>(Channel.UNLIMITED)
    private val notifyState = Channel<Pair<String, NSError?>>(Channel.UNLIMITED)
    private val writeAcks = Channel<NSError?>(Channel.UNLIMITED)
    private val found = Channel<CBPeripheral>(Channel.UNLIMITED)
    private val started = kotlin.time.TimeSource.Monotonic.markNow()

    private val centralDelegate = object : NSObject(), CBCentralManagerDelegateProtocol {
        override fun centralManagerDidUpdateState(central: CBCentralManager) {
            if (central.state != 1L /* Resetting */) powered.complete(central.state)
        }

        override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) {
            connected.complete(Unit)
        }

        @ObjCSignatureOverride
        override fun centralManager(central: CBCentralManager, didFailToConnectPeripheral: CBPeripheral, error: NSError?) {
            connected.completeExceptionally(ObdException("Verbinden fehlgeschlagen: ${error?.localizedDescription ?: "unbekannt"}"))
        }

        @ObjCSignatureOverride
        override fun centralManager(central: CBCentralManager, didDisconnectPeripheral: CBPeripheral, error: NSError?) {
            log("⚠ Bluetooth getrennt nach ${started.elapsedNow().inWholeMilliseconds} ms (${error?.localizedDescription ?: "ohne Grund"})")
            closed.complete(Unit)
        }

        override fun centralManager(
            central: CBCentralManager,
            didDiscoverPeripheral: CBPeripheral,
            advertisementData: Map<Any?, *>,
            RSSI: NSNumber,
        ) {
            if (didDiscoverPeripheral.identifier.UUIDString.equals(id, ignoreCase = true) || didDiscoverPeripheral.name == name) {
                found.trySend(didDiscoverPeripheral)
            }
        }
    }

    private val peripheralDelegate = object : NSObject(), CBPeripheralDelegateProtocol {
        override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
            servicesFound.complete(didDiscoverServices)
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didDiscoverCharacteristicsForService: CBService, error: NSError?) {
            charsFound.trySend(full(didDiscoverCharacteristicsForService.UUID.UUIDString))
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didUpdateNotificationStateForCharacteristic: CBCharacteristic, error: NSError?) {
            notifyState.trySend(key(didUpdateNotificationStateForCharacteristic) to error)
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didWriteValueForCharacteristic: CBCharacteristic, error: NSError?) {
            writeAcks.trySend(error)
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didUpdateValueForCharacteristic: CBCharacteristic, error: NSError?) {
            val data = didUpdateValueForCharacteristic.value?.toByteArray() ?: return
            if (data.isEmpty()) return
            val p = probe
            if (p != null) {
                log("  ← ${short(full(didUpdateValueForCharacteristic.UUID.UUIDString))}: ${preview(data)}")
                p.trySend(data)
            } else {
                bytes.trySend(data)
            }
        }
    }

    override suspend fun open() {
        val c = withContext(Dispatchers.Main) { CBCentralManager(centralDelegate, null) }
        central = c
        val state = withTimeoutOrNull(10_000) { powered.await() }
        when (state) {
            CBManagerStatePoweredOn -> {}
            CBManagerStatePoweredOff -> throw ObdException("Bluetooth ist ausgeschaltet.")
            CBManagerStateUnauthorized -> throw ObdException("Die App darf Bluetooth nicht nutzen (Einstellungen → Auto App → Bluetooth).")
            else -> throw ObdException("Bluetooth ist nicht bereit (Status $state).")
        }
        val p = findPeripheral(c)
        peripheral = p
        p.delegate = peripheralDelegate
        // Verbinden darf warten (iPhone: bis der Adapter im Auto aufwacht), die Kanalsuche danach höchstens 90 s
        connect(c, p)
        withTimeoutOrNull(90_000) { setupAndProbe(c, p) } ?: run {
            withContext(Dispatchers.Main) { c.cancelPeripheralConnection(p) }
            throw ObdException("Der Adapter reagiert nicht (Zeitüberschreitung beim Verbinden). Details in der Konsole.")
        }
    }

    private suspend fun findPeripheral(c: CBCentralManager): CBPeripheral {
        val known = withContext(Dispatchers.Main) {
            NSUUID(uUIDString = id).let { c.retrievePeripheralsWithIdentifiers(listOf(it)) }
        }.filterIsInstance<CBPeripheral>().firstOrNull()
        if (known != null) return known
        log("Suche $name …")
        withContext(Dispatchers.Main) { c.scanForPeripheralsWithServices(null, null) }
        try {
            return withTimeoutOrNull(30_000) { found.receive() } ?: throw ObdException("$name nicht gefunden. Ist der Adapter eingesteckt?")
        } finally {
            withContext(Dispatchers.Main) { c.stopScan() }
        }
    }

    private suspend fun connect(c: CBCentralManager, p: CBPeripheral) {
        connected = CompletableDeferred()
        closed = CompletableDeferred()
        withContext(Dispatchers.Main) { c.connectPeripheral(p, null) }
        try {
            connected.await()
        } catch (e: CancellationException) {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) { c.cancelPeripheralConnection(p) }
            throw e
        }
    }

    /** Dienste und Kanäle suchen, mithören. Liefert die Kanäle (mithören, schreiben). */
    private suspend fun discover(p: CBPeripheral): Pair<List<CBCharacteristic>, List<CBCharacteristic>> {
        servicesFound = CompletableDeferred()
        withContext(Dispatchers.Main) { p.discoverServices(null) }
        servicesFound.await()?.let { throw ObdException("Dienste nicht lesbar: ${it.localizedDescription}") }
        val services = p.services.orEmpty().filterIsInstance<CBService>()
        if (services.isEmpty()) throw ObdException("Keine BLE-Dienste gefunden")
        while (charsFound.tryReceive().isSuccess) { /* leeren */ }
        withContext(Dispatchers.Main) { services.forEach { p.discoverCharacteristics(null, it) } }
        repeat(services.size) { withTimeoutOrNull(5_000) { charsFound.receive() } }

        val chars = services.flatMap { s -> s.characteristics.orEmpty().filterIsInstance<CBCharacteristic>() }
        // Nie anfassen: Standarddienste und Firmware-Update-Dienste (TI OAD f000ffc0, Nordic DFU)
        val excluded = listOf("00001800", "00001801", "0000180a", "0000180f", "f000ffc0", "0000fe59", "00001530")
        val candidates = chars.filterNot { c -> excluded.any { svc(c).startsWith(it) } }
        val known = listOf(
            Triple("0000fff0", "0000fff1", "0000fff2"),
            Triple("0000ffe0", "0000ffe1", "0000ffe1"),
            Triple("000018f0", "00002af0", "00002af1"),
            Triple("e7810a71", "bef8d6c9", "bef8d6c9"),
        )
        fun rank(c: CBCharacteristic, pick: (Triple<String, String, String>) -> String): Int {
            val i = known.indexOfFirst { svc(c).startsWith(it.first) && uuid(c).startsWith(pick(it)) }
            return if (i >= 0) i else known.size
        }
        val notifyChars = candidates.filter { has(it, NOTIFY) || has(it, INDICATE) }.sortedBy { rank(it) { k -> k.second } }
        val writeChars = candidates.filter { has(it, WRITE) || has(it, WRITE_NR) }.sortedBy { rank(it) { k -> k.third } }
        return notifyChars to writeChars
    }

    private suspend fun subscribe(p: CBPeripheral, notifyChars: List<CBCharacteristic>) {
        while (notifyState.tryReceive().isSuccess) { /* leeren */ }
        withContext(Dispatchers.Main) { notifyChars.forEach { p.setNotifyValue(true, it) } }
        val confirmed = mutableMapOf<String, NSError?>()
        withTimeoutOrNull(5_000) { while (confirmed.size < notifyChars.size) notifyState.receive().let { confirmed[it.first] = it.second } }
        notifyChars.forEach { c ->
            val k = key(c)
            log(
                when {
                    k !in confirmed -> "⚠ Mithören auf ${short(uuid(c))} nicht bestätigt"
                    confirmed[k] != null -> "⚠ Mithören auf ${short(uuid(c))} fehlgeschlagen: ${confirmed[k]?.localizedDescription}"
                    else -> "Mithören aktiv: ${short(uuid(c))}"
                }
            )
        }
    }

    private suspend fun setupAndProbe(c: CBCentralManager, p: CBPeripheral) {
        log("BLE verbunden: $name (Apple Bluetooth)")
        var (notifyChars, writeChars) = discover(p)
        p.services.orEmpty().filterIsInstance<CBService>().forEach { s ->
            log("Dienst ${short(full(s.UUID.UUIDString))}")
            s.characteristics.orEmpty().filterIsInstance<CBCharacteristic>().forEach { ch -> log("  Kanal ${short(uuid(ch))} [${props(ch)}]") }
        }
        if (notifyChars.isEmpty()) throw ObdException("Kein Notify-Kanal gefunden – ist das ein BLE-OBD-Adapter?")
        if (writeChars.isEmpty()) throw ObdException("Kein Schreib-Kanal gefunden")
        subscribe(p, notifyChars)

        // Wie Car Scanner: sofort „ATZ“ mit Bestätigung; danach harmlose Abfragen und andere Varianten
        val probes = listOf("ATZ" to 3_000L, "ATI" to 2_000L, "ATE0" to 2_000L)
        probes.forEach { ReadOnlyGuard.check(it.first) }
        val ch = Channel<ByteArray>(Channel.UNLIMITED)
        probe = ch
        var ok = false
        var reconnected = false
        try {
            search@ for (w in writeChars) {
                val types = buildList {
                    if (has(w, WRITE)) add(true)
                    if (has(w, WRITE_NR)) add(false)
                }
                val variants = buildList {
                    for (t in types) probes.forEach { add(Triple(t, it, false)) }
                    for (t in types) probes.filter { it.first != "ATZ" }.forEach { add(Triple(t, it, true)) }
                }
                var target = w
                for ((resp, pr, withLf) in variants) {
                    val (cmd, timeout) = pr
                    if (closed.isCompleted) {
                        if (reconnected) { log("⚠ Adapter hat die Verbindung erneut getrennt – Suche abgebrochen"); break@search }
                        reconnected = true
                        log("Adapter hat getrennt (vermutlich Neustart nach ATZ) – verbinde neu …")
                        if (withTimeoutOrNull(15_000) { connect(c, p) } == null) { log("⚠ Neu verbinden fehlgeschlagen"); break@search }
                        val again = discover(p)
                        subscribe(p, again.first)
                        target = again.second.firstOrNull { uuid(it) == uuid(w) } ?: break@search
                    }
                    if (reconnected && cmd == "ATZ") continue
                    while (ch.tryReceive().isSuccess) { /* leeren */ }
                    log("→ $cmd${if (withLf) "\\r\\n" else ""} über ${short(uuid(target))} (${if (resp) "mit" else "ohne"} Bestätigung)")
                    val err = send(p, target, "$cmd${if (withLf) "\r\n" else "\r"}".encodeToByteArray(), resp)
                    if (err != null) { log("  Schreiben fehlgeschlagen: $err"); continue }
                    val answer = withTimeoutOrNull(timeout) { ch.receive() }
                    if (answer == null) { log("  keine Antwort"); continue }
                    writeChar = target
                    withResponse = resp
                    crlf = withLf
                    ok = true
                    // Rest der Antwort abwarten, dann verwerfen
                    if (!answer.decodeToString().contains('>')) {
                        withTimeoutOrNull(2_000) { while (true) { if (ch.receive().decodeToString().contains('>')) break } }
                    }
                    break@search
                }
            }
        } finally {
            probe = null
        }
        if (closed.isCompleted) {
            throw ObdException("Der Adapter hat die Bluetooth-Verbindung getrennt. Ist eine andere App (Carly, Car Scanner) " +
                "noch mit ihm verbunden? Bitte ganz schließen und erneut verbinden.")
        }
        if (!ok) {
            log("⚠ Keine Antwort auf keinem Kanal und keiner Schreibart.")
            throw ObdException(
                "$name antwortet nicht auf ELM327-Befehle, obwohl die Bluetooth-Verbindung steht. " +
                    "Andere OBD-Apps (Carly, Car Scanner) ganz schließen, Adapter kurz ausstecken und die Zündung einschalten."
            )
        }
        log("Kanal gefunden: ${short(uuid(writeChar!!))} (${if (withResponse) "mit" else "ohne"} Bestätigung" +
            "${if (crlf) ", Zeilenende \\r\\n" else ""})")
    }

    /** Schreibt in 20-Byte-Stücken; mit Bestätigung wird auf die Quittung gewartet. Liefert eine Fehlermeldung oder null. */
    private suspend fun send(p: CBPeripheral, c: CBCharacteristic, data: ByteArray, resp: Boolean): String? {
        for (chunk in data.toList().chunked(20)) {
            while (writeAcks.tryReceive().isSuccess) { /* leeren */ }
            val ns = chunk.toByteArray().toNSData()
            withContext(Dispatchers.Main) {
                p.writeValue(ns, c, if (resp) CBCharacteristicWriteWithResponse else CBCharacteristicWriteWithoutResponse)
            }
            if (resp) {
                val ack = withTimeoutOrNull(5_000) { writeAcks.receive() ?: NO_ERROR }
                    ?: return "keine Schreibbestätigung"
                if (ack !== NO_ERROR) return (ack as NSError).localizedDescription
            }
        }
        return null
    }

    override suspend fun write(data: ByteArray) {
        val p = peripheral ?: throw ObdException("Nicht verbunden")
        val c = writeChar ?: throw ObdException("Nicht verbunden")
        val payload = if (crlf && data.isNotEmpty() && data.last() == '\r'.code.toByte()) data + '\n'.code.toByte() else data
        send(p, c, payload, withResponse)?.let { throw ObdException("Senden fehlgeschlagen: $it") }
    }

    override suspend fun awaitClosed() { closed.await() }

    override suspend fun close() {
        val c = central ?: return
        val p = peripheral ?: return
        runCatching { withContext(Dispatchers.Main) { c.cancelPeripheralConnection(p) } }
    }

    private fun key(c: CBCharacteristic) = "${svc(c)}/${uuid(c)}"
    private fun uuid(c: CBCharacteristic) = full(c.UUID.UUIDString)
    private fun svc(c: CBCharacteristic) = full(c.service?.UUID?.UUIDString ?: "")

    /** CoreBluetooth liefert kurze UUIDs („FFE1“) – auf die lange Form bringen, klein geschrieben. */
    private fun full(u: String): String {
        val l = u.lowercase()
        return when (l.length) {
            4 -> "0000$l-0000-1000-8000-00805f9b34fb"
            8 -> "$l-0000-1000-8000-00805f9b34fb"
            else -> l
        }
    }

    private fun short(u: String): String {
        val l = u.lowercase()
        return if (l.startsWith("0000") && l.endsWith("-0000-1000-8000-00805f9b34fb")) l.substring(4, 8).uppercase() else l.take(8)
    }

    private fun has(c: CBCharacteristic, flag: ULong) = (c.properties and flag) != 0uL

    private fun props(c: CBCharacteristic) = buildList {
        if (has(c, READ)) add("lesen")
        if (has(c, WRITE)) add("schreiben")
        if (has(c, WRITE_NR)) add("schreiben o. B.")
        if (has(c, NOTIFY)) add("notify")
        if (has(c, INDICATE)) add("indicate")
    }.joinToString(", ")

    private fun preview(data: ByteArray): String {
        val text = data.decodeToString()
        val printable = text.all { it == '\r' || it == '\n' || it == '>' || it.code in 32..126 }
        return if (printable) "\"" + text.replace("\r", "\\r").replace("\n", "\\n").take(60) + "\""
        else data.take(24).joinToString(" ") { (it.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') } +
            if (data.size > 24) " … (${data.size} Byte)" else ""
    }

    private companion object {
        const val READ = 0x02uL
        const val WRITE_NR = 0x04uL
        const val WRITE = 0x08uL
        const val NOTIFY = 0x10uL
        const val INDICATE = 0x20uL
        val NO_ERROR = Any()
    }
}

private fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    if (n == 0) return ByteArray(0)
    return ByteArray(n).apply { usePinned { memcpy(it.addressOf(0), bytes, length) } }
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), size.toULong()) }
