package de.autoapp.obd

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/** Ein Messpunkt während der Leistungsmessung. [speedKmh] nur bei jeder paar Abfragen. */
data class DynoSample(val tMs: Long, val rpm: Double, val speedKmh: Double? = null)

/**
 * Leistungsmessung wie auf dem Prüfstand – aus einer Beschleunigung in einem Gang:
 * Aus Drehzahl und Tempo ergibt sich die Übersetzung; damit wird die Drehzahl (fein aufgelöst) zum Tempo.
 * Kraft = Masse × Beschleunigung + Luftwiderstand + Rollwiderstand; Leistung = Kraft × Tempo.
 * Das ist die Leistung am Rad; durch den Wirkungsgrad des Antriebs geteilt ergibt sich die Motorleistung.
 * Drehmoment = Leistung ÷ Winkelgeschwindigkeit des Motors.
 */
object Dyno {
    data class Params(
        val massKg: Double,
        /** Luftwiderstand cw × Stirnfläche (Golf 7: ca. 0,3 × 2,2 m²). */
        val cdA: Double = 0.65,
        val rollCoeff: Double = 0.012,
        /** Wirkungsgrad Motor → Rad (Schaltgetriebe/DSG Frontantrieb ca. 85 %). */
        val drivetrain: Double = 0.85,
        val airDensity: Double = 1.2,
    )

    data class Point(val rpm: Int, val ps: Double, val nm: Double)

    data class Result(
        val points: List<Point>,
        val peakPs: Double, val peakPsRpm: Int,
        val peakNm: Double, val peakNmRpm: Int,
        /** Ausgewerteter Drehzahlbereich. */
        val fromRpm: Int, val toRpm: Int,
    )

    sealed interface Outcome {
        data class Ok(val result: Result) : Outcome
        data class Failed(val reason: String) : Outcome
    }

    private const val G = 9.81
    const val WATT_PER_PS = 735.5

    fun compute(samples: List<DynoSample>, p: Params): Outcome {
        if (samples.size < 10) return Outcome.Failed("Zu wenige Messpunkte – länger Gas geben")
        val rise = longestRise(samples) ?: return Outcome.Failed("Kein gleichmäßiger Anstieg der Drehzahl gefunden – im selben Gang durchbeschleunigen")
        // Anfang (Gas geben) und Ende (Gas weg) abschneiden – dort ist nicht Vollgas
        val lo = rise.first().rpm + 150
        val hi = rise.last().rpm - 100
        val seg = rise.filter { it.rpm in lo..hi }.takeIf { it.size >= 8 } ?: rise
        val span = seg.last().rpm - seg.first().rpm
        if (span < 800) return Outcome.Failed("Drehzahl stieg nur um ${span.roundToInt()} 1/min – mindestens 1000 1/min am Stück")
        if (seg.last().tMs - seg.first().tMs < 1500) return Outcome.Failed("Messung zu kurz – in einem höheren Gang messen (z. B. 3.)")

        // Übersetzung: Tempo (m/s) je Umdrehung/min, Median über die Punkte mit Tempo
        val ratios = seg.mapNotNull { s -> s.speedKmh?.takeIf { it >= 10 && s.rpm > 500 }?.let { it / 3.6 / s.rpm } }.sorted()
        if (ratios.size < 3) return Outcome.Failed("Zu wenig Tempo-Werte – erst ab ca. 20 km/h messen")
        val k = ratios[ratios.size / 2]
        val spread = (ratios.last() - ratios.first()) / k
        if (spread > 0.35) return Outcome.Failed("Drehzahl und Tempo passen nicht zusammen – Kupplung oder Gangwechsel während der Messung?")

        // Beschleunigung per Ausgleichsgerade über ±0,4 s, dann Leistung je Punkt
        val raw = mutableListOf<Point>()
        for (i in seg.indices) {
            val t0 = seg[i].tMs
            val win = seg.filter { abs(it.tMs - t0) <= 400 }
            if (win.size < 4) continue
            val a = slope(win.map { (it.tMs - t0) / 1000.0 }, win.map { it.rpm * k })
            val v = seg[i].rpm * k
            val force = p.massKg * a + 0.5 * p.airDensity * p.cdA * v * v + p.rollCoeff * p.massKg * G
            val engineW = force * v / p.drivetrain
            val omega = seg[i].rpm * 2 * PI / 60
            if (engineW <= 0 || omega <= 0) continue
            raw += Point(seg[i].rpm.roundToInt(), engineW / WATT_PER_PS, engineW / omega)
        }
        if (raw.size < 5) return Outcome.Failed("Zu wenige auswertbare Punkte")

        // Je 100 1/min mitteln – glättet die Kurve
        val points = raw.groupBy { (it.rpm / 100) * 100 + 50 }.entries.sortedBy { it.key }.map { (rpm, l) ->
            Point(rpm, l.map { it.ps }.average(), l.map { it.nm }.average())
        }
        val maxPs = points.maxBy { it.ps }
        val maxNm = points.maxBy { it.nm }
        return Outcome.Ok(Result(points, maxPs.ps, maxPs.rpm, maxNm.nm, maxNm.rpm, seg.first().rpm.roundToInt(), seg.last().rpm.roundToInt()))
    }

    /** Längster Abschnitt, in dem die Drehzahl steigt (kleine Rückgänger durch Messrauschen erlaubt). */
    fun longestRise(s: List<DynoSample>): List<DynoSample>? {
        var best: IntRange? = null
        var start = 0
        var peak = s[0].rpm
        for (i in 1..s.size) {
            val end = i == s.size || s[i].rpm < peak - 120
            if (end) {
                // Ende am höchsten Punkt dieses Abschnitts
                val last = (start until i).maxBy { s[it].rpm }
                if (last > start) {
                    val r = start..last
                    val len = s[r.last].rpm - s[r.first].rpm
                    if (best == null || len > s[best.last].rpm - s[best.first].rpm) best = r
                }
                if (i < s.size) { start = i; peak = s[i].rpm }
            } else if (s[i].rpm > peak) peak = s[i].rpm
        }
        return best?.let { r -> s.subList(r.first, r.last + 1) }?.takeIf { it.size >= 8 }
    }

    private fun slope(x: List<Double>, y: List<Double>): Double {
        val mx = x.average(); val my = y.average()
        var num = 0.0; var den = 0.0
        for (i in x.indices) { num += (x[i] - mx) * (y[i] - my); den += (x[i] - mx) * (x[i] - mx) }
        return if (den == 0.0) 0.0 else num / den
    }
}
