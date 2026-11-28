package de.autoapp.obd

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class ConnState { IDLE, CONNECTING, CONNECTED, ERROR }

data class LiveValue(val pid: Pid, val value: Double?, val supported: Boolean)

data class ObdUiState(
    val conn: ConnState = ConnState.IDLE,
    val adapterLabel: String = "",
    val elmVersion: String = "",
    val protocol: String = "",
    val error: String? = null,
    val scanning: Boolean = false,
    val found: List<DiscoveredAdapter> = emptyList(),
    val batteryVolts: Double? = null,
    val live: List<LiveValue> = emptyList(),
    val polling: Boolean = false,
    val dtcs: List<String>? = null,
    val milOn: Boolean? = null,
    val vin: String? = null,
    val log: List<String> = emptyList(),
)

/** Steuert Suche, Verbindung und das zyklische Auslesen. Plattformunabhängig. */
class ObdController(private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(ObdUiState())
    val state: StateFlow<ObdUiState> = _state.asStateFlow()

    val discovery: AdapterDiscovery? = platformDiscovery()

    private var elm: Elm327? = null
    private var scanJob: Job? = null
    private var pollJob: Job? = null
    private var supported: Set<Int> = emptySet()

    private fun log(line: String) = _state.update { it.copy(log = (it.log + line).takeLast(200)) }

    fun startScan() {
        val d = discovery ?: return
        scanJob?.cancel()
        _state.update { it.copy(scanning = true, found = emptyList(), error = null) }
        scanJob = scope.launch {
            try {
                withTimeoutOrNull(15_000) {
                    d.scan().collect { adapter ->
                        _state.update { s ->
                            val list = (s.found.filterNot { it.id == adapter.id } + adapter)
                                .sortedWith(compareByDescending<DiscoveredAdapter> { it.looksLikeObd }.thenBy { it.name })
                            s.copy(found = list)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(error = "Suche fehlgeschlagen: ${e.message}") }
            } finally {
                _state.update { it.copy(scanning = false) }
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        _state.update { it.copy(scanning = false) }
    }

    fun connectDemo() = connect(DemoTransport())
    fun connectWifi(host: String, port: Int) = connect(TcpTransport(host, port))
    fun connect(adapter: DiscoveredAdapter) {
        stopScan()
        connect(adapter.createTransport())
    }

    private fun connect(transport: ObdTransport) {
        scope.launch {
            disconnectInternal()
            _state.update {
                it.copy(conn = ConnState.CONNECTING, adapterLabel = transport.description, error = null,
                    dtcs = null, milOn = null, vin = null, batteryVolts = null, live = emptyList())
            }
            val e = Elm327(transport, scope).also { it.log = ::log }
            try {
                e.open()
                elm = e
                val (version, protocol) = e.initialize()
                supported = readSupportedPids(e)
                _state.update {
                    it.copy(conn = ConnState.CONNECTED, elmVersion = version, protocol = protocol,
                        live = ObdPids.LIVE.map { p -> LiveValue(p, null, supported.isEmpty() || p.code in supported) })
                }
                startPolling()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                e.close()
                elm = null
                _state.update { it.copy(conn = ConnState.ERROR, error = ex.message ?: ex.toString()) }
            }
        }
    }

    private suspend fun readSupportedPids(e: Elm327): Set<Int> {
        val result = mutableSetOf<Int>()
        for (base in listOf(0x00, 0x20, 0x40)) {
            if (base != 0 && (base) !in result) break
            val cmd = "01" + base.toString(16).uppercase().padStart(2, '0')
            val resp = runCatching { e.send(cmd, 5000) }.getOrNull() ?: break
            result += ObdParser.supportedPids(resp, base)
        }
        return result
    }

    fun startPolling() {
        val e = elm ?: return
        pollJob?.cancel()
        _state.update { it.copy(polling = true) }
        pollJob = scope.launch {
            while (isActive) {
                val volts = runCatching { ObdParser.voltage(e.send("ATRV")) }.getOrNull()
                _state.update { it.copy(batteryVolts = volts ?: it.batteryVolts) }
                for (lv in _state.value.live) {
                    if (!lv.supported) continue
                    val resp = runCatching { e.send(lv.pid.command) }.getOrNull() ?: continue
                    val data = ObdParser.mode01Data(resp, lv.pid.code)
                    val value = data?.takeIf { it.size >= lv.pid.bytes }?.let { lv.pid.formula(it) }
                    _state.update { s ->
                        s.copy(live = s.live.map {
                            if (it.pid == lv.pid) it.copy(value = value, supported = !(ObdParser.isNoData(resp) && value == null && it.value == null)) else it
                        })
                    }
                }
                delay(300)
            }
        }
    }

    fun stopPolling() {
        pollJob?.cancel()
        _state.update { it.copy(polling = false) }
    }

    /** Liest Fehlercodes (Mode 03) und MIL-Status (0101). Löscht nichts. */
    fun readDtcs() = withElm { e ->
        val status = ObdParser.mode01Data(e.send("0101"), 0x01)
        val mil = status?.getOrNull(0)?.let { it and 0x80 != 0 }
        val codes = ObdParser.dtcs(e.send("03", 5000), 0x43)
        _state.update { it.copy(dtcs = codes, milOn = mil) }
    }

    fun readVin() = withElm { e ->
        val bytes = ObdParser.hexBytes(e.send("0902", 5000))
        val idx = bytes.indexOf(0x49)
        val vin = if (idx >= 0 && bytes.size > idx + 3) {
            bytes.copyOfRange(idx + 3, bytes.size).filter { it in 0x30..0x5A }.map { it.toChar() }.joinToString("")
        } else ""
        _state.update { it.copy(vin = vin.ifEmpty { "nicht verfügbar" }) }
    }

    /** Freier Befehl für Tests, läuft ebenfalls durch den Nur-Lesen-Filter. */
    fun sendRaw(command: String) = withElm { e -> e.send(command, 5000) }

    private fun withElm(block: suspend (Elm327) -> Unit) {
        val e = elm ?: run { _state.update { it.copy(error = "Nicht verbunden") }; return }
        scope.launch {
            val wasPolling = _state.value.polling
            if (wasPolling) { pollJob?.cancel(); pollJob = null }
            try {
                block(e)
                _state.update { it.copy(error = null) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                log("⚠ ${ex.message}")
                _state.update { it.copy(error = ex.message) }
            } finally {
                if (wasPolling) startPolling()
            }
        }
    }

    fun disconnect() {
        scope.launch { disconnectInternal() }
    }

    private suspend fun disconnectInternal() {
        pollJob?.cancel(); pollJob = null
        elm?.close(); elm = null
        _state.update { it.copy(conn = ConnState.IDLE, polling = false) }
    }

    fun clearLog() = _state.update { it.copy(log = emptyList()) }
}
