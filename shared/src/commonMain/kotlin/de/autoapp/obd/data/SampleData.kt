package de.autoapp.obd.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlin.math.roundToInt

/**
 * Beispieldaten nach dem Design-Entwurf. In der App überall als „Beispielwerte“ gekennzeichnet
 * und in den Einstellungen mit einem Knopf entfernbar.
 */
object SampleData {
    // Monatswerte aus dem Entwurf (ältester Monat zuerst)
    private val use = listOf(6.0, 6.1, 5.8, 5.6, 5.4, 5.3, 5.4, 5.2, 5.3, 5.5, 5.7, 5.9)
    private val km = listOf(980, 1020, 1100, 950, 1240, 1180, 1050, 1320, 1410, 1150, 1080, 1100)
    private val price = listOf(1.68, 1.66, 1.63, 1.61, 1.59, 1.57, 1.58, 1.60, 1.62, 1.61, 1.59, 1.60)

    fun create(today: LocalDate = today()): AppData {
        val endKm = 128_450
        var odo = endKm - km.sum()
        val refuels = mutableListOf<Refuel>()
        var id = 1L
        // Startpunkt: Volltankung vor dem ersten Monat
        val first = today.minus(12, DateTimeUnit.MONTH)
        refuels += Refuel(id++, LocalDate(first.year, first.month.number, 28), odo, 42.0, 1.70, true)
        for (i in 0 until 12) {
            val m = today.minus(11 - i, DateTimeUnit.MONTH)
            val half = km[i] / 2
            for ((n, day) in listOf(8, 22).withIndex()) {
                val dist = if (n == 0) half else km[i] - half
                odo += dist
                val liters = (dist * use[i] / 100 * 100).roundToInt() / 100.0
                val date = LocalDate(m.year, m.month.number, minOf(day, today.day.takeIf { i == 11 } ?: 28).coerceAtLeast(1))
                refuels += Refuel(id++, date, odo, liters, price[i], true)
            }
        }
        val services = listOf(
            ServiceEntry(id++, "Ölwechsel mit Filter", today.minus(5, DateTimeUnit.MONTH), endKm - 5_800, 129.0, "Beispiel · 5W-30, VW 507 00"),
            ServiceEntry(id++, "Luftfilter", today.minus(8, DateTimeUnit.MONTH), endKm - 8_900, 34.50, "Beispiel"),
            ServiceEntry(id++, "Inspektion", today.minus(14, DateTimeUnit.MONTH), endKm - 14_200, 389.0, "Beispiel · Werkstatt"),
        )
        val reminders = listOf(
            Reminder(id++, "HU/AU", today.plus(4, DateTimeUnit.MONTH), "Beispiel"),
            Reminder(id++, "Sommerreifen", LocalDate(today.year + 1, 4, 1), "Beispiel"),
            Reminder(id++, "Versicherung", LocalDate(today.year + 1, 1, 1), "Beispiel · Kündigungsfrist 30.11."),
        )
        return AppData(
            odometerKm = endKm,
            fuelLiters = 31.0,
            fuelUpdated = LocalDateTime(today, LocalTime(7, 30)),
            refuels = refuels,
            services = services,
            reminders = reminders,
            parking = Parking(LocalDateTime(today, LocalTime(7, 30)), 52.5200, 13.4050, "Beispiel"),
            isSample = true,
        )
    }
}
