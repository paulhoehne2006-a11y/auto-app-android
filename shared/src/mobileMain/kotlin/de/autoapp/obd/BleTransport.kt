@file:OptIn(ExperimentalUuidApi::class)

package de.autoapp.obd

import kotlin.uuid.ExperimentalUuidApi
import com.juul.kable.Advertisement
import com.juul.kable.DiscoveredCharacteristic
import com.juul.kable.Peripheral
import com.juul.kable.Scanner
import com.juul.kable.State
import com.juul.kable.toIdentifier
import com.juul.kable.WriteType
import com.juul.kable.indicate
import com.juul.kable.notify
import com.juul.kable.write
import com.juul.kable.writeWithoutResponse
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * ELM327 über Bluetooth LE (z. B. Vgate iCar Pro 2S, vLinker, Carly).
 * Die meisten Adapter haben einen Notify- und einen Write-Kanal, die UUIDs sind je Hersteller
 * verschieden. Bekannte Kombinationen werden bevorzugt, sonst wird automatisch gesucht.
 */
class BleTransport(private val peripheral: Peripheral, name: String) : ObdTransport {
    override val description = "Bluetooth LE · $name"
    private val bytes = Channel<ByteArray>(Channel.UNLIMITED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var observeJob: Job? = null
    private var writeChar: DiscoveredCharacteristic? = null
    private var writeType = WriteType.WithResponse

    override val incoming: Flow<ByteArray> = bytes.receiveAsFlow()

    override suspend fun open() {
        peripheral.connect()
        val services = peripheral.services.value ?: throw ObdException("Keine BLE-Dienste gefunden")
        val chars = services.flatMap { it.characteristics }

        fun uuid(c: DiscoveredCharacteristic) = c.characteristicUuid.toString().lowercase()
        fun svc(c: DiscoveredCharacteristic) = c.serviceUuid.toString().lowercase()

        // Bevorzugte Paare (Service-Präfix, Notify, Write)
        val known = listOf(
            Triple("0000fff0", "0000fff1", "0000fff2"),
            Triple("0000ffe0", "0000ffe1", "0000ffe1"),
            Triple("000018f0", "00002af0", "00002af1"),
            Triple("e7810a71", "bef8d6c9", "bef8d6c9"),
        )
        var notifyC: DiscoveredCharacteristic? = null
        var writeC: DiscoveredCharacteristic? = null
        for ((s, n, w) in known) {
            val inSvc = chars.filter { svc(it).startsWith(s) }
            val nc = inSvc.firstOrNull { uuid(it).startsWith(n) && (it.properties.notify || it.properties.indicate) }
            val wc = inSvc.firstOrNull { uuid(it).startsWith(w) && (it.properties.write || it.properties.writeWithoutResponse) }
            if (nc != null && wc != null) { notifyC = nc; writeC = wc; break }
        }
        if (notifyC == null || writeC == null) {
            // Generisch: erster Dienst (außer Standarddiensten 18xx GAP/GATT/Geräteinfo) mit Notify + Write
            val standard = listOf("00001800", "00001801", "0000180a", "0000180f")
            val candidates = chars.filterNot { c -> standard.any { svc(c).startsWith(it) } }
            notifyC = candidates.firstOrNull { it.properties.notify || it.properties.indicate }
            writeC = candidates.firstOrNull { svc(it) == notifyC?.let(::svc) && (it.properties.write || it.properties.writeWithoutResponse) }
                ?: candidates.firstOrNull { it.properties.write || it.properties.writeWithoutResponse }
        }
        val nc = notifyC ?: throw ObdException("Kein Notify-Kanal gefunden – ist das ein BLE-OBD-Adapter?")
        val wc = writeC ?: throw ObdException("Kein Schreib-Kanal gefunden")
        writeChar = wc
        writeType = if (wc.properties.writeWithoutResponse) WriteType.WithoutResponse else WriteType.WithResponse
        observeJob = scope.launch { peripheral.observe(nc).collect { bytes.trySend(it) } }
    }

    override suspend fun write(data: ByteArray) {
        val c = writeChar ?: throw ObdException("Nicht verbunden")
        // BLE-Pakete klein halten (Standard-MTU 23 → 20 Byte Nutzlast)
        data.toList().chunked(20).forEach { peripheral.write(c, it.toByteArray(), writeType) }
    }

    override suspend fun awaitClosed() {
        peripheral.state.first { it is State.Disconnected }
    }

    override suspend fun close() {
        observeJob?.cancel()
        runCatching { peripheral.disconnect() }
        scope.cancel()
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
                rssi = adv.rssi,
                createTransport = { BleTransport(Peripheral(adv), name) },
            )
        }
}

actual fun platformDiscovery(): AdapterDiscovery? = BleDiscovery()

/**
 * Gemerkten BLE-Adapter direkt ansprechen, ohne Suche. Auf dem iPhone bleibt der Verbindungswunsch
 * beim System liegen, bis der Adapter erreichbar ist (auch wenn die App im Hintergrund ist).
 */
actual fun reconnectTransport(adapter: RememberedAdapter): ObdTransport? =
    if (adapter.kind == AdapterKind.BLE) BleTransport(Peripheral(adapter.id.toIdentifier()), adapter.name) else null
