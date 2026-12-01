package de.autoapp.obd

/**
 * Zusatzwerte aus VW-Steuergeräten (MQB, EA288-Diesel wie Golf 7 2.0 TDI/GTD), nur lesend über UDS 22.
 * Kennungen und Formeln aus der Golf-7-GTD-Sammlung (github.com/SaulGoodman1337/Golf7_GTD_Torque_Custom_PIDS);
 * Öltemperatur dort im Auto bestätigt, der Rest unbestätigt – darum jeder Wert mit Plausibilitätsgrenze.
 */
object VwExtras {
    /** Motorsteuergerät: Öl, Rußfilter (Temperatur vor/nach, Rußmasse gemessen/berechnet, km seit Reinigung, Status). */
    val engineDids = listOf("11BE", "11B2", "10F9", "1ABE", "2609", "1ABA", "1AD4")

    /** Mittlere Einspritzmenge je Hub (mg) – daraus der Verbrauch in l/h. */
    const val INJECTION_DID = "1139"

    /** Durchschnittsverbrauch im Kombi (0,1 l/100 km): 100 bei „10,0 l/100 km“ im Tacho. */
    val dashAvg = VwTest("Ø Verbrauch (Kombi)", "714", "77E", "2234")

    // Live-Kacheln (Kennzahl > 0xFF, damit sie nie als OBD-Standard-PID abgefragt werden)
    val OIL = Pid(0x11BE, "Öltemperatur", "°C", 2) { 0.0 }
    val FUEL_NOW = Pid(0x1139, "Verbrauch jetzt", "l/h", 2, 1) { 0.0 }
    val SOOT = Pid(0x1ABE, "Ruß im Filter", "g", 2, 1) { 0.0 }
    val DPF_TEMP = Pid(0x11B2, "Abgas vor Rußfilter", "°C", 2) { 0.0 }
    val LIVE = listOf(OIL, FUEL_NOW, SOOT, DPF_TEMP)

    /** Ab dieser Abgastemperatur vor dem Filter läuft eine Reinigung (normal unter 450 °C). */
    const val REGEN_TEMP_C = 550.0

    private fun u16(b: List<Int>) = if (b.size >= 2) b[0] * 256 + b[1] else null
    private fun s16(b: List<Int>) = u16(b)?.let { if (it >= 0x8000) it - 0x10000 else it }

    /** Wert einer Motor-Kennung, null wenn unplausibel. */
    fun value(did: String, b: List<Int>): Double? = when (did) {
        "11BE" -> u16(b)?.let { (it - 2731) / 10.0 }?.takeIf { it in -40.0..180.0 }
        "11B2", "10F9" -> u16(b)?.let { it / 10.0 - 273.1 }?.takeIf { it in -40.0..1100.0 }
        "1ABE", "2609" -> s16(b)?.let { it / 100.0 }?.takeIf { it in 0.0..200.0 }
        "1ABA" -> u16(b)?.let { it / 10.0 }?.takeIf { it in 0.0..6000.0 }
        "1AD4" -> u16(b)?.toDouble()
        "1139" -> s16(b)?.let { it / 100.0 }?.takeIf { it in -5.0..120.0 }
        else -> null
    }

    /** Verbrauch in l/h aus Einspritzmenge (mg/Hub) und Drehzahl, 4 Zylinder, Diesel 0,835 kg/l. */
    fun litersPerHour(mgPerStroke: Double, rpm: Double): Double =
        (mgPerStroke.coerceAtLeast(0.0) * rpm * 120.0 / 835_000.0)

    fun dashAvgValue(answer: String): Double? {
        val data = VwTests.payload(dashAvg, answer) ?: return null
        if (data.size != 1) return null
        return (data[0].toInt(16) / 10.0).takeIf { it in 2.0..30.0 }
    }

    /** Antwortbytes einer Kennung (nach „62 DID“), sonst null. */
    fun bytes(header: String, filter: String, did: String, answer: String): List<Int>? =
        VwTests.payload(VwTest("", header, filter, did), answer)?.takeIf { it.isNotEmpty() }?.map { it.toInt(16) }
}
