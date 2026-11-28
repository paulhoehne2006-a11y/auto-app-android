package de.autoapp.obd

import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.Socket
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout
import kotlin.math.PI
import kotlin.math.sin
import kotlin.time.TimeSource

/** WLAN-Adapter (z. B. Vgate iCar 2 WiFi): meist 192.168.0.10:35000. */
class TcpTransport(private val host: String, private val port: Int) : ObdTransport {
    override val description = "WLAN $host:$port"
    private var selector: SelectorManager? = null
    private var socket: Socket? = null
    private var input: ByteReadChannel? = null
    private var output: ByteWriteChannel? = null

    override suspend fun open() {
        val sel = SelectorManager(Dispatchers.IO)
        selector = sel
        val s = withTimeout(8000) { aSocket(sel).tcp().connect(host, port) }
        socket = s
        input = s.openReadChannel()
        output = s.openWriteChannel(autoFlush = true)
    }

    override suspend fun write(data: ByteArray) {
        val out = output ?: throw ObdException("Nicht verbunden")
        out.writeFully(data)
    }

    override val incoming: Flow<ByteArray> = flow {
        val inp = input ?: throw ObdException("Nicht verbunden")
        val buf = ByteArray(512)
        while (!inp.isClosedForRead) {
            val n = inp.readAvailable(buf)
            if (n > 0) emit(buf.copyOf(n)) else if (n < 0) break
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun close() {
        runCatching { socket?.close() }
        runCatching { selector?.close() }
    }
}

/**
 * Simulierter ELM327 mit einem fahrenden Golf. Für den iOS-Simulator (der kein Bluetooth hat)
 * und zum Testen ohne Auto. Alle Werte sind Beispielwerte.
 */
class DemoTransport : ObdTransport {
    override val description = "Demo (Beispielwerte)"
    private val out = Channel<ByteArray>(Channel.UNLIMITED)
    private val start = TimeSource.Monotonic.markNow()
    private var echo = true

    override suspend fun open() {}

    override val incoming: Flow<ByteArray> = out.consumeAsFlow()

    override suspend fun write(data: ByteArray) {
        val cmd = data.decodeToString().trim().uppercase().replace(" ", "")
        delay(40) // Adapter-Latenz
        val reply = answer(cmd)
        val text = (if (echo) "$cmd\r" else "") + reply + "\r\r>"
        if (cmd == "ATE0") echo = false
        out.send(text.encodeToByteArray())
    }

    private fun t(): Double = start.elapsedNow().inWholeMilliseconds / 1000.0

    private fun hex(vararg b: Int) = b.joinToString("") { (it and 0xFF).toString(16).uppercase().padStart(2, '0') }

    private fun answer(cmd: String): String {
        val time = t()
        val drive = (sin(time * 2 * PI / 40) + 1) / 2 // 0..1, Zyklus 40 s
        val speed = (drive * 110).toInt()
        val rpm = (850 + drive * 2200 + sin(time * 3) * 80).toInt()
        val coolant = minOf(90.0, 20 + time * 1.5).toInt()
        return when {
            cmd == "ATZ" -> "\r\rELM327 v1.5 (Demo)"
            cmd == "ATI" -> "ELM327 v1.5 (Demo)"
            cmd == "ATRV" -> "${((138 + (sin(time) * 3)).toInt() / 10.0)}V"
            cmd == "ATDP" -> "AUTO, ISO 15765-4 (CAN 11/500)"
            cmd == "ATDPN" -> "A6"
            cmd.startsWith("AT") -> "OK"
            cmd == "0100" -> "SEARCHING...\r" + "4100" + hex(0xBE, 0x3F, 0xA8, 0x13)
            cmd == "0120" -> "4120" + hex(0x80, 0x07, 0xF0, 0x19)
            cmd == "0140" -> "4140" + hex(0x7A, 0xDC, 0x80, 0x00)
            cmd == "0104" -> "4104" + hex((20 + drive * 60).toInt() * 255 / 100)
            cmd == "0105" -> "4105" + hex(coolant + 40)
            cmd == "010B" -> "410B" + hex((100 + drive * 120).toInt())
            cmd == "010C" -> "410C" + hex((rpm * 4) shr 8, (rpm * 4) and 0xFF)
            cmd == "010D" -> "410D" + hex(speed)
            cmd == "010F" -> "410F" + hex(18 + 40)
            cmd == "0110" -> (((8 + drive * 60) * 100).toInt()).let { "4110" + hex(it shr 8, it and 0xFF) }
            cmd == "0111" -> "4111" + hex((drive * 80).toInt() * 255 / 100)
            cmd == "012F" -> "NO DATA" // wie beim Golf 7 von 2013 erwartet
            cmd == "0133" -> "4133" + hex(98)
            cmd == "0142" -> (14100 + (sin(time) * 200).toInt()).let { "4142" + hex(it shr 8, it and 0xFF) }
            cmd == "0146" -> "4146" + hex(8 + 40)
            cmd == "0101" -> "4101" + hex(0x81, 0x07, 0x65, 0x04) // MIL an, 1 Fehler
            cmd == "03" -> "43010401" // 1 Code: P0401 (AGR-Durchfluss zu gering)
            cmd == "07" -> "4700"
            cmd == "0A" -> "4A00"
            cmd == "0902" -> "014\r0:490201575657\r1:5A5A5A41555A44\r2:57303132333435" // Beispiel-VIN
            else -> "NO DATA"
        }
    }

    override suspend fun close() { out.close() }
}

