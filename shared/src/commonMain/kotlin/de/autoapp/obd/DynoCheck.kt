package de.autoapp.obd

import de.autoapp.obd.data.de
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Checkliste für die Leistungsmessung: was erfüllt sein muss und wie der Stand gerade ist.
 * Ablauf ohne aufs Handy zu schauen: Messung vorher starten, dann im 3. Gang bei niedriger Drehzahl
 * Vollgas – bei [STOP_RPM] endet die Messung von selbst.
 */
object DynoCheck {
    /** Hier endet die Messung automatisch. */
    const val STOP_RPM = 4000
    /** Darüber ist zu wenig Platz bis [STOP_RPM] für eine saubere Kurve. */
    const val START_MAX_RPM = 1800
    const val MIN_SPEED = 20
    const val WARM_C = 70

    enum class State { OK, WAIT, HINT }

    data class Item(val title: String, val value: String, val state: State, val required: Boolean)

    /**
     * km/h je 1000 1/min im 1.–6. Gang (Golf 7 2.0 TDI, 6-Gang, 225/45 R17). Nur zur Anzeige,
     * bei anderen Autos/Getrieben ist die Schätzung ungenau – darum ist der Gang keine Pflicht.
     */
    private val kmhPer1000 = listOf(9.0, 17.2, 26.8, 38.8, 49.2, 58.8)

    /** Gang aus Tempo und Drehzahl, null wenn steht/kuppelt oder nichts passt. */
    fun gear(speedKmh: Double?, rpm: Double?): Int? {
        if (speedKmh == null || rpm == null || speedKmh < 8 || rpm < 600) return null
        val v = speedKmh / rpm * 1000
        val i = kmhPer1000.indices.minBy { abs(kmhPer1000[it] - v) }
        return if (abs(kmhPer1000[i] - v) / kmhPer1000[i] < 0.18) i + 1 else null
    }

    fun items(connected: Boolean, engineOn: Boolean, coolantC: Double?, speedKmh: Double?, rpm: Double?, massKg: Int): List<Item> {
        val g = gear(speedKmh, rpm)
        val r = rpm?.roundToInt()
        return listOf(
            Item(
                "Adapter verbunden, Motor an",
                when { !connected -> "nicht verbunden"; !engineOn -> "Motor aus"; else -> "verbunden" },
                if (connected && engineOn) State.OK else State.WAIT, required = true,
            ),
            Item(
                "Motor warm (ab $WARM_C °C)",
                coolantC?.let { "${it.roundToInt()} °C" + if (it < WARM_C) " – kalt geht, warm ist genauer" else "" } ?: "–",
                when { coolantC == null -> State.WAIT; coolantC >= WARM_C -> State.OK; else -> State.HINT }, required = false,
            ),
            Item("Gewicht mit Fahrer", "${massKg.de()} kg – antippen zum Ändern", State.OK, required = true),
            Item(
                "3. Gang eingelegt",
                when (g) {
                    null -> if ((speedKmh ?: 0.0) < 8) "losfahren" else "nicht erkannt (Kupplung?)"
                    3 -> "3. Gang erkannt"
                    2, 4 -> "$g. Gang – geht auch, 3. ist am genauesten"
                    else -> "$g. Gang – bitte 3. Gang"
                },
                when (g) { 3 -> State.OK; 2, 4 -> State.HINT; else -> State.WAIT }, required = false,
            ),
            Item(
                "Rollt mit mind. $MIN_SPEED km/h",
                speedKmh?.let { "${it.roundToInt()} km/h" } ?: "–",
                if ((speedKmh ?: 0.0) >= MIN_SPEED) State.OK else State.WAIT, required = true,
            ),
            Item(
                "Drehzahl niedrig (unter ${START_MAX_RPM.de()})",
                r?.let { "${it.de()} 1/min" + if (it > START_MAX_RPM) " – Gas weg" else "" } ?: "–",
                if (r != null && r in 700..START_MAX_RPM) State.OK else State.WAIT, required = true,
            ),
        )
    }

    /** Alle Pflichtpunkte erfüllt: jetzt Vollgas. */
    fun ready(items: List<Item>) = items.filter { it.required }.all { it.state == State.OK }
}
