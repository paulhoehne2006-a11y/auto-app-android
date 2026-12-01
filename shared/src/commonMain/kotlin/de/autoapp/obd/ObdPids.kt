package de.autoapp.obd

import kotlin.math.roundToInt

/** Ein Standard-PID aus Mode 01 mit Umrechnung. */
data class Pid(
    val code: Int,
    val name: String,
    val unit: String,
    val bytes: Int,
    val decimals: Int = 0,
    /** Ändert sich schnell (Drehzahl, Tempo, Druck …): jede Runde lesen, sonst nur jede fünfte. */
    val fast: Boolean = false,
    val formula: (IntArray) -> Double,
) {
    val command: String get() = "01" + code.toString(16).uppercase().padStart(2, '0')
}

object ObdPids {
    private fun w(it: IntArray) = it[0] * 256 + it[1]

    val FUEL_STATUS = Pid(0x03, "Kraftstoffsystem", "", 1) { it[0].toDouble() }
    val ENGINE_LOAD = Pid(0x04, "Motorlast", "%", 1, fast = true) { it[0] * 100.0 / 255 }
    val COOLANT = Pid(0x05, "Kühlwasser", "°C", 1) { it[0] - 40.0 }
    val STFT1 = Pid(0x06, "Gemisch kurz (Bank 1)", "%", 1, 1) { (it[0] - 128) * 100.0 / 128 }
    val LTFT1 = Pid(0x07, "Gemisch lang (Bank 1)", "%", 1, 1) { (it[0] - 128) * 100.0 / 128 }
    val FUEL_PRESSURE = Pid(0x0A, "Kraftstoffdruck", "kPa", 1) { it[0] * 3.0 }
    val MAP = Pid(0x0B, "Saugrohrdruck", "kPa", 1, fast = true) { it[0].toDouble() }
    val RPM = Pid(0x0C, "Drehzahl", "1/min", 2, fast = true) { w(it) / 4.0 }
    val SPEED = Pid(0x0D, "Tempo", "km/h", 1, fast = true) { it[0].toDouble() }
    val TIMING = Pid(0x0E, "Zündwinkel", "°", 1, 1) { it[0] / 2.0 - 64 }
    val INTAKE_TEMP = Pid(0x0F, "Ansaugluft", "°C", 1) { it[0] - 40.0 }
    val MAF = Pid(0x10, "Luftmasse", "g/s", 2, 1, fast = true) { w(it) / 100.0 }
    val THROTTLE = Pid(0x11, "Drosselklappe", "%", 1) { it[0] * 100.0 / 255 }
    val RUNTIME = Pid(0x1F, "Laufzeit seit Start", "s", 2) { w(it).toDouble() }
    val DIST_MIL = Pid(0x21, "Strecke mit Warnlampe", "km", 2) { w(it).toDouble() }
    val RAIL_PRESSURE_REL = Pid(0x22, "Raildruck (rel.)", "kPa", 2) { w(it) * 0.079 }
    val RAIL_PRESSURE = Pid(0x23, "Raildruck", "bar", 2, fast = true) { w(it) / 10.0 }
    val EGR = Pid(0x2C, "AGR (Soll)", "%", 1) { it[0] * 100.0 / 255 }
    val EGR_ERROR = Pid(0x2D, "AGR-Abweichung", "%", 1) { (it[0] - 128) * 100.0 / 128 }
    val FUEL_LEVEL = Pid(0x2F, "Tankfüllstand", "%", 1) { it[0] * 100.0 / 255 }
    val WARMUPS = Pid(0x30, "Warmläufe seit Löschen", "", 1) { it[0].toDouble() }
    val DIST_CLEARED = Pid(0x31, "Strecke seit Fehler löschen", "km", 2) { w(it).toDouble() }
    val BARO = Pid(0x33, "Luftdruck", "kPa", 1) { it[0].toDouble() }
    val CAT_TEMP = Pid(0x3C, "Kat-Temperatur", "°C", 2) { w(it) / 10.0 - 40 }
    val MODULE_VOLTAGE = Pid(0x42, "Steuergerät-Spannung", "V", 2, 1) { w(it) / 1000.0 }
    val ABS_LOAD = Pid(0x43, "Absolute Last", "%", 2) { w(it) * 100.0 / 255 }
    val LAMBDA = Pid(0x44, "Lambda (Soll)", "", 2, 2) { w(it) / 32768.0 }
    val REL_THROTTLE = Pid(0x45, "Drosselklappe (rel.)", "%", 1) { it[0] * 100.0 / 255 }
    val AMBIENT = Pid(0x46, "Außentemperatur", "°C", 1) { it[0] - 40.0 }
    val PEDAL_D = Pid(0x49, "Gaspedal", "%", 1, fast = true) { it[0] * 100.0 / 255 }
    val PEDAL_E = Pid(0x4A, "Gaspedal (2)", "%", 1) { it[0] * 100.0 / 255 }
    val THROTTLE_CMD = Pid(0x4C, "Drosselklappe (Soll)", "%", 1) { it[0] * 100.0 / 255 }
    val OIL_TEMP = Pid(0x5C, "Öltemperatur", "°C", 1) { it[0] - 40.0 }
    val FUEL_RATE = Pid(0x5E, "Verbrauch", "l/h", 2, 1, fast = true) { w(it) / 20.0 }
    val TORQUE_DEMAND = Pid(0x61, "Drehmoment (Wunsch)", "%", 1, fast = true) { it[0] - 125.0 }
    val TORQUE_ACTUAL = Pid(0x62, "Drehmoment (Ist)", "%", 1, fast = true) { it[0] - 125.0 }
    val TORQUE_REF = Pid(0x63, "Drehmoment (Referenz)", "Nm", 2) { w(it).toDouble() }

    /** Kilometerstand, nur bei neueren Autos (ab ca. 2019). */
    val ODOMETER = Pid(0xA6, "Kilometerstand", "km", 4) {
        ((it[0].toLong() shl 24) or (it[1].toLong() shl 16) or (it[2].toLong() shl 8) or it[3].toLong()) / 10.0
    }

    /** Alle Standardwerte; angezeigt und gelesen werden nur die, die das Auto meldet. */
    val LIVE = listOf(
        RPM, SPEED, MAP, RAIL_PRESSURE, ENGINE_LOAD, PEDAL_D, FUEL_RATE, TORQUE_ACTUAL, TORQUE_DEMAND, MAF,
        COOLANT, OIL_TEMP, INTAKE_TEMP, AMBIENT, CAT_TEMP, FUEL_LEVEL, THROTTLE, THROTTLE_CMD, REL_THROTTLE,
        EGR, EGR_ERROR, ABS_LOAD, LAMBDA, TIMING, STFT1, LTFT1, FUEL_PRESSURE, RAIL_PRESSURE_REL, PEDAL_E,
        TORQUE_REF, MODULE_VOLTAGE, BARO, RUNTIME, DIST_MIL, DIST_CLEARED, WARMUPS,
    )

    /** Ladedruck (Überdruck) in bar aus Saugrohrdruck minus Luftdruck (ohne Luftdruck-Wert: 1013 hPa). */
    fun boostBar(mapKpa: Double?, baroKpa: Double?): Double? = mapKpa?.let { (it - (baroKpa ?: 101.3)) / 100.0 }

    fun format(pid: Pid, value: Double): String =
        if (pid.decimals == 0) value.roundToInt().toString()
        else {
            var f = 1.0
            repeat(pid.decimals) { f *= 10 }
            ((value * f).roundToInt() / f).toString()
        }
}

object ObdParser {
    private val NO_DATA = listOf("NO DATA", "UNABLE TO CONNECT", "CAN ERROR", "BUS INIT", "STOPPED", "ERROR", "?")

    fun isNoData(response: String): Boolean = NO_DATA.any { response.contains(it, ignoreCase = true) }

    /**
     * Zerlegt eine Antwort (auch mehrzeilig / ISO-TP mit "0:", "1:" Präfix) in Hex-Bytes.
     * "SEARCHING..." und ähnliche Statuszeilen werden ignoriert.
     */
    fun hexBytes(response: String): IntArray {
        val lines = response.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.contains("SEARCHING", true) }
        val isMultiFrame = lines.any { Regex("^[0-9A-F]:").containsMatchIn(it.replace(" ", "")) }
        val hex = StringBuilder()
        for (raw in lines) {
            var line = raw.replace(" ", "").uppercase()
            if (isMultiFrame) {
                val m = Regex("^([0-9A-F]):(.*)$").find(line)
                if (m == null) continue // Längenzeile (z. B. "014") überspringen
                line = m.groupValues[2]
            }
            if (!line.all { it.isDigit() || it in 'A'..'F' }) continue
            // Einzelrahmen mit Längenangabe davor (z. B. Carly: „06 41 00 98 3B A0 13 00“):
            // Länge weg, Füllbytes dahinter weg.
            if (!isMultiFrame && line.length == 16) {
                val len = line.substring(0, 2).toInt(16)
                val first = line.substring(2, 4).toInt(16)
                if (len in 1..7 && (first >= 0x40 || first == 0x7F)) line = line.substring(2, 2 + len * 2)
            }
            hex.append(line)
        }
        val s = hex.toString()
        val all = IntArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16) }
        return if (isMultiFrame) all else rawFrames(lines) ?: all
    }

    /**
     * Rohe ISO-TP-Rahmen, wie der Carly lange Antworten zeigt: erste Zeile „10 LL …“ (LL = Länge),
     * danach „21 …“, „22 …“. Gibt nur die Nutzdaten zurück, oder null, wenn es keine solchen Rahmen sind.
     */
    private fun rawFrames(lines: List<String>): IntArray? {
        val frames = lines.map { it.replace(" ", "").uppercase() }
            .filter { l -> l.length == 16 && l.all { it.isDigit() || it in 'A'..'F' } }
        if (frames.size < 2 || frames[0][0] != '1') return null
        if (frames.drop(1).any { it[0] != '2' }) return null
        val bytes = frames.map { f -> IntArray(8) { f.substring(it * 2, it * 2 + 2).toInt(16) } }
        val len = ((bytes[0][0] and 0x0F) shl 8) or bytes[0][1]
        val data = bytes[0].drop(2) + bytes.drop(1).flatMap { it.drop(1) }
        return data.take(len).toIntArray()
    }

    /** Daten-Bytes für eine Mode-01-Antwort (nach "41 xx"). null bei NO DATA. */
    fun mode01Data(response: String, pid: Int): IntArray? {
        if (isNoData(response)) return null
        val lines = response.lines()
        for (line in lines) {
            val b = hexBytes(line)
            if (b.size >= 2 && b[0] == 0x41 && b[1] == pid) return b.copyOfRange(2, b.size)
            // Manche Adapter (z. B. Carly) setzen die Rahmenlänge davor und füllen auf 8 Byte auf:
            // „06 41 00 98 3B A0 13 00“ → Länge 6, Daten 98 3B A0 13, Rest ist Füllung.
            if (b.size >= 3 && b[0] in 2..7 && b[1] == 0x41 && b[2] == pid) {
                return b.copyOfRange(3, minOf(b.size, 1 + b[0]))
            }
        }
        return null
    }

    /** Bitmap aus 0100/0120/0140: welche PIDs der Motor unterstützt. */
    fun supportedPids(response: String, base: Int): Set<Int> {
        val data = mode01Data(response, base) ?: return emptySet()
        val result = mutableSetOf<Int>()
        for (i in 0 until minOf(4, data.size)) {
            for (bit in 0 until 8) {
                if (data[i] and (0x80 shr bit) != 0) result += base + i * 8 + bit + 1
            }
        }
        return result
    }

    /** Fehlercodes aus Mode 03/07/0A. */
    fun dtcs(response: String, responseService: Int = 0x43): List<String> {
        if (isNoData(response)) return emptyList()
        val all = hexBytes(response)
        val start = all.indexOf(responseService)
        if (start < 0) return emptyList()
        var data = all.copyOfRange(start + 1, all.size)
        // Bei CAN steht vor den Codes die Anzahl (ungerade Byte-Zahl).
        if (data.size % 2 == 1) data = data.copyOfRange(1, data.size)
        val codes = mutableListOf<String>()
        var i = 0
        while (i + 1 < data.size) {
            val a = data[i]; val b = data[i + 1]
            i += 2
            if (a == 0 && b == 0) continue
            if (a == responseService && codes.isNotEmpty()) continue
            val letter = "PCBU"[(a shr 6) and 0x3]
            val d1 = (a shr 4) and 0x3
            val rest = ((a and 0x0F) shl 8 or b).toString(16).uppercase().padStart(3, '0')
            codes += "$letter$d1$rest"
        }
        return codes.distinct()
    }

    /** "12.6V" -> 12.6 */
    fun voltage(response: String): Double? =
        Regex("(\\d+(?:\\.\\d+)?)\\s*V", RegexOption.IGNORE_CASE).find(response)?.groupValues?.get(1)?.toDoubleOrNull()
}
