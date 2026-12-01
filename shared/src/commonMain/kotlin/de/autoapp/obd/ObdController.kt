package de.autoapp.obd

import de.autoapp.obd.data.VehicleStatus
import de.autoapp.obd.data.now
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDateTime
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** WAITING = gemerkter Adapter ist noch nicht erreichbar (Auto aus), die App wartet auf ihn. */
enum class ConnState { IDLE, WAITING, CONNECTING, CONNECTED, ERROR }

data class LiveValue(val pid: Pid, val value: Double?, val supported: Boolean)

/** Laufende Leistungsmessung. */
data class DynoState(
    val recording: Boolean = false,
    val samples: Int = 0,
    val rpm: Double? = null,
    val speedKmh: Double? = null,
    /** Messpunkte pro Sekunde (Drehzahl). */
    val rate: Double? = null,
    /** Niedrigste Drehzahl seit dem Start (Beginn des Laufs, für den Fortschritt bis [DynoCheck.STOP_RPM]). */
    val minRpm: Double? = null,
    /** Bei [DynoCheck.STOP_RPM] von selbst beendet. */
    val reachedStop: Boolean = false,
)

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
    /** Das Steuergerät antwortet (Zündung an). */
    val ecuOnline: Boolean = false,
    /** Der Adapter, der im Auto steckt (nur auf diesem Gerät). */
    val remembered: RememberedAdapter? = null,
)

/** Was die App aus der Verbindung übernehmen soll. Kommt nie aus dem Demo-Modus. */
sealed interface ObdEvent {
    /** Neue Werte vom Auto. */
    data class Snapshot(val status: VehicleStatus) : ObdEvent
    /** Auto abgestellt oder Adapter weg, nachdem gefahren wurde: Parkplatz merken. */
    data class Parked(val status: VehicleStatus, val note: String) : ObdEvent
}

/**
 * Steuert Suche, Verbindung und das Auslesen. Plattformunabhängig.
 * Ein gemerkter Adapter wird automatisch verbunden, sobald er erreichbar ist (Auto an),
 * und nach jedem Verbindungsende wieder erwartet. Beim Verbinden werden Batterie, Tank,
 * Kühlwasser, Kilometerstand (falls das Auto ihn meldet) und Fehlercodes gelesen – nur lesend.
 */
class ObdController(private val scope: CoroutineScope, dataDir: String? = null) {
    private val memory = AdapterMemory(dataDir)
    private val recorder = DriveRecorder(dataDir) { log(it) }
    private val _state = MutableStateFlow(ObdUiState(remembered = memory.load()))
    val state: StateFlow<ObdUiState> = _state.asStateFlow()

    private val _events = Channel<ObdEvent>(Channel.UNLIMITED)
    val events: Flow<ObdEvent> = _events.receiveAsFlow()

    val discovery: AdapterDiscovery? = platformDiscovery()

    private var elm: Elm327? = null
    private var scanJob: Job? = null
    private var sessionJob: Job? = null
    private var supported: Set<Int> = emptySet()
    /** Schalter „Pause/Start“ der Live-Werte. */
    private var pollWanted = true

    /** Fahrzeugprofil aus den Einstellungen (Automatisch / Allgemein / VW-Konzern). */
    var brandProfile: BrandProfile = BrandProfile.AUTO

    // ---------- Leistungsmessung ----------

    private val _dyno = MutableStateFlow(DynoState())
    val dyno: StateFlow<DynoState> = _dyno.asStateFlow()
    private val dynoSamples = mutableListOf<DynoSample>()
    private val dynoClock = TimeSource.Monotonic
    private var dynoStart = dynoClock.markNow()

    /** Startet die Aufzeichnung: nur noch Drehzahl (schnell) und ab und zu Tempo. Höchstens 60 s. */
    fun startDyno(): Boolean {
        val s = _state.value
        if (s.conn != ConnState.CONNECTED || !s.ecuOnline) return false
        run { dynoSamples.clear() }
        dynoStart = dynoClock.markNow()
        _dyno.value = DynoState(recording = true)
        return true
    }

    /** Beendet die Aufzeichnung und gibt die Messpunkte zurück. */
    fun stopDyno(): List<DynoSample> {
        _dyno.update { it.copy(recording = false) }
        return run { dynoSamples.toList() }
    }

    /** Eine Runde Messpunkte: 3× Drehzahl, 1× Tempo. true = Werte kamen an. */
    private suspend fun dynoBurst(e: Elm327): Boolean {
        var any = false
        repeat(3) {
            val rpm = ObdParser.mode01Data(e.send("010C"), 0x0C)?.takeIf { it.size >= 2 }?.let { ObdPids.RPM.formula(it) }
            if (rpm != null) { any = true; addDynoSample(rpm, null) }
        }
        val speed = ObdParser.mode01Data(e.send("010D"), 0x0D)?.firstOrNull()?.toDouble()
        val lastRpm = run { dynoSamples.lastOrNull()?.rpm }
        if (speed != null && lastRpm != null) addDynoSample(lastRpm, speed)
        // Ziel erreicht: vorher niedrig gestartet und jetzt bei 4.000 1/min – Messung endet von selbst
        val d = _dyno.value
        if (d.rpm != null && d.minRpm != null && d.rpm >= DynoCheck.STOP_RPM && d.minRpm <= DynoCheck.STOP_RPM - 1500) {
            _dyno.update { it.copy(recording = false, reachedStop = true) }
        }
        // Zeit zum Einlegen des Gangs und Anrollen lassen, aber nicht endlos
        if (dynoStart.elapsedNow() > 180.seconds) _dyno.update { it.copy(recording = false) }
        return any
    }

    private fun addDynoSample(rpm: Double, speed: Double?) {
        val t = dynoStart.elapsedNow().inWholeMilliseconds
        val n = run {
            dynoSamples += DynoSample(t, rpm, speed)
            dynoSamples.count { it.speedKmh == null }
        }
        _dyno.update {
            it.copy(samples = n, rpm = rpm, speedKmh = speed ?: it.speedKmh, rate = if (t > 0) n * 1000.0 / t else null,
                // Nur beim Rollen zählen: Anfahren im 1. Gang soll die Messung nicht beenden
                minRpm = if ((speed ?: it.speedKmh ?: 0.0) >= DynoCheck.MIN_SPEED) minOf(it.minRpm ?: rpm, rpm) else it.minRpm)
        }
    }
    /** Seit dem letzten Abstellen hat das Steuergerät geantwortet. */
    private var drove = false
    /** Letzte gültige Werte, auch wenn das Steuergerät inzwischen schweigt. */
    private val lastGood = mutableMapOf<Pid, Double>()
    private var lastEcuTime: LocalDateTime? = null
    /** Aktuelle Verbindung ist ein echter Adapter (kein Demo-Modus). */
    private var currentReal = false

    init {
        startAuto()
    }

    private fun log(line: String) = _state.update { it.copy(log = (it.log + line).takeLast(400)) }

    // ---------- Suche ----------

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

    // ---------- Verbinden ----------

    fun connectDemo() = startSession(DemoTransport(), null)

    fun connectWifi(host: String, port: Int) =
        startSession(TcpTransport(host, port), RememberedAdapter(AdapterKind.WIFI, "$host:$port", "WLAN-Adapter", host, port))

    fun connect(adapter: DiscoveredAdapter) {
        stopScan()
        startSession(adapter.createTransport(), RememberedAdapter(adapter.kind, adapter.id, adapter.name))
    }

    /** Auf den gemerkten Adapter warten und verbinden, sobald er da ist (läuft auch im Hintergrund weiter). */
    fun startAuto() {
        if (_state.value.remembered?.auto != true) return
        if (sessionJob?.isActive == true) return
        startSession(null, null)
    }

    fun setAutoConnect(on: Boolean) {
        val r = _state.value.remembered?.copy(auto = on) ?: return
        memory.save(r)
        _state.update { it.copy(remembered = r) }
        if (on) startAuto() else if (_state.value.conn == ConnState.WAITING) disconnect()
    }

    /** Adapter vergessen. Eine laufende Verbindung bleibt bestehen, danach wird nicht mehr gewartet. */
    fun forgetAdapter() {
        memory.save(null)
        _state.update { it.copy(remembered = null) }
        if (_state.value.conn == ConnState.WAITING) disconnect()
    }

    /** Trennen. Das automatische Verbinden ruht bis zum nächsten App-Start. */
    fun disconnect() {
        val job = sessionJob ?: return
        scope.launch { job.cancelAndJoin() }
    }

    private fun rememberAdapter(a: RememberedAdapter) {
        val old = _state.value.remembered
        val r = if (old != null && old.id == a.id) a.copy(auto = old.auto) else a
        memory.save(r)
        _state.update { it.copy(remembered = r) }
    }

    private enum class End { FAILED, LOST }

    /**
     * Einmal mit [manual] verbinden (falls angegeben), danach, solange „automatisch“ an ist,
     * immer wieder auf den gemerkten Adapter warten.
     */
    private fun startSession(manual: ObdTransport?, toRemember: RememberedAdapter?) {
        val previous = sessionJob
        sessionJob = scope.launch {
            previous?.cancelAndJoin()
            var next = manual
            var remember = toRemember
            while (true) {
                val auto = _state.value.remembered?.takeIf { it.auto }
                val t = next ?: auto?.let { transportFor(it) }
                if (t == null) {
                    if (auto == null) break
                    // Adapter gerade nicht zu finden (z. B. Bluetooth aus): später nochmal
                    _state.update { it.copy(conn = ConnState.WAITING, adapterLabel = auto.name) }
                    delay(30_000)
                    continue
                }
                val end = runConnection(t, waiting = next == null, toRemember = remember)
                next = null
                remember = null
                if (t is DemoTransport || _state.value.remembered?.auto != true) break
                delay(if (end == End.FAILED) 20_000 else 3_000)
            }
        }
    }

    /** Verständliche Fehlermeldung beim Verbinden. */
    private fun explain(ex: Throwable, adapter: String): String {
        val msg = ex.message ?: ex.toString()
        if (!msg.startsWith("Keine Antwort auf AT")) return msg
        return "Der Adapter antwortet nicht auf ELM327-Befehle. Steckt er im Auto, und ist er gerade nicht mit einer " +
            "anderen App verbunden (z. B. Carly oder Car Scanner im Hintergrund)? Details stehen in der Konsole."
    }

    private suspend fun transportFor(r: RememberedAdapter): ObdTransport? = when (r.kind) {
        AdapterKind.WIFI -> TcpTransport(r.host, r.port)
        AdapterKind.DEMO -> null
        else -> runCatching { reconnectTransport(r) }.getOrNull() ?: findByScan(r)
    }

    private suspend fun findByScan(r: RememberedAdapter): ObdTransport? {
        val d = discovery ?: return null
        return runCatching { withTimeoutOrNull(20_000) { d.scan().first { it.id == r.id } } }.getOrNull()?.createTransport()
    }

    private suspend fun runConnection(t: ObdTransport, waiting: Boolean, toRemember: RememberedAdapter?): End {
        val real = t !is DemoTransport
        currentReal = real
        _state.update {
            it.copy(conn = if (waiting) ConnState.WAITING else ConnState.CONNECTING, adapterLabel = t.description, error = null,
                elmVersion = "", protocol = "", dtcs = null, milOn = null, vin = null, batteryVolts = null,
                live = emptyList(), ecuOnline = false)
        }
        lastGood.clear()
        vwWorks.clear()
        val e = Elm327(t, scope).also { it.log = ::log }
        var connected = false
        try {
            // Bluetooth LE auf dem iPhone: wartet hier, bis der Adapter aufwacht
            e.open()
            elm = e
            _state.update { it.copy(conn = ConnState.CONNECTING) }
            withBackgroundTime("Fahrzeugdaten lesen") {
                val (version, protocol) = e.initialize()
                supported = readSupportedPids(e)
                val online = supported.isNotEmpty()
                if (online) { drove = true; lastEcuTime = now() }
                _state.update {
                    it.copy(conn = ConnState.CONNECTED, elmVersion = version, protocol = protocol, ecuOnline = online,
                        live = ObdPids.LIVE.map { p -> LiveValue(p, null, !online || p.code in supported) })
                }
                connected = true
                if (real && toRemember != null) rememberAdapter(toRemember)
                val snap = readSnapshot(e, full = true)
                if (real) _events.trySend(ObdEvent.Snapshot(snap))
            }
            coroutineScope {
                val lost = CompletableDeferred<Unit>()
                launch { t.awaitClosed(); lost.complete(Unit) }
                launch { e.readerJob?.join(); lost.complete(Unit) }
                launch { workLoop(e, real); lost.complete(Unit) }
                lost.await()
                coroutineContext.cancelChildren()
            }
            log("Verbindung zum Adapter beendet")
            return End.LOST
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Throwable) {
            log("⚠ Verbinden fehlgeschlagen: ${ex.message ?: ex::class.simpleName}")
            if (!connected) {
                _state.update { it.copy(conn = ConnState.ERROR, error = explain(ex, t.description)) }
                return End.FAILED
            }
            return End.LOST
        } finally {
            elm = null
            withContext(NonCancellable) { e.close() }
            if (connected && real) {
                val last = statusFromLive()
                if (drove) {
                    drove = false
                    _events.trySend(ObdEvent.Parked(last, "Automatisch beim Trennen vom Adapter"))
                } else {
                    _events.trySend(ObdEvent.Snapshot(last))
                }
            }
            _state.update {
                if (it.conn == ConnState.ERROR) it.copy(polling = false, ecuOnline = false)
                else it.copy(conn = ConnState.IDLE, polling = false, ecuOnline = false)
            }
        }
    }

    /**
     * Solange verbunden: im Vordergrund Live-Werte abfragen, im Hintergrund nichts senden
     * (spart Akku im Handy und im Auto). Kehrt zurück, wenn der Adapter nicht mehr antwortet.
     */
    private suspend fun workLoop(e: Elm327, real: Boolean) {
        val clock = TimeSource.Monotonic
        var failures = 0
        var silentCycles = 0
        var lastProbe = clock.markNow()
        var lastSave = clock.markNow()
        var lastBeat = clock.markNow()
        var lastRecord = clock.markNow()
        var searchTried = false
        var wasForeground = appInForeground.value
        while (true) {
            val foreground = appInForeground.value
            if (foreground && !wasForeground) {
                // Zurück in der App: frische Werte holen
                val snap = readSnapshot(e, full = false)
                if (real) _events.trySend(ObdEvent.Snapshot(snap))
                lastSave = clock.markNow()
            }
            wasForeground = foreground
            val online = _state.value.ecuOnline
            val recording = _dyno.value.recording
            // Live-Werte nur mit sichtbarer App; im Hintergrund reicht ein Herzschlag
            val polling = foreground && pollWanted && online
            _state.update { it.copy(polling = polling) }
            try {
                // Batterie nur jede fünfte Runde, wenn Live-Werte laufen (mehr Zeit für Ladedruck & Co.)
                if (foreground && !recording && (!polling || pollRound % 5 == 0)) {
                    val volts = ObdParser.voltage(e.send("ATRV"))
                    _state.update { it.copy(batteryVolts = volts ?: it.batteryVolts) }
                }
                if (online && (polling || recording)) {
                    silentCycles = if (if (recording) dynoBurst(e) else pollOnce(e)) 0 else silentCycles + 1
                } else if (online && lastBeat.elapsedNow() >= 3.seconds) {
                    // Herzschlag: merkt sofort, wenn die Zündung aus ist – auch mit dem Handy in der Tasche
                    lastBeat = clock.markNow()
                    val rpm = readLive(e, ObdPids.RPM)
                    val speed = readLive(e, ObdPids.SPEED)
                    silentCycles = if (rpm || speed) 0 else silentCycles + 1
                }
                if (online && silentCycles >= (if (polling || recording) 5 else 3)) {
                    // Steuergerät schweigt: Zündung aus, Auto abgestellt
                    silentCycles = 0
                    _state.update { it.copy(ecuOnline = false, polling = false) }
                    if (real && drove) _events.trySend(ObdEvent.Parked(statusFromLive(), "Automatisch beim Abstellen"))
                    drove = false
                } else if (!online && lastProbe.elapsedNow() > 30.seconds) {
                    lastProbe = clock.markNow()
                    if (probeEcu(e)) {
                        val snap = readSnapshot(e, full = true)
                        if (real) _events.trySend(ObdEvent.Snapshot(snap))
                        lastSave = clock.markNow()
                    }
                }
                // Fahrtenschreiber für Reichweite/Verbrauch aus dem Kombi (nur VW-Konzern)
                val vin = _state.value.vin?.takeIf { it != VIN_UNAVAILABLE }
                if (real && _state.value.ecuOnline && !recording && VehicleProfiles.readVwExtras(brandProfile, vin)) {
                    if (!recorder.searchDone && !searchTried) {
                        searchTried = true
                        recorder.search(e)
                    } else if (lastRecord.elapsedNow() > 60.seconds) {
                        lastRecord = clock.markNow()
                        recorder.record(e, now().toString(), lastGood[ObdPids.ODOMETER], lastGood[ObdPids.FUEL_LEVEL],
                            lastGood[ObdPids.SPEED], lastGood[ObdPids.RPM])
                    }
                }
                failures = 0
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                if (++failures >= 3) return
            }
            if (real && _state.value.ecuOnline && lastSave.elapsedNow() > 5.minutes) {
                lastSave = clock.markNow()
                // Kilometerstand und Tank auch während der Fahrt frisch halten (für den Abgleich beim Abstellen)
                if (ObdPids.ODOMETER.code !in supported) runCatching { readVwOdometer(e) }.getOrNull()?.let { lastGood[ObdPids.ODOMETER] = it }
                runCatching { readVwFuel(e) }
                _events.trySend(ObdEvent.Snapshot(statusFromLive()))
            }
            delay(if (recording) 0 else if (polling) 50 else if (_state.value.ecuOnline) 300 else 2_000)
        }
    }

    /** Fragt alle Live-Werte einmal ab. true = mindestens ein Wert kam an. Wirft, wenn der Adapter nicht antwortet. */
    private var pollRound = 0

    private suspend fun pollOnce(e: Elm327): Boolean {
        var any = false
        val all = pollRound++ % 5 == 0
        val mapSupported = _state.value.live.any { it.pid == ObdPids.MAP && it.supported }
        for (lv in _state.value.live) {
            if (!lv.supported || lv.pid == ObdPids.MAP || lv.pid.code !in supported) continue // z. B. Tank aus dem Kombi
            if (!all && !lv.pid.fast && lv.value != null) continue // langsame Werte nur jede fünfte Runde
            // Ladedruck hat Vorrang: vor jedem schnellen Wert einmal mitlesen
            if (mapSupported && lv.pid.fast) any = readLive(e, ObdPids.MAP) || any
            any = readLive(e, lv.pid) || any
        }
        if (mapSupported) any = readLive(e, ObdPids.MAP) || any
        if (pollRound % 100 == 1) readVwFuel(e) // Tank aus dem Kombi etwa jede Minute
        return any
    }

    /** Liest einen Live-Wert und trägt ihn ein. true = Wert kam an. */
    private suspend fun readLive(e: Elm327, pid: Pid): Boolean {
        val resp = e.send(pid.command)
        val data = ObdParser.mode01Data(resp, pid.code)
        val value = data?.takeIf { it.size >= pid.bytes }?.let { pid.formula(it) }
        if (value != null) { lastGood[pid] = value; lastEcuTime = now() }
        _state.update { s ->
            s.copy(live = s.live.map {
                if (it.pid == pid) it.copy(value = value ?: it.value.takeIf { !ObdParser.isNoData(resp) },
                    supported = !(ObdParser.isNoData(resp) && value == null && it.value == null)) else it
            })
        }
        return value != null
    }

    /** Prüft, ob das Steuergerät wieder antwortet (Zündung an). */
    private suspend fun probeEcu(e: Elm327): Boolean {
        val resp = e.send("0100", 10_000)
        if (ObdParser.mode01Data(resp, 0x00) == null) return false
        supported = readSupportedPids(e)
        if (supported.isEmpty()) return false
        drove = true
        lastEcuTime = now()
        _state.update {
            it.copy(ecuOnline = true, live = ObdPids.LIVE.map { p -> LiveValue(p, null, p.code in supported) })
        }
        return true
    }

    private suspend fun readSupportedPids(e: Elm327): Set<Int> {
        val result = mutableSetOf<Int>()
        for (base in listOf(0x00, 0x20, 0x40, 0x60, 0x80, 0xA0)) {
            if (base != 0 && base !in result) break
            val cmd = "01" + base.toString(16).uppercase().padStart(2, '0')
            val resp = runCatching { e.send(cmd, 5000) }.getOrNull() ?: break
            result += ObdParser.supportedPids(resp, base)
        }
        return result
    }

    /** Je Kennung: null = noch nicht probiert, false = dieses Auto liefert sie nicht (nicht wieder fragen). */
    private val vwWorks = mutableMapOf<String, Boolean>()

    /** Liest eine VW-Kennung (nur beim VW-Konzern), stellt den Adapter danach zurück. */
    private suspend fun <T> readVw(e: Elm327, t: VwTest, parse: (String) -> T?): T? {
        val vin = _state.value.vin?.takeIf { it != VIN_UNAVAILABLE }
        if (vwWorks[t.did] == false || !VehicleProfiles.readVwExtras(brandProfile, vin)) return null
        val answer = runCatching {
            e.sendAll(listOf("ATSH${t.header}", "ATCRA${t.filter}", "22${t.did}"), finally = VwTests.reset)[2]
        }.getOrNull() ?: return null
        val v = parse(answer)
        if (v != null) vwWorks[t.did] = true
        else if (answer.contains("NO DATA", true) || answer.replace(" ", "").contains("7F22")) vwWorks[t.did] = false
        return v
    }

    private suspend fun readVwOdometer(e: Elm327): Double? = readVw(e, VwTests.odometer, VwTests::odometerKm)?.toDouble()

    /** Tank aus dem Kombi, wenn der Motor keinen liefert; erscheint dann auch als Live-Wert. */
    private suspend fun readVwFuel(e: Elm327) {
        if (ObdPids.FUEL_LEVEL.code in supported) return
        val v = readVw(e, VwTests.fuel, VwTests::fuelValue) ?: return
        lastGood[ObdPids.FUEL_LEVEL] = v
        _state.update { s -> s.copy(live = s.live.map { if (it.pid == ObdPids.FUEL_LEVEL) it.copy(value = v, supported = true) else it }) }
    }

    private suspend fun readPid(e: Elm327, p: Pid): Double? {
        if (p.code !in supported) return null
        val resp = runCatching { e.send(p.command) }.getOrNull() ?: return null
        return ObdParser.mode01Data(resp, p.code)?.takeIf { it.size >= p.bytes }?.let { p.formula(it) }
    }

    /** Batterie, Tank, Kühlwasser, Kilometerstand; mit [full] auch Fehlercodes und Fahrgestellnummer. */
    private suspend fun readSnapshot(e: Elm327, full: Boolean): VehicleStatus {
        runCatching { ObdParser.voltage(e.send("ATRV")) }.getOrNull()?.let { v -> _state.update { it.copy(batteryVolts = v) } }
        if (_state.value.ecuOnline) {
            for (p in listOf(ObdPids.FUEL_LEVEL, ObdPids.COOLANT, ObdPids.ODOMETER)) {
                readPid(e, p)?.let { lastGood[p] = it; lastEcuTime = now() }
            }
            // Kein Kilometerstand über den OBD-Standard (z. B. Golf 7): beim VW-Konzern im Kombiinstrument nachsehen
            if (ObdPids.ODOMETER.code !in supported) readVwOdometer(e)?.let { lastGood[ObdPids.ODOMETER] = it }
            readVwFuel(e)
            if (full) {
                runCatching { readDtcsNow(e) }
                if (_state.value.vin == null) runCatching { readVinNow(e) }
            }
        }
        return statusFromLive()
    }

    private fun statusFromLive(): VehicleStatus {
        val s = _state.value
        return VehicleStatus(
            time = now(),
            batteryVolts = s.batteryVolts,
            fuelLevelPct = lastGood[ObdPids.FUEL_LEVEL],
            coolantC = lastGood[ObdPids.COOLANT],
            odometerKm = lastGood[ObdPids.ODOMETER]?.roundToInt(),
            dtcs = s.dtcs,
            milOn = s.milOn,
            vin = s.vin?.takeIf { it != VIN_UNAVAILABLE },
            ecuTime = lastEcuTime,
            adapter = s.remembered?.name ?: s.adapterLabel,
        )
    }

    // ---------- Einzelne Abfragen ----------

    fun startPolling() {
        pollWanted = true
        _state.update { it.copy(polling = it.conn == ConnState.CONNECTED && it.ecuOnline) }
    }

    fun stopPolling() {
        pollWanted = false
        _state.update { it.copy(polling = false) }
    }

    /** Liest Fehlercodes (Mode 03) und MIL-Status (0101). Löscht nichts. */
    fun readDtcs() = withElm { e ->
        readDtcsNow(e)
        if (currentReal) _events.trySend(ObdEvent.Snapshot(statusFromLive()))
    }

    private suspend fun readDtcsNow(e: Elm327) {
        val status = ObdParser.mode01Data(e.send("0101"), 0x01)
        val mil = status?.getOrNull(0)?.let { it and 0x80 != 0 }
        val codes = ObdParser.dtcs(e.send("03", 5000), 0x43)
        _state.update { it.copy(dtcs = codes, milOn = mil) }
    }

    fun readVin() = withElm(::readVinNow)

    private suspend fun readVinNow(e: Elm327) {
        val bytes = ObdParser.hexBytes(e.send("0902", 5000))
        val idx = bytes.indexOf(0x49)
        val vin = if (idx >= 0 && bytes.size > idx + 3) {
            bytes.copyOfRange(idx + 3, bytes.size).filter { it in 0x30..0x5A }.map { it.toChar() }.joinToString("")
        } else ""
        _state.update { it.copy(vin = vin.ifEmpty { VIN_UNAVAILABLE }) }
    }

    /** Freier Befehl für Tests, läuft ebenfalls durch den Nur-Lesen-Filter. */
    fun sendRaw(command: String) = withElm { e -> e.send(command, 5000) }

    /** VW-Kennung lesen: Adresse setzen, abfragen, danach Standardadresse (7DF) wiederherstellen. */
    fun runVwTest(test: VwTest) = withElm { e ->
        log("— Test: ${test.label} —")
        val answers = e.sendAll(
            listOf("ATSH${test.header}", "ATCRA${test.filter}", "22${test.did}"),
            // Zurück auf Standard: ATD setzt Adresse und Empfangsfilter zurück (ATAR kennt z. B. der Carly nicht,
            // dann bliebe der Filter auf dem Steuergerät stehen), danach dieselben Einstellungen wie beim Verbinden
            finally = VwTests.reset,
        )
        log(VwTests.describe(test, answers.last()))
    }

    /** Befehle laufen über die Sperre im [Elm327] nacheinander, auch neben den Live-Werten. */
    /** Probiert alle [VwTests.candidates] durch, je Steuergerät einmal Adresse setzen. Nur lesend. */
    fun runVwScan() = withElm { e ->
        log("— Suche VW-Kennungen (nur lesen) —")
        val hits = mutableListOf<String>()
        for ((key, tests) in VwTests.candidates.groupBy { it.header to it.filter }) {
            val answers = e.sendAll(
                listOf("ATSH${key.first}", "ATCRA${key.second}") + tests.map { "22${it.did}" },
                finally = VwTests.reset,
            )
            tests.forEachIndexed { i, t ->
                val line = VwTests.describe(t, answers[i + 2])
                log(line)
                if (line.startsWith("✓")) hits += line
            }
        }
        // Große Suche im Kombiinstrument (Tank, Reichweite …): alle Kennungen 2200–22FF, nur Treffer ins Log
        log("— Große Suche Kombi 2200–22FF (dauert ca. 1 Minute) —")
        val known = VwTests.candidates.filter { it.header == "714" }.map { it.did }.toSet()
        val sweep = (0x2200..0x22FF).map { it.toString(16).uppercase() }.filter { it !in known }
        val quiet = e.log
        e.log = {}
        try {
            for (chunk in sweep.chunked(32)) {
                val tests = chunk.map { VwTest("Kombi $it", "714", "77E", it) }
                val answers = e.sendAll(listOf("ATSH714", "ATCRA77E") + tests.map { "22${it.did}" }, finally = VwTests.reset)
                tests.forEachIndexed { i, t ->
                    val line = VwTests.describe(t, answers[i + 2])
                    if (line.startsWith("✓")) { log(line); hits += line }
                }
            }
        } finally {
            e.log = quiet
        }
        log(if (hits.isEmpty()) "Suche fertig: keine Kennung geliefert." else "Suche fertig – gefunden:")
        hits.forEach(::log)
    }

    private fun withElm(block: suspend (Elm327) -> Unit) {
        val e = elm ?: run { _state.update { it.copy(error = "Nicht verbunden") }; return }
        scope.launch {
            try {
                block(e)
                _state.update { it.copy(error = null) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                log("⚠ ${ex.message}")
                _state.update { it.copy(error = ex.message) }
            }
        }
    }

    fun clearLog() = _state.update { it.copy(log = emptyList()) }

    private companion object {
        const val VIN_UNAVAILABLE = "nicht verfügbar"
    }
}
