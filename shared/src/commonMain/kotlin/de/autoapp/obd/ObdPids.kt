package de.autoapp.obd

import kotlin.math.roundToInt

/** Ein Standard-PID aus Mode 01 mit Umrechnung. */
data class Pid(
    val code: Int,
    val name: String,
    val unit: String,
    val bytes: Int,
    val decimals: Int = 0,
    val formula: (IntArray) -> Double,
) {
    val command: String get() = "01" + code.toString(16).uppercase().padStart(2, '0')
}

object ObdPids {
    val ENGINE_LOAD = Pid(0x04, "Motorlast", "%", 1) { it[0] * 100.0 / 255 }
    val COOLANT = Pid(0x05, "Kühlwasser", "°C", 1) { it[0] - 40.0 }
    val MAP = Pid(0x0B, "Ladedruck (abs.)", "kPa", 1) { it[0].toDouble() }
    val RPM = Pid(0x0C, "Drehzahl", "1/min", 2) { (it[0] * 256 + it[1]) / 4.0 }
    val SPEED = Pid(0x0D, "Tempo", "km/h", 1) { it[0].toDouble() }
    val INTAKE_TEMP = Pid(0x0F, "Ansaugluft", "°C", 1) { it[0] - 40.0 }
    val MAF = Pid(0x10, "Luftmasse", "g/s", 2, 1) { (it[0] * 256 + it[1]) / 100.0 }
    val THROTTLE = Pid(0x11, "Drosselklappe", "%", 1) { it[0] * 100.0 / 255 }
    val FUEL_LEVEL = Pid(0x2F, "Tankfüllstand", "%", 1) { it[0] * 100.0 / 255 }
    val BARO = Pid(0x33, "Luftdruck", "kPa", 1) { it[0].toDouble() }
    val MODULE_VOLTAGE = Pid(0x42, "Steuergerät-Spannung", "V", 2, 1) { (it[0] * 256 + it[1]) / 1000.0 }
    val AMBIENT = Pid(0x46, "Außentemperatur", "°C", 1) { it[0] - 40.0 }

    /** Kilometerstand, nur bei neueren Autos (ab ca. 2019). */
    val ODOMETER = Pid(0xA6, "Kilometerstand", "km", 4) {
        ((it[0].toLong() shl 24) or (it[1].toLong() shl 16) or (it[2].toLong() shl 8) or it[3].toLong()) / 10.0
    }

    val LIVE = listOf(RPM, SPEED, COOLANT, ENGINE_LOAD, MAF, MAP, INTAKE_TEMP, THROTTLE, FUEL_LEVEL, AMBIENT, MODULE_VOLTAGE, BARO)

    fun format(pid: Pid, value: Double): String =
        if (pid.decimals == 0) value.roundToInt().toString()
        else {
            val f = 10.0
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
            if (line.all { it.isDigit() || it in 'A'..'F' }) hex.append(line)
        }
        val s = hex.toString()
        return IntArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16) }
    }

    /** Daten-Bytes für eine Mode-01-Antwort (nach "41 xx"). null bei NO DATA. */
    fun mode01Data(response: String, pid: Int): IntArray? {
        if (isNoData(response)) return null
        val lines = response.lines()
        for (line in lines) {
            val b = hexBytes(line)
            if (b.size >= 2 && b[0] == 0x41 && b[1] == pid) return b.copyOfRange(2, b.size)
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
