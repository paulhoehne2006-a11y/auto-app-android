package de.autoapp.obd

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

/**
 * Fahrtenschreiber für die Kennungssuche (nur VW-Konzern, nur lesend).
 *
 * Reichweite und Durchschnittsverbrauch rechnet das Kombiinstrument selbst. In welcher Kennung sie stehen,
 * ist für den Golf 7 nirgends dokumentiert. Darum:
 * - einmal (je [SEARCH_VERSION]) eine große Suche im Kombi, auch in der erweiterten Diagnosesitzung
 *   (10 03 – wie VCDS/OBDeleven beim Messwerte-Lesen), und im Motorsteuergerät; Treffer in `kennungen.txt`,
 * - danach während der Fahrt jede Minute eine Zeile mit allen Treffern in `fahrdaten.csv`.
 * Aus dem Verlauf (Reichweite sinkt mit den Kilometern, Verbrauch passt zum Tank) lassen sich die
 * richtigen Kennungen eindeutig ablesen.
 */
internal class DriveRecorder(directory: String?, private val log: (String) -> Unit) {
    private val csv = directory?.let { Path(it, "fahrdaten.csv") }
    private val hitsFile = directory?.let { Path(it, "kennungen.txt") }

    /** Gefundene Kennungen: Kombi normal, Kombi erweiterte Sitzung, Motor. */
    private var kombi: List<String> = DEFAULT_KOMBI
    private var kombiExt: List<String> = emptyList()
    private var engine: List<String> = emptyList()
    private var searched = false

    init {
        load()
    }

    val searchDone: Boolean get() = searched || csv == null

    private fun load() {
        val f = hitsFile ?: return
        runCatching {
            if (!SystemFileSystem.exists(f)) return
            val lines = SystemFileSystem.source(f).buffered().use { it.readString() }.lines()
            if (lines.firstOrNull() != "SUCHE $SEARCH_VERSION") return
            fun dids(tag: String) = lines.filter { it.startsWith("$tag ") }.map { it.split(" ")[1] }
                .filter { it !in SKIP }
            kombi = dids("K").ifEmpty { DEFAULT_KOMBI }
            kombiExt = dids("X")
            engine = dids("M")
            searched = true
        }
    }

    /** Große Suche. Bricht ab (ohne sich als erledigt zu merken), wenn die Steuergeräte schweigen. */
    suspend fun search(e: Elm327) {
        log("— Suche Kennungen für Reichweite und Verbrauch (nur lesen, dauert einige Minuten) —")
        val quiet = e.log
        e.log = {}
        try {
            val all22 = (0x2200..0x22FF).map(::hex)
            val k = sweep(e, "714", "77E", all22, extended = false) ?: return
            val x = sweep(e, "714", "77E", all22 + (0x2300..0x24FF).map(::hex) + listOf("2299"), extended = true)
                ?: return
            val m = sweep(e, "7E0", "7E8", (0x1100..0x11FF).map(::hex) + ENGINE_EXTRA, extended = false) ?: return
            // In der erweiterten Sitzung nur das, was es normal nicht gibt
            val xNew = x.filterKeys { it !in k }
            val text = buildString {
                appendLine("SUCHE $SEARCH_VERSION")
                k.forEach { (d, v) -> appendLine("K $d $v") }
                xNew.forEach { (d, v) -> appendLine("X $d $v") }
                m.forEach { (d, v) -> appendLine("M $d $v") }
            }
            hitsFile?.let { f -> SystemFileSystem.sink(f).buffered().use { it.writeString(text) } }
            kombi = k.filter { it.value.split(" ").size <= 4 }.keys.filter { it !in SKIP }.ifEmpty { DEFAULT_KOMBI }
            kombiExt = xNew.filter { it.value.split(" ").size <= 4 }.keys.toList()
            engine = m.filter { it.value.split(" ").size <= 4 }.keys.toList()
            searched = true
            log("Suche fertig: Kombi ${k.size}, Kombi erweitert ${xNew.size}, Motor ${m.size} Kennungen")
            xNew.forEach { (d, v) -> log("  Kombi erweitert $d: $v") }
            m.forEach { (d, v) -> log("  Motor $d: $v") }
        } finally {
            e.log = quiet
        }
    }

    /** Liefert die positiven Antworten je Kennung, null wenn das Steuergerät gar nicht antwortet. */
    private suspend fun sweep(e: Elm327, header: String, filter: String, dids: List<String>, extended: Boolean): Map<String, String>? {
        val hits = linkedMapOf<String, String>()
        var answered = false
        for (chunk in dids.chunked(32)) {
            val pre = listOf("ATSH$header", "ATCRA$filter") + (if (extended) listOf("1003") else emptyList())
            val answers = runCatching {
                e.sendAll(pre + chunk.map { "22$it" }, finally = (if (extended) listOf("1001") else emptyList()) + VwTests.reset)
            }.getOrNull() ?: continue
            chunk.forEachIndexed { i, did ->
                val a = answers[pre.size + i]
                val hex = a.replace(" ", "").replace("\n", "").uppercase()
                if (hex.contains("62$did") || hex.contains("7F22")) answered = true
                VwTests.payload(VwTest("", header, filter, did), a)?.takeIf { it.isNotEmpty() }
                    ?.let { hits[did] = it.joinToString(" ") }
            }
            // Erster Block ganz ohne Antwort: Zündung aus oder kein VW-Steuergerät – nicht weiter fragen
            if (!answered) return null
        }
        return hits
    }

    /** Eine Zeile Fahrdaten: Zeit; km; Tank; Tempo; Drehzahl; Kombi-, erweiterte und Motor-Kennungen (roh). */
    suspend fun record(e: Elm327, time: String, km: Double?, fuel: Double?, speed: Double?, rpm: Double?) {
        val f = csv ?: return
        val k = read(e, "714", "77E", kombi, extended = false)
        val x = if (kombiExt.isEmpty()) "" else read(e, "714", "77E", kombiExt, extended = true)
        val m = if (engine.isEmpty()) "" else read(e, "7E0", "7E8", engine, extended = false)
        val line = listOf(time, km?.toLong(), fuel, speed?.toLong(), rpm?.toLong(), k, x, m).joinToString(";") { it?.toString() ?: "" }
        runCatching {
            val size = if (SystemFileSystem.exists(f)) SystemFileSystem.metadataOrNull(f)?.size ?: 0 else 0
            if (size > MAX_BYTES) return
            SystemFileSystem.sink(f, append = true).buffered().use {
                if (size == 0L) it.writeString("zeit;km;tank;tempo;drehzahl;kombi;kombi_erweitert;motor\n")
                it.writeString(line + "\n")
            }
        }
    }

    private suspend fun read(e: Elm327, header: String, filter: String, dids: List<String>, extended: Boolean): String {
        val out = mutableListOf<String>()
        for (chunk in dids.chunked(32)) {
            val pre = listOf("ATSH$header", "ATCRA$filter") + (if (extended) listOf("1003") else emptyList())
            val answers = runCatching {
                e.sendAll(pre + chunk.map { "22$it" }, finally = (if (extended) listOf("1001") else emptyList()) + VwTests.reset)
            }.getOrNull() ?: continue
            chunk.forEachIndexed { i, did ->
                VwTests.payload(VwTest("", header, filter, did), answers[pre.size + i])?.takeIf { it.isNotEmpty() }
                    ?.let { out += "$did=${it.joinToString("")}" }
            }
        }
        return out.joinToString(",")
    }

    private companion object {
        const val SEARCH_VERSION = 1
        const val MAX_BYTES = 3_000_000L

        fun hex(v: Int) = v.toString(16).uppercase().padStart(4, '0')

        /** Uhrzeit/Datum und reine Kennfelder: nicht mitschreiben. */
        val SKIP = setOf("2216", "2217", "2238", "2239", "223A", "223B", "223C")

        /** Kombi-Treffer aus der ersten Suche im Golf 7 (2200–22FF, normale Sitzung). */
        val DEFAULT_KOMBI = listOf(
            "2203", "220C", "2232", "2233", "2234", "2236", "2243", "2244", "2245", "2246", "2247", "2248",
            "224A", "224B", "2260", "2261", "2281", "2288", "228C", "2292", "2293", "22A0", "22A1", "22A4",
            "22A5", "22A6", "22A7", "22D0", "22D1", "22D2", "22D4", "22D5", "22D6",
        )

        /** Motor (MQB, aus Forenlisten, unbestätigt): Einspritzmenge, Kraftstoff seit Regeneration, Öltemperatur. */
        val ENGINE_EXTRA = listOf("1AC1", "1AC2", "2005", "2006", "F45E", "F42F", "F4A6")
    }
}

/**
 * Verbindungsprotokoll in `verbindung.log` (ohne die einzelnen Befehle): Verbinden, Zündung an/aus, Abstellen,
 * Hintergrund. So lässt sich später nachvollziehen, warum etwas nicht erkannt wurde. Höchstens ca. 200 KB.
 */
internal class EventLog(directory: String?) {
    private val file = directory?.let { Path(it, "verbindung.log") }

    fun add(line: String) {
        val f = file ?: return
        if (line.startsWith("→") || line.startsWith("←")) return
        runCatching {
            val size = if (SystemFileSystem.exists(f)) SystemFileSystem.metadataOrNull(f)?.size ?: 0 else 0
            if (size > 200_000) {
                val keep = SystemFileSystem.source(f).buffered().use { it.readString() }.takeLast(100_000)
                SystemFileSystem.sink(f).buffered().use { it.writeString(keep.substringAfter('\n')) }
            }
            SystemFileSystem.sink(f, append = true).buffered().use {
                it.writeString("${de.autoapp.obd.data.now().toString().take(19)} $line\n")
            }
        }
    }
}
