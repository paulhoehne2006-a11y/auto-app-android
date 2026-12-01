package de.autoapp.obd

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

class ObdException(message: String) : Exception(message)

/**
 * Spricht das ELM327-Textprotokoll: Befehl + CR senden, bis zum Prompt '>' lesen.
 * Alle Befehle laufen durch [ReadOnlyGuard], es wird nie etwas ans Auto geschrieben.
 */
class Elm327(private val transport: ObdTransport, private val scope: CoroutineScope) {
    private val chars = Channel<Char>(Channel.UNLIMITED)
    private val mutex = Mutex()
    private var reader: Job? = null

    var log: (String) -> Unit = {}

    /** Endet, wenn der Datenstrom des Adapters abreißt (z. B. WLAN-Verbindung zu). */
    val readerJob: Job? get() = reader

    suspend fun open() {
        transport.setLogger(log)
        transport.open()
        reader = scope.launch {
            transport.incoming.collect { bytes -> bytes.forEach { chars.trySend((it.toInt() and 0xFF).toChar()) } }
        }
    }

    suspend fun close() {
        reader?.cancel()
        runCatching { transport.close() }
    }

    /** Sendet einen Befehl und liefert die Antwort ohne Echo und Prompt. */
    suspend fun send(command: String, timeoutMs: Long = 3000): String = mutex.withLock { sendLocked(command, timeoutMs) }

    /**
     * Mehrere Befehle am Stück, ohne dass Live-Abfragen dazwischenfunken
     * (wichtig, wenn ATSH die Adresse umstellt). [finally] läuft immer, z. B. um die Adresse zurückzusetzen.
     */
    suspend fun sendAll(commands: List<String>, finally: List<String> = emptyList(), timeoutMs: Long = 5000): List<String> =
        mutex.withLock {
            try {
                commands.map { sendLocked(it, timeoutMs) }
            } finally {
                finally.forEach { runCatching { sendLocked(it, timeoutMs) } }
            }
        }

    private suspend fun sendLocked(command: String, timeoutMs: Long): String {
        val cmd = command.trim().uppercase()
        ReadOnlyGuard.check(cmd)
        while (chars.tryReceive().isSuccess) { /* Reste verwerfen */ }
        log("→ $cmd")
        transport.write("$cmd\r".encodeToByteArray())
        val sb = StringBuilder()
        val done = withTimeoutOrNull(timeoutMs) {
            while (true) {
                val c = chars.receive()
                if (c == '>') break
                sb.append(c)
            }
            true
        }
        val text = sb.toString()
            .replace("\u0000", "")
            .lines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(cmd, ignoreCase = true) } // Echo entfernen
            .joinToString("\n")
        log("← ${text.ifEmpty { "(leer)" }}${if (done == null) "  [Timeout]" else ""}")
        if (done == null && text.isEmpty()) throw ObdException("Keine Antwort auf $cmd")
        return text
    }

    /** Standard-Initialisierung. Liefert Adapter-Version und Protokoll. */
    suspend fun initialize(): Pair<String, String> {
        // Kein „ATZ“ als Erstes: Manche Bluetooth-Adapter (z. B. Carly) starten dabei komplett neu und trennen die
        // Verbindung. „ATD“ setzt die Einstellungen genauso zurück, ohne Neustart. ATZ nur, wenn ATI nichts liefert.
        val ati = runCatching { send("ATI", 3000) }.getOrDefault("")
        val versionText = if (ati.contains("ELM", true) || ati.contains("STN", true)) ati else send("ATZ", 5000)
        val version = versionText.lines().lastOrNull { it.contains("ELM", true) || it.contains("STN", true) } ?: "unbekannt"
        send("ATD"); send("ATE0"); send("ATL0"); send("ATS0"); send("ATH0"); send("ATSP0")
        // Erste Abfrage löst die Protokollsuche aus ("SEARCHING..."), daher langer Timeout.
        send("0100", 10_000)
        val protocol = runCatching { send("ATDP") }.getOrDefault("?")
        return version to protocol
    }
}

/**
 * Lässt nur lesende Befehle durch. Schreib-, Codier-, Lösch- und Steuerbefehle werden blockiert.
 * Fehlercodes löschen (Mode 04) ist absichtlich gesperrt.
 */
object ReadOnlyGuard {
    private val allowedServices = setOf(
        "01", // aktuelle Daten
        "02", // Freeze Frame
        "03", // gespeicherte Fehlercodes lesen
        "06", // Testergebnisse
        "07", // ausstehende Fehlercodes
        "09", // Fahrzeuginfo (VIN)
        "0A", // permanente Fehlercodes
        "22", // UDS ReadDataByIdentifier
        "19", // UDS ReadDTCInformation
    )
    private val allowedAt = listOf(
        "Z", "WS", "I", "@1", "E0", "E1", "L0", "L1", "S0", "S1", "H0", "H1", "SP", "TP", "DP", "DPN", "RV",
        "SH", "CRA", "AR", "AT0", "AT1", "AT2", "ST", "CAF0", "CAF1", "D", "M0", "PC",
    )

    private val sessionCommands = setOf("1001", "1003", "3E00", "3E80")

    fun check(cmd: String) {
        val c = cmd.replace(" ", "").uppercase()
        if (c.isEmpty()) throw ObdException("Leerer Befehl")
        if (c.startsWith("AT")) {
            val rest = c.removePrefix("AT")
            if (allowedAt.any { rest.startsWith(it) }) return
            throw ObdException("AT-Befehl gesperrt (nur Lesen erlaubt): $cmd")
        }
        if (!c.all { it.isDigit() || it in 'A'..'F' }) throw ObdException("Ungültiger Befehl: $cmd")
        // Diagnosesitzung wechseln (Standard/erweitert) und „Tester anwesend“: ändern nichts am Auto,
        // manche Messwerte gibt das Kombiinstrument nur in der erweiterten Sitzung heraus.
        if (c in sessionCommands) return
        if (c.length >= 2 && c.substring(0, 2) in allowedServices) return
        throw ObdException("Befehl gesperrt, App ist nur lesend: $cmd")
    }
}
