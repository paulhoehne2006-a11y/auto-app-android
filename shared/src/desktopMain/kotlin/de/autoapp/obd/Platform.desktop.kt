package de.autoapp.obd

import com.fazecast.jSerialComm.SerialPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

actual val platformHint: String =
    "Windows: Klassischen Bluetooth-Adapter zuerst in den Windows-Einstellungen koppeln (PIN meist 1234 oder 0000). " +
        "Er erscheint dann als COM-Port. USB-Adapter ebenso. WLAN-Adapter gehen direkt."

/** Serieller Port: gekoppelter Bluetooth-SPP-Adapter unter Windows oder USB-ELM327. */
class SerialTransport(private val portName: String, private val baud: Int = 38400) : ObdTransport {
    override val description = "COM-Port $portName"
    private var port: SerialPort? = null

    override suspend fun open() = withContext(Dispatchers.IO) {
        val p = SerialPort.getCommPort(portName)
        p.setComPortParameters(baud, 8, SerialPort.ONE_STOP_BIT, SerialPort.NO_PARITY)
        p.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 200, 0)
        if (!p.openPort()) throw ObdException("Port $portName lässt sich nicht öffnen")
        port = p
    }

    override suspend fun write(data: ByteArray) = withContext(Dispatchers.IO) {
        val p = port ?: throw ObdException("Nicht verbunden")
        p.writeBytes(data, data.size)
        Unit
    }

    override val incoming: Flow<ByteArray> = flow {
        val buf = ByteArray(256)
        while (currentCoroutineContext().isActive) {
            val p = port ?: break
            val n = p.readBytes(buf, buf.size)
            if (n > 0) emit(buf.copyOf(n)) else if (n < 0) break
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun close() {
        withContext(Dispatchers.IO) { port?.closePort() }
        port = null
    }
}

class SerialDiscovery : AdapterDiscovery {
    override val label = "COM-Port"
    override fun scan(): Flow<DiscoveredAdapter> = flow {
        SerialPort.getCommPorts().forEach { p ->
            val name = "${p.systemPortName} – ${p.descriptivePortName}"
            emit(DiscoveredAdapter(p.systemPortName, name, AdapterKind.SERIAL, null) { SerialTransport(p.systemPortName) })
        }
    }.flowOn(Dispatchers.IO)
}

actual fun platformDiscovery(): AdapterDiscovery? = SerialDiscovery()

actual fun applySystemBarStyle(dark: Boolean) { /* Desktop: keine Statusleiste */ }

actual fun reconnectTransport(adapter: RememberedAdapter): ObdTransport? =
    if (adapter.kind == AdapterKind.SERIAL) SerialTransport(adapter.id) else null
