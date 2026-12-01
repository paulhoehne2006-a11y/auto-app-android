package de.autoapp.obd

import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.CarProfile
import de.autoapp.obd.data.Consumption
import de.autoapp.obd.data.Costs
import de.autoapp.obd.data.Refuel
import de.autoapp.obd.data.ServiceEntry
import de.autoapp.obd.data.Trip
import de.autoapp.obd.data.TripExport
import de.autoapp.obd.data.VehicleStatus
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExtrasTest {
    private val t0 = LocalDateTime(2026, 12, 1, 18, 0)

    @Test fun reichweiteWieImTacho() {
        // Golf 7 im Auto: 20 l im Kombi, Ø 10,0 l/100 km im Tacho, Tacho-Reichweite 180 km
        val d = AppData(fuelLiters = 20.0, profile = CarProfile(name = "Golf"),
            vehicle = VehicleStatus(time = t0, dashAvgL100 = 10.0))
        assertEquals(200, Consumption.rangeKm(d))
        assertEquals(10.0, Consumption.shownAverage(d))
        // Unplausibler Tacho-Wert wird ignoriert
        val bad = d.copy(vehicle = VehicleStatus(time = t0, dashAvgL100 = 0.5))
        assertNull(Consumption.dashAverage(bad))
    }

    @Test fun kombiWerte() {
        assertEquals(10.0, VwExtras.dashAvgValue("04 62 22 34 64 AA AA AA"))
        // Öl 85 °C: (x - 2731)/10 = 85 → x = 3581 = 0x0DFD
        assertEquals(85.0, VwExtras.value("11BE", listOf(0x0D, 0xFD))!!, 0.01)
        // Abgas 600 °C: x/10 - 273,1 = 600 → x = 8731 = 0x221B
        assertEquals(600.0, VwExtras.value("11B2", listOf(0x22, 0x1B))!!, 0.05)
        assertNull(VwExtras.value("1ABE", listOf(0xFF, 0x00)), "negative Rußmasse ist unplausibel")
        // Leerlauf: 6 mg/Hub bei 800 1/min ≈ 0,69 l/h
        assertEquals(0.69, VwExtras.litersPerHour(6.0, 800.0), 0.01)
    }

    @Test fun fahrtUndExport() {
        val t = Trip(1, t0, LocalDateTime(2026, 12, 1, 18, 30), startKm = 243_960, endKm = 243_985,
            startAddress = "Hauptstr. 1, Usingen", endAddress = "Bahnhof, Bad Homburg", fuelUsedL = 2.0, business = true)
        assertEquals(25, t.km)
        assertEquals(8.0, t.litersPer100!!, 0.01)
        val csv = TripExport.csv(listOf(t))
        assertTrue(csv.lines()[1].startsWith("01.12.2026;18:00;18:30;\"Hauptstr. 1, Usingen\""), csv)
        assertTrue("dienstlich" in csv && "8,0" in csv, csv)
        // Ohne Einspritzmenge: Tankstand-Differenz ab 1 l
        assertEquals(1.5, t.copy(fuelUsedL = null, startFuelL = 20.0, endFuelL = 18.5).liters)
        assertNull(t.copy(fuelUsedL = null, startFuelL = 20.0, endFuelL = 19.5).liters)
    }

    @Test fun kostenuebersicht() {
        val d = AppData(
            refuels = listOf(
                Refuel(1, LocalDate(2026, 11, 3), 243_000, 40.0, 1.70),
                Refuel(2, LocalDate(2026, 12, 1), 243_800, 45.0, 1.80),
            ),
            services = listOf(ServiceEntry(3, "Ölwechsel", LocalDate(2026, 6, 1), 240_000, cost = 150.0)),
        )
        val y = Costs.year(d, 2026)
        assertEquals(68.0 + 81.0 + 150.0, y.total, 0.01)
        assertEquals("Service", y.groups.first().first)
        assertEquals(3_800, y.km)
        val months = Costs.months(d, 12, LocalDate(2026, 12, 15))
        assertEquals(81.0, months.first().total, 0.01)
        assertEquals("Dez 2026", months.first().label)
    }

    @Test fun fehlertexteUndBatterie() {
        val p = DtcText.describe("P2463")
        assertTrue("Ruß" in p.text && p.urgency == DtcText.Urgency.HIGH)
        assertTrue("Abgas" in DtcText.describe("P0499").text, "unbekannt → Bereich aus dem Code")
        assertTrue("Datenbus" in DtcText.describe("U0100").text)
        val d = AppData()
        assertNotNull(Notices.battery(d, 12.0, engineRunning = false, nowMs = 100_000_000))
        assertNull(Notices.battery(d, 12.5, engineRunning = false, nowMs = 100_000_000), "12,5 V ist ok")
        assertNotNull(Notices.battery(d, 12.6, engineRunning = true, nowMs = 100_000_000), "lädt nicht")
        assertNull(Notices.battery(d, 14.1, engineRunning = true, nowMs = 100_000_000))
        assertNull(Notices.battery(d.copy(lastBatteryNoticeMs = 99_000_000), 11.5, false, 100_000_000), "einmal am Tag")
    }
}
