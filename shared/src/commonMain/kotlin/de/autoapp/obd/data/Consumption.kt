package de.autoapp.obd.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlin.math.abs
import kotlin.math.roundToLong

/** Strecke zwischen zwei Volltankungen. */
data class Segment(val end: LocalDate, val km: Int, val liters: Double, val cost: Double) {
    val litersPer100: Double get() = liters / km * 100
}

data class MonthStat(
    val year: Int,
    val month: Int,
    val label: String,
    val km: Int,
    val liters: Double,
    val cost: Double,
) {
    /** null, wenn in dem Monat keine Volltankung abgeschlossen wurde. */
    val litersPer100: Double? get() = if (km > 0) liters / km * 100 else null
}

object Consumption {
    private val MONTHS = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez")

    fun monthLabel(month: Int) = MONTHS[month - 1]

    /** Voll-zu-Voll: Liter seit der letzten Volltankung (inkl. Teilbetankungen) / gefahrene km. */
    fun segments(refuels: List<Refuel>): List<Segment> {
        val sorted = refuels.sortedBy { it.odometerKm }
        val result = mutableListOf<Segment>()
        var lastFull: Refuel? = null
        var liters = 0.0
        var cost = 0.0
        for (r in sorted) {
            if (lastFull == null) {
                if (r.fullTank) lastFull = r
                continue
            }
            liters += r.liters
            cost += r.total
            if (r.fullTank) {
                val km = r.odometerKm - lastFull.odometerKm
                if (km > 0) result += Segment(r.date, km, liters, cost)
                lastFull = r
                liters = 0.0
                cost = 0.0
            }
        }
        return result
    }

    fun average(refuels: List<Refuel>): Double? {
        val s = segments(refuels)
        val km = s.sumOf { it.km }
        return if (km > 0) s.sumOf { it.liters } / km * 100 else null
    }

    /** Die letzten [months] Monate bis einschließlich [until], älteste zuerst. */
    fun monthly(refuels: List<Refuel>, months: Int, until: LocalDate): List<MonthStat> {
        val segs = segments(refuels)
        return (months - 1 downTo 0).map { back ->
            val d = until.minus(back, DateTimeUnit.MONTH)
            val inMonth = segs.filter { it.end.year == d.year && it.end.month.number == d.month.number }
            MonthStat(
                year = d.year,
                month = d.month.number,
                label = monthLabel(d.month.number),
                km = inMonth.sumOf { it.km },
                liters = inMonth.sumOf { it.liters },
                cost = inMonth.sumOf { it.cost },
            )
        }
    }

    /** Durchschnitt laut Tacho (Kombi), wenn plausibel. */
    fun dashAverage(data: AppData): Double? = data.vehicle?.dashAvgL100?.takeIf { it in 2.0..30.0 }

    /**
     * Verbrauch für die Reichweite – so wie das Kombi rechnet: Durchschnitt laut Tacho, sonst aus den Tankbelegen,
     * sonst vom Auto gelernt, sonst ein typischer Wert (Diesel 5,5, Benzin 7,0 l/100 km).
     */
    fun rangeAverage(data: AppData): Double =
        dashAverage(data) ?: average(data.refuels)?.takeIf { it > 0 } ?: data.learnedAvg
            ?: if (data.profile.fuelType.contains("Diesel", true)) 5.5 else 7.0

    /** Bester bekannter Durchschnitt zum Anzeigen, null wenn nur geschätzt. */
    fun shownAverage(data: AppData): Double? =
        dashAverage(data) ?: average(data.refuels)?.takeIf { it > 0 } ?: data.learnedAvg

    /** Restreichweite aus Tankinhalt und Durchschnittsverbrauch. */
    fun rangeKm(data: AppData): Int? {
        val fuel = data.fuelLiters ?: return null
        return (fuel / rangeAverage(data) * 100).toInt()
    }

    /**
     * Nachtanken erkennen: Tankinhalt ist um mindestens 5 l gestiegen (Messschwankungen liegen darunter).
     * Liefert die getankten Liter (gerundet auf 0,5 l, so genau ist der Füllstand) oder null.
     */
    fun detectRefuel(oldLiters: Double?, newLiters: Double?): Double? {
        if (oldLiters == null || newLiters == null) return null
        val diff = newLiters - oldLiters
        if (diff < 5.0) return null
        return kotlin.math.round(diff * 2) / 2
    }

    data class Learn(val avg: Double?, val trackKm: Int?, val trackL: Double?)

    /**
     * Lernt den Verbrauch aus Kilometerstand und Tankinhalt vom Adapter: Nach mindestens 50 km
     * und 2 l Abnahme wird (Liter ÷ km × 100) gemittelt. Nachtanken startet die Messung neu.
     */
    fun learn(d: AppData, km: Int?, liters: Double?): Learn {
        val same = Learn(d.learnedAvg, d.fuelTrackKm, d.fuelTrackL)
        if (km == null || liters == null) return same
        val tKm = d.fuelTrackKm
        val tL = d.fuelTrackL
        if (tKm == null || tL == null || liters > tL + 2 || km < tKm) return Learn(d.learnedAvg, km, liters)
        val dKm = km - tKm
        val dL = tL - liters
        if (dKm < 50 || dL < 2) return same
        val avg = dL / dKm * 100
        if (avg !in 2.0..25.0) return Learn(d.learnedAvg, km, liters)
        return Learn(d.learnedAvg?.let { (it + avg) / 2 } ?: avg, km, liters)
    }
}

// ---------- Deutsche Zahlen- und Datumsformate ----------

/** 1234.5.de(1) -> "1.234,5" */
fun Double.de(decimals: Int): String {
    var factor = 1L
    repeat(decimals) { factor *= 10 }
    val scaled = (abs(this) * factor).roundToLong()
    val intPart = scaled / factor
    val frac = scaled % factor
    val sign = if (this < 0 && scaled != 0L) "-" else ""
    val grouped = intPart.toString().reversed().chunked(3).joinToString(".").reversed()
    return if (decimals == 0) sign + grouped else sign + grouped + "," + frac.toString().padStart(decimals, '0')
}

fun Int.de(): String = toDouble().de(0)

/** 28.11.2026 */
fun LocalDate.de(): String =
    "${day.toString().padStart(2, '0')}.${month.number.toString().padStart(2, '0')}.$year"

/** Parst "28.11.2026" (oder "28.11.26"). */
fun parseGermanDate(text: String): LocalDate? {
    val p = text.trim().split('.').map { it.trim() }
    if (p.size != 3) return null
    val d = p[0].toIntOrNull() ?: return null
    val m = p[1].toIntOrNull() ?: return null
    var y = p[2].toIntOrNull() ?: return null
    if (y < 100) y += 2000
    return runCatching { LocalDate(y, m, d) }.getOrNull()
}

/** "5,5" oder "5.5" -> 5.5 */
fun parseGermanNumber(text: String): Double? =
    text.trim().replace(" ", "").let { t ->
        // "1.234,5" -> 1234.5 ; "5.5" -> 5.5
        if (t.contains(',')) t.replace(".", "").replace(',', '.') else t
    }.toDoubleOrNull()

/** 07:05 */
fun kotlinx.datetime.LocalDateTime.hhmm(): String =
    "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
