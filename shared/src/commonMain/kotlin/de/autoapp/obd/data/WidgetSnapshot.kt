package de.autoapp.obd.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes

/**
 * Was das Widget auf dem Home- und Sperrbildschirm zeigt: Tank, Reichweite, Parkplatz.
 * Die App schreibt das als `widget.json` in den gemeinsamen Ordner (App-Gruppe), das Widget liest es nur.
 */
@Serializable
data class WidgetSnapshot(
    val name: String = "",
    val fuelPct: Int? = null,
    val fuelL: Double? = null,
    val rangeKm: Int? = null,
    /** l/100 km, mit dem die Reichweite gerechnet ist. */
    val avgL100: Double? = null,
    val lowRange: Boolean = false,
    /** ISO-Zeit (lokal), seit wann das Auto steht. */
    val parkedSince: String? = null,
    val parkAddress: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    /** ISO-Zeit (lokal), seit wann gefahren wird – dann steht es nicht. */
    val drivingSince: String? = null,
    val warning: String? = null,
) {
    fun json(): String = JSON.encodeToString(serializer(), this)

    /** Während der Fahrt nur einmal schreiben (das Widget-Budget von iOS ist knapp), sonst bei jeder Änderung. */
    val changeKey: Any get() = drivingSince ?: this

    companion object {
        private val JSON = Json { encodeDefaults = false }

        fun of(d: AppData): WidgetSnapshot {
            val tank = d.profile.tankCapacityL.takeIf { it > 0 }
            val range = Consumption.rangeKm(d)
            val parking = d.parking.takeIf { d.currentTrip == null }
            val lastTrip = d.trips.filter { it.end != null }.maxByOrNull { it.end!! }
            val address = lastTrip?.takeIf { parking != null && near(it.end!!, parking.time) }?.endAddress ?: ""
            val v = d.vehicle
            val warning = when {
                v?.milOn == true || (v?.dtcs?.isNotEmpty() == true) -> "Fehlercode"
                v?.dpfRegenActive == true -> "Rußfilter reinigt"
                else -> null
            }
            return WidgetSnapshot(
                name = d.profile.name,
                fuelPct = d.fuelLiters?.let { l -> tank?.let { (l / it * 100).roundToInt().coerceIn(0, 100) } },
                fuelL = d.fuelLiters?.let { (it * 10).roundToInt() / 10.0 },
                rangeKm = range,
                avgL100 = (Consumption.shownAverage(d) ?: Consumption.rangeAverage(d)).let { (it * 10).roundToInt() / 10.0 },
                lowRange = range != null && range <= 100,
                parkedSince = parking?.time?.toString(),
                parkAddress = address.ifEmpty { parking?.note?.takeIf { parking.lat == null } ?: "" },
                lat = parking?.lat,
                lon = parking?.lon,
                drivingSince = d.currentTrip?.start?.toString(),
                warning = warning,
            )
        }

        /** Fahrtende passt zum Parkplatz (höchstens eine halbe Stunde auseinander). */
        private fun near(a: LocalDateTime, b: LocalDateTime): Boolean {
            val tz = TimeZone.currentSystemDefault()
            return (a.toInstant(tz) - b.toInstant(tz)).absoluteValue <= 30.minutes
        }
    }
}
