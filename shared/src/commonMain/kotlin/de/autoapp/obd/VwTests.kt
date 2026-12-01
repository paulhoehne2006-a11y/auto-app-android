package de.autoapp.obd

/**
 * VW-spezifische Lese-Tests (UDS 22 = ReadDataByIdentifier) für den Golf 7.
 * Ob das Steuergerät die Kennung liefert, ist unsicher – genau das sollen die Tests zeigen.
 * Alle Befehle gehen durch den [ReadOnlyGuard].
 */
data class VwTest(
    val label: String,
    /** Steuergerät-Adresse (ATSH) und Antwortfilter (ATCRA). */
    val header: String,
    val filter: String,
    val did: String,
)

object VwTests {
    /** Nach jedem Test: Adapter auf Standard (Adresse, Filter) und wieder wie beim Verbinden einstellen. */
    val reset = listOf("ATD", "ATE0", "ATL0", "ATS0", "ATH0")

    val all = listOf(
        VwTest("Kilometerstand (Motor)", "7E0", "7E8", "295A"),
        VwTest("Tank (Motor)", "7E0", "7E8", "2206"),
        VwTest("Tank (Kombi)", "714", "77E", "2206"),
        VwTest("Reichweite (Kombi)", "714", "77E", "2294"),
    )

    /**
     * Mögliche Kennungen für Kilometerstand, Tank und Reichweite bei VW-Konzern-Autos (MQB/PQ).
     * F4xx sind die OBD-Standardwerte über UDS (F4A6 = Kilometerstand, F42F = Tank).
     * Die Suche probiert alle durch und zeigt, welche das Auto liefert.
     */
    val candidates = listOf(
        VwTest("Kilometerstand (Motor, Standard)", "7E0", "7E8", "F4A6"),
        VwTest("Tank (Motor, Standard)", "7E0", "7E8", "F42F"),
        VwTest("Kilometerstand (Motor)", "7E0", "7E8", "295A"),
        VwTest("Kilometerstand (Motor 2)", "7E0", "7E8", "2203"),
        VwTest("Kilometerstand (Kombi)", "714", "77E", "2203"),
        VwTest("Kilometerstand (Kombi 2)", "714", "77E", "295A"),
        VwTest("Tank (Kombi)", "714", "77E", "2206"),
        VwTest("Tank Liter (Kombi)", "714", "77E", "2209"),
        VwTest("Reichweite (Kombi)", "714", "77E", "2294"),
        VwTest("Reichweite (Kombi 2)", "714", "77E", "2296"),
        VwTest("Kilometerstand (Gateway)", "710", "77A", "2203"),
        VwTest("Kilometerstand (Gateway 2)", "710", "77A", "295A"),
        VwTest("Service-Intervall (Kombi)", "714", "77E", "2203"),
    ).distinctBy { it.header + it.did }

    /** Kilometerstand im Kombiinstrument (MQB, z. B. Golf 7): 3 Byte in km. Im Auto bestätigt. */
    val odometer = VwTest("Kilometerstand (Kombi)", "714", "77E", "2203")

    /**
     * Tankfüllstand im Kombiinstrument (Golf 7): 1 Byte. Im Auto: 20 bei Nadel ≈ ¼ und 180 km Reichweite.
     * Ob es Prozent oder Liter sind, zeigt das nächste Volltanken (Prozent → ca. 100, Liter → ca. 50).
     */
    val fuel = VwTest("Tank (Kombi)", "714", "77E", "22D4")

    fun fuelValue(answer: String): Double? {
        val data = payload(fuel, answer) ?: return null
        if (data.size != 1) return null
        return data[0].toInt(16).takeIf { it in 0..100 }?.toDouble()
    }

    /** Hersteller-Kennungen (Anfang der Fahrgestellnummer) des VW-Konzerns: VW, Audi, Škoda, Seat/Cupra. */
    private val vwGroupWmi = setOf("WVW", "WVG", "WV1", "WV2", "WAU", "WUA", "TMB", "VSS", "VWV", "1VW", "3VW", "9BW")

    /** VW-Konzern laut Fahrgestellnummer; ohne Fahrgestellnummer wird es probiert (die Antwort wird geprüft). */
    fun mayBeVwGroup(vin: String?): Boolean = vin == null || vin.length < 3 || vin.take(3).uppercase() in vwGroupWmi

    /** Kilometerstand aus der Antwort auf [odometer], nur wenn plausibel. */
    fun odometerKm(answer: String): Int? {
        val data = payload(odometer, answer) ?: return null
        if (data.size < 3) return null
        val km = data.take(3).joinToString("").toInt(16)
        return km.takeIf { it in 1..1_999_999 }
    }

    private fun hexOf(answer: String): String = answer.lines()
        .map { it.replace(" ", "").uppercase() }
        .map { it.substringAfter(':', it) } // Mehrzeilige Antworten („0: …“) zusammensetzen
        .filter { l -> l.isNotEmpty() && l.all { it.isDigit() || it in 'A'..'F' } }
        .joinToString("")

    /**
     * Datenbytes einer positiven Antwort („62 <DID> <Daten>“), ohne Füllbytes (AA/55):
     * Steht vorn die Längenangabe des Rahmens (z. B. „06 62 22 03 …“), zählt nur so viel.
     */
    fun payload(test: VwTest, answer: String): List<String>? {
        val hex = hexOf(answer)
        val positive = "62" + test.did
        val i = hex.indexOf(positive)
        if (i < 0) return null
        var data = hex.substring(i + positive.length).chunked(2).filter { it.length == 2 }
        if (i == 2) {
            val len = hex.substring(0, 2).toInt(16)
            if (len in 1..7) data = data.take((len - positive.length / 2).coerceAtLeast(0))
        }
        return data
    }

    /**
     * Wertet eine Antwort aus. Positiv: „62 <DID> <Daten>“. Negativ: „7F 22 <Code>“.
     * Liefert eine lesbare Zeile für die Konsole.
     */
    fun describe(test: VwTest, answer: String): String {
        val hex = hexOf(answer)
        val data = payload(test, answer)
        if (data != null) {
            if (data.isEmpty()) return "${test.label}: Antwort ohne Daten"
            val raw = data.joinToString(" ")
            val number = data.take(4).joinToString("").toLong(16)
            return "✓ ${test.label}: Daten $raw (als Zahl: $number)"
        }
        val neg = hex.indexOf("7F22")
        if (neg >= 0 && hex.length >= neg + 6) {
            val code = hex.substring(neg + 4, neg + 6)
            val why = when (code) {
                "11" -> "Dienst nicht unterstützt"
                "12", "31" -> "Kennung wird von diesem Steuergerät nicht geliefert"
                "22" -> "Bedingungen nicht erfüllt (Zündung an?)"
                "33" -> "Steuergerät verlangt Freischaltung"
                "78" -> "Steuergerät antwortet verzögert"
                else -> "Fehlercode $code"
            }
            return "✗ ${test.label}: $why"
        }
        if (answer.contains("NO DATA", true)) return "✗ ${test.label}: keine Antwort vom Steuergerät (NO DATA)"
        return "? ${test.label}: unerwartete Antwort „${answer.replace("\n", " ").take(60)}“"
    }
}
