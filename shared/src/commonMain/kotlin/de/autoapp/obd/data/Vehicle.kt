package de.autoapp.obd.data

import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

/**
 * Letzter bekannter Zustand des Autos, vom OBD2-Adapter gelesen.
 * Wird bei jeder Verbindung aktualisiert und mit den anderen Geräten abgeglichen.
 * null-Felder hat das Auto (noch) nicht geliefert, dann bleibt der ältere Wert stehen.
 */
@Serializable
data class VehicleStatus(
    /** Letzter Kontakt zum Adapter. */
    val time: LocalDateTime,
    /** Bordspannung am OBD-Stecker (ATRV). */
    val batteryVolts: Double? = null,
    val fuelLevelPct: Double? = null,
    val coolantC: Double? = null,
    /** Nur bei Autos, die den Kilometerstand über OBD melden (PID A6). */
    val odometerKm: Int? = null,
    /** Gespeicherte Fehlercodes (Mode 03). null = nicht gelesen. */
    val dtcs: List<String>? = null,
    val milOn: Boolean? = null,
    val vin: String? = null,
    /** Letzter Zeitpunkt, an dem das Steuergerät geantwortet hat (Zündung an). */
    val ecuTime: LocalDateTime? = null,
    val adapter: String = "",
    /** Durchschnittsverbrauch laut Kombiinstrument (l/100 km, VW). */
    val dashAvgL100: Double? = null,
    /** Motoröl (VW-Motorsteuergerät). */
    val oilC: Double? = null,
    /** Rußfilter (VW, Diesel): Rußmasse, km seit der letzten Reinigung, Temperatur vor dem Filter. */
    val dpfSootG: Double? = null,
    val dpfKmSinceRegen: Double? = null,
    val dpfInletC: Double? = null,
    val dpfRegenActive: Boolean? = null,
) {
    /** Neuere Werte übernehmen, fehlende aus dem älteren Stand behalten. */
    fun updatedWith(newer: VehicleStatus) = VehicleStatus(
        time = maxOf(time, newer.time),
        batteryVolts = newer.batteryVolts ?: batteryVolts,
        fuelLevelPct = newer.fuelLevelPct ?: fuelLevelPct,
        coolantC = newer.coolantC ?: coolantC,
        odometerKm = newer.odometerKm ?: odometerKm,
        dtcs = newer.dtcs ?: dtcs,
        milOn = newer.milOn ?: milOn,
        vin = newer.vin ?: vin,
        ecuTime = listOfNotNull(ecuTime, newer.ecuTime).maxOrNull(),
        adapter = newer.adapter.ifEmpty { adapter },
        dashAvgL100 = newer.dashAvgL100 ?: dashAvgL100,
        oilC = newer.oilC ?: oilC,
        dpfSootG = newer.dpfSootG ?: dpfSootG,
        dpfKmSinceRegen = newer.dpfKmSinceRegen ?: dpfKmSinceRegen,
        dpfInletC = newer.dpfInletC ?: dpfInletC,
        dpfRegenActive = newer.dpfRegenActive ?: dpfRegenActive,
    )
}
