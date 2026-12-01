package de.autoapp.obd

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Simuliertes Auto mit Adapter: Zündung an/aus, Adapter kann „verschwinden“. */
private class FakeCar : ObdTransport {
    override val description = "Test-Adapter"
    @Volatile var ignition = true
    /** Steuergerät-Adresse (ATSH); ATD/ATZ setzen zurück. Mode 01 antwortet nur auf der Standardadresse. */
    @Volatile var header = "7DF"
    /** false = wie der Golf 7: kein Kilometerstand über den OBD-Standard (PID A6), nur im Kombiinstrument. */
    @Volatile var standardOdometer = true
    /** true = wie der Carly: Länge vorn, auf 8 Byte aufgefüllt („06 41 00 … 00“). */
    @Volatile var carlyFormat = false
    /** false = wie der Golf 7: kein Tank über OBD-Standard (PID 2F), nur im Kombi (22D4). */
    @Volatile var standardFuel = true
    /** Drehzahl in 1/min (für die Leistungsmessung). */
    @Volatile var rpm = 750
    val gone = CompletableDeferred<Unit>()
    val commands = mutableListOf<String>()
    private val out = Channel<ByteArray>(Channel.UNLIMITED)

    override suspend fun open() {}
    override val incoming: Flow<ByteArray> = out.consumeAsFlow()
    override suspend fun awaitClosed() = gone.await()
    override suspend fun close() { out.close() }

    override suspend fun write(data: ByteArray) {
        val cmd = data.decodeToString().trim()
        synchronized(commands) { commands += cmd }
        if (cmd.startsWith("ATSH")) header = cmd.removePrefix("ATSH")
        if (cmd == "ATD" || cmd == "ATZ") header = "7DF"
        val plain = when {
            cmd == "ATAR" -> "?" // wie der Carly: kennt ATAR nicht
            cmd.startsWith("22") -> when {
                header == "714" && cmd == "222203" -> "06 62 22 03 03 B8 F8 AA"
                header == "714" && cmd == "2222D4" -> "04 62 22 D4 14 AA AA AA"
                else -> "03 7F 22 31 AA AA AA AA"
            }
            header != "7DF" -> "NO DATA"
            cmd == "ATZ" -> "ELM327 v1.5"
            cmd == "ATI" -> "ELM327 v1.5"
            cmd == "ATRV" -> if (ignition) "14.2V" else "12.5V"
            cmd.startsWith("AT") -> "OK"
            !ignition -> "NO DATA"
            cmd == "0100" -> "41 00 08 38 00 01" // 05, 0B, 0C, 0D, weiter bei 20
            cmd == "010B" -> "41 0B C8" // 200 kPa → ca. 1 bar Ladedruck
            cmd == "0120" -> if (standardFuel) "41 20 00 02 00 01" else "41 20 00 00 00 01" // 2F, weiter bei 40
            cmd == "0140" -> "41 40 00 00 00 01"
            cmd == "0160" -> "41 60 00 00 00 01"
            cmd == "0180" -> "41 80 00 00 00 01"
            cmd == "01A0" -> if (standardOdometer) "41 A0 04 00 00 00" else "41 A0 00 00 00 00" // A6 Kilometerstand
            cmd == "0105" -> "41 05 7A" // 82 °C
            cmd == "010C" -> "41 0C %02X %02X".format((rpm * 4) shr 8, (rpm * 4) and 0xFF)
            cmd == "010D" -> "41 0D 32" // 50 km/h
            cmd == "012F" -> "41 2F 80" // 50,2 %
            cmd == "01A6" -> "41 A6 00 1E 84 80" // 200 000 km
            cmd == "0101" -> "41 01 00 00 00 00"
            cmd == "03" -> "43 00"
            else -> "NO DATA"
        }
        val bytes = plain.split(" ")
        val reply = if (carlyFormat && bytes.size in 2..7 && bytes[0].length == 2 && bytes[0][0] in "4567") {
            (listOf("%02X".format(bytes.size)) + bytes + List(7 - bytes.size) { "55" }).joinToString(" ")
        } else plain
        out.send("$reply\r\r>".encodeToByteArray())
    }
}

class AutoConnectTest {
    private fun withController(
        car: FakeCar = FakeCar(),
        dataDir: String? = null,
        block: suspend (ObdController, FakeCar, MutableList<ObdEvent>) -> Unit,
    ) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)) // wie der Hauptthread
        val obd = ObdController(scope, dataDir)
        val events = mutableListOf<ObdEvent>()
        scope.launch { obd.events.collect { synchronized(events) { events += it } } }
        obd.connect(DiscoveredAdapter("AA:BB", "vLinker Test", AdapterKind.BLE, null) { car })
        try {
            block(obd, car, events)
        } finally {
            scope.cancel()
        }
    }

    private suspend fun waitFor(what: String, timeoutMs: Long = 10_000, cond: () -> Boolean) {
        withTimeout(timeoutMs) { while (!cond()) delay(20) }
        assertTrue(cond(), what)
    }

    @Test
    fun kennungssucheFindetKilometerstandUndSetztZurueck() = withController { obd, car, _ ->
        waitFor("Steuergerät online") { obd.state.value.ecuOnline }
        obd.runVwScan()
        waitFor("Suche fertig") { obd.state.value.log.any { it.startsWith("Suche fertig") } }
        val log = obd.state.value.log
        assertTrue(log.any { it.startsWith("✓ Kilometerstand (Kombi)") }, log.joinToString("\n"))
        assertTrue(log.any { it.startsWith("✓ Kombi 22D4") }, "große Suche findet den Tank")
        assertEquals(4, log.count { it.startsWith("✓") }, "nur die zwei Treffer (+ Wiederholung in der Liste): " + log.joinToString("\n"))
        assertEquals("7DF", car.header, "Adresse nach der Suche zurückgesetzt")
        // Danach laufen die normalen Werte weiter
        val before = synchronized(car.commands) { car.commands.size }
        waitFor("Live-Werte nach der Suche") { synchronized(car.commands) { car.commands.drop(before).any { it == "010C" } } }
        assertTrue(obd.state.value.live.any { it.pid == ObdPids.RPM && it.value == 750.0 }, "Drehzahl kommt nach der Suche")
    }

    @Test
    fun golfOhneStandardKilometerstandLiestIhnAusDemKombi() = withController(FakeCar().apply { standardOdometer = false; standardFuel = false }) { obd, car, events ->
        waitFor("Snapshot") { synchronized(events) { events.any { it is ObdEvent.Snapshot } } }
        val s = synchronized(events) { events.filterIsInstance<ObdEvent.Snapshot>().first().status }
        assertEquals(243_960, s.odometerKm, "03 B8 F8 = 243 960 km, Füllbyte AA nicht mitgezählt")
        assertEquals(40.0, s.fuelLevelPct, "Tank aus dem Kombi (22D4): 20 l von 50 l")
        assertTrue(obd.state.value.live.any { it.pid == ObdPids.FUEL_LEVEL && it.value == 40.0 }, "Tank auch als Live-Wert")
        assertEquals("7DF", car.header, "Adresse danach zurückgesetzt")
        val before = synchronized(car.commands) { car.commands.size }
        waitFor("Live-Werte danach") { synchronized(car.commands) { car.commands.drop(before).any { it == "010C" } } }
    }

    @Test
    fun carlyFormatMitLaengeUndFuellbytesWirdGelesen() = withController(FakeCar().apply { carlyFormat = true; standardOdometer = false }) { obd, _, events ->
        waitFor("Snapshot") { synchronized(events) { events.any { it is ObdEvent.Snapshot } } }
        val s = synchronized(events) { events.filterIsInstance<ObdEvent.Snapshot>().first().status }
        assertTrue(obd.state.value.ecuOnline, "Motor erkannt trotz Längenangabe")
        assertEquals(82.0, s.coolantC)
        assertEquals(50.2, s.fuelLevelPct!!, 0.1)
        assertEquals(243_960, s.odometerKm)
        assertEquals(emptyList(), s.dtcs, "Füllbytes sind keine Fehlercodes")
        waitFor("Drehzahl und Saugrohrdruck") {
            obd.state.value.live.any { it.pid == ObdPids.RPM && it.value == 750.0 } &&
                obd.state.value.live.any { it.pid == ObdPids.MAP && it.value == 200.0 }
        }
        assertEquals(0.99, ObdPids.boostBar(200.0, null)!!, 0.01)
    }

    @Test
    fun leistungsmessungLiestNurDrehzahlUndTempo() = withController { obd, car, _ ->
        waitFor("Steuergerät online") { obd.state.value.ecuOnline }
        assertTrue(obd.startDyno())
        waitFor("erster Messpunkt") { obd.dyno.value.samples >= 1 }
        val before = synchronized(car.commands) { car.commands.size }
        waitFor("Messpunkte") { obd.dyno.value.samples >= 30 }
        val samples = obd.stopDyno()
        val during = synchronized(car.commands) { car.commands.drop(before) }
        assertTrue(samples.any { it.speedKmh != null } && samples.all { it.rpm == 750.0 }, "Drehzahl und Tempo aufgezeichnet")
        assertTrue(during.all { it == "010C" || it == "010D" }, "während der Messung nur 010C/010D: " + during.toSet())
        // danach wieder normale Werte
        val after = synchronized(car.commands) { car.commands.size }
        waitFor("normale Abfrage") { synchronized(car.commands) { car.commands.drop(after).any { it == "010B" } } }
    }

    @Test
    fun beimVerbindenWerdenDieWerteGelesenUndDerAdapterGemerkt() = withController { obd, _, events ->
        waitFor("Snapshot") { synchronized(events) { events.any { it is ObdEvent.Snapshot } } }
        val s = synchronized(events) { events.filterIsInstance<ObdEvent.Snapshot>().first().status }
        assertEquals(14.2, s.batteryVolts)
        assertEquals(82.0, s.coolantC)
        assertEquals(200_000, s.odometerKm)
        assertEquals(50.2, s.fuelLevelPct!!, 0.1)
        assertEquals(emptyList(), s.dtcs)
        assertEquals("AA:BB", obd.state.value.remembered?.id)
        assertTrue(obd.state.value.ecuOnline)
    }

    @Test
    fun adapterWegNachDerFahrtMerktDenParkplatz() = withController { obd, car, events ->
        waitFor("verbunden") { obd.state.value.conn == ConnState.CONNECTED }
        obd.setAutoConnect(false) // im Test nicht neu warten
        car.gone.complete(Unit)
        waitFor("Parkplatz") { synchronized(events) { events.any { it is ObdEvent.Parked } } }
        val p = synchronized(events) { events.filterIsInstance<ObdEvent.Parked>().single() }
        assertTrue(p.note.contains("Trennen"))
        assertEquals(50.2, p.status.fuelLevelPct!!, 0.1)
        waitFor("getrennt") { obd.state.value.conn == ConnState.IDLE }
    }

    @Test
    fun zuendungAusWirdAlsAbstellenErkannt() = withController { obd, car, events ->
        waitFor("Live-Werte") { obd.state.value.live.any { it.value != null } }
        car.ignition = false
        waitFor("Abstellen") { synchronized(events) { events.any { it is ObdEvent.Parked } } }
        val p = synchronized(events) { events.filterIsInstance<ObdEvent.Parked>().single() }
        assertTrue(p.note.contains("Abstellen"))
        assertEquals(false, obd.state.value.ecuOnline)
        assertEquals(ConnState.CONNECTED, obd.state.value.conn)
    }

    @Test
    fun nurLesendeBefehleGehenAnsAuto() = withController { obd, car, _ ->
        waitFor("Live-Werte") { obd.state.value.live.any { it.value != null } }
        val sent = synchronized(car.commands) { car.commands.toList() }
        sent.forEach { ReadOnlyGuard.check(it) }
        assertTrue(sent.none { it == "04" || it.startsWith("14") })
    }

    @Test
    fun keinAdapterNeustartBeimVerbinden() = withController { obd, car, _ ->
        waitFor("verbunden") { obd.state.value.conn == ConnState.CONNECTED }
        val sent = synchronized(car.commands) { car.commands.toList() }
        assertTrue("ATZ" !in sent, "ATZ startet manche BLE-Adapter neu: $sent")
        assertEquals("ELM327 v1.5", obd.state.value.elmVersion)
    }

    @Test
    fun abstellenWirdAuchMitAppImHintergrundErkannt() = withController { obd, car, events ->
        waitFor("online") { obd.state.value.ecuOnline }
        val fg = appInForeground as kotlinx.coroutines.flow.MutableStateFlow<Boolean>
        fg.value = false
        try {
            delay(500)
            car.ignition = false
            // Herzschlag alle 3 s, nach 3 stillen Schlägen gilt das Auto als abgestellt
            waitFor("Abstellen im Hintergrund", 20_000) { synchronized(events) { events.any { it is ObdEvent.Parked } } }
            assertEquals(ConnState.CONNECTED, obd.state.value.conn)
        } finally {
            fg.value = true
        }
    }

    @Test
    fun kennungssucheSchreibtTrefferInDatei() {
        val dir = java.nio.file.Files.createTempDirectory("autoapp").toString()
        withController(FakeCar().apply { standardOdometer = false; standardFuel = false }, dir) { obd, _, _ ->
            waitFor("Suche fertig", 30_000) { obd.state.value.log.any { it.startsWith("Suche fertig") } }
        }
        val text = java.io.File(dir, "kennungen.txt").readText()
        assertTrue(text.startsWith("SUCHE 1"), text)
        assertTrue("K 2203 03 B8 F8" in text && "K 22D4 14" in text, text)
    }

    @Test
    fun sitzungswechselIstErlaubtSchreibenNicht() {
        ReadOnlyGuard.check("1003")
        ReadOnlyGuard.check("1001")
        for (bad in listOf("1002", "2E2203", "3101", "1101", "04", "14FF")) {
            assertTrue(runCatching { ReadOnlyGuard.check(bad) }.isFailure, bad)
        }
    }

    @Test
    fun leistungsmessungStopptBei4000() = withController { obd, car, _ ->
        waitFor("online") { obd.state.value.ecuOnline }
        car.rpm = 1300
        assertTrue(obd.startDyno())
        waitFor("rollt niedrig") { obd.dyno.value.minRpm == 1300.0 }
        car.rpm = 3500
        delay(300)
        assertTrue(obd.dyno.value.recording, "unter 4.000 läuft die Messung weiter")
        car.rpm = 4050
        waitFor("stoppt von selbst") { !obd.dyno.value.recording }
        assertTrue(obd.dyno.value.reachedStop)
    }

    @Test
    fun fahrtBeginntUndEndetMitStrecke() = withController { obd, car, events ->
        waitFor("Fahrt beginnt") { synchronized(events) { events.any { it is ObdEvent.TripStart } } }
        delay(1500)
        car.ignition = false
        waitFor("Abstellen") { synchronized(events) { events.any { it is ObdEvent.Parked } } }
        val p = synchronized(events) { events.filterIsInstance<ObdEvent.Parked>().single() }
        assertEquals(50, p.trip.maxKmh)
        assertTrue(p.trip.kmSinceOdometer > 0.0, "Strecke aus dem Tempo")
    }
}
