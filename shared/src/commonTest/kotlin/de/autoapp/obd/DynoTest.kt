package de.autoapp.obd

import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.CarProfile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DynoTest {
    /** Golf 7 2.0 TDI 150 PS: 340 Nm von 1.750–3.000, danach abfallend. */
    private fun torque(rpm: Double): Double = when {
        rpm < 1750 -> 250 + (rpm - 1200) / 550 * 90
        rpm <= 3000 -> 340.0
        else -> 340 - (rpm - 3000) / 1000 * 75
    }

    /** Simuliert einen Lauf im 3. Gang (Carly: ca. 12 Drehzahl-Werte/s, jedes 4. Mal Tempo als ganze km/h). */
    private fun pull(mass: Double, start: Double = 1300.0, end: Double = 4200.0): List<DynoSample> {
        val p = Dyno.Params(massKg = mass)
        val k = 60.0 / 3.6 / 2600 // 60 km/h bei 2.600 1/min
        var rpm = 1250.0
        var t = 0.0
        val out = mutableListOf<DynoSample>()
        var nextSample = 0.0
        var n = 0
        // 1 s konstant fahren, dann Vollgas, am Ende Gas weg
        while (rpm < end + 200 && t < 40) {
            val v = rpm * k
            val full = t >= 1.0 && rpm < end
            val engineW = if (full) torque(rpm) * rpm * 2 * PI / 60 else 0.0
            val drag = 0.5 * p.airDensity * p.cdA * v * v + p.rollCoeff * mass * 9.81
            val a = if (t < 1.0) 0.0 else (engineW * p.drivetrain / v - drag) / mass
            if (!full && t >= 1.0) break
            if (t >= nextSample) {
                n++
                val speed = if (n % 4 == 0) floor(v * 3.6) else null
                out += DynoSample((t * 1000).toLong(), floor(rpm * 4) / 4, speed)
                nextSample += 0.083
            }
            rpm += a / k * 0.001
            t += 0.001
        }
        return out
    }

    @Test fun golfMitBekannterLeistungWirdRichtigGemessen() {
        val o = Dyno.compute(pull(1480.0), Dyno.Params(massKg = 1480.0))
        assertTrue(o is Dyno.Outcome.Ok, "Messung fehlgeschlagen: $o")
        val r = o.result
        val truePs = (3000..4200 step 50).maxOf { torque(it.toDouble()) * it * 2 * PI / 60 / Dyno.WATT_PER_PS }
        assertTrue(abs(r.peakNm - 340) < 340 * 0.06, "Drehmoment ${r.peakNm} statt 340 Nm")
        assertTrue(abs(r.peakPs - truePs) < truePs * 0.06, "Leistung ${r.peakPs} statt $truePs PS")
        assertTrue(r.peakPsRpm in 3200..4200, "PS-Spitze bei ${r.peakPsRpm}")
    }

    @Test fun zuKurzOderOhneAnstiegGibtVerstaendlicheMeldung() {
        val flat = (0 until 40).map { DynoSample(it * 80L, 2000.0, if (it % 4 == 0) 50.0 else null) }
        assertTrue((Dyno.compute(flat, Dyno.Params(1480.0)) as Dyno.Outcome.Failed).reason.isNotBlank())
        assertTrue(Dyno.compute(emptyList(), Dyno.Params(1480.0)) is Dyno.Outcome.Failed)
    }

    @Test fun fahrzeugprofilAusFahrgestellnummer() {
        assertEquals("Volkswagen", VehicleProfiles.brandOf("WVWZZZAUZHW123456"))
        assertEquals("BMW", VehicleProfiles.brandOf("WBA12345678901234"))
        assertNull(VehicleProfiles.brandOf("nicht verfügbar"))
        assertTrue(VehicleProfiles.readVwExtras(BrandProfile.AUTO, "WVWZZZAUZHW123456"))
        assertTrue(!VehicleProfiles.readVwExtras(BrandProfile.AUTO, "WBA12345678901234"), "BMW: keine VW-Abfragen")
        assertTrue(VehicleProfiles.readVwExtras(BrandProfile.AUTO, null), "ohne Fahrgestellnummer probieren")
        assertTrue(!VehicleProfiles.readVwExtras(BrandProfile.GENERIC, "WVWZZZAUZHW123456"))
        assertTrue(VehicleProfiles.readVwExtras(BrandProfile.VW, "WBA12345678901234"))
    }

    @Test fun mitteilungenSelten() {
        val d = AppData(odometerKm = 243_960, fuelLiters = 10.0, profile = CarProfile(name = "Mein Golf"))
        val n = assertNotNull(Notices.parked(d, nowMs = 10_000_000, hasGps = true))
        assertTrue(n.body.contains("243.960 km") && n.body.contains("Reichweite"), n.body)
        assertNull(Notices.parked(d.copy(lastParkNoticeMs = 9_500_000), nowMs = 10_000_000, hasGps = true), "nicht zweimal in 10 min")
        assertNull(Notices.parked(d.copy(notifyEnabled = false), 10_000_000, true), "abgeschaltet")
        assertNull(Notices.lowRange(d), "181 km ist noch genug")
        assertNotNull(Notices.lowRange(d.copy(fuelLiters = 3.0)))
        assertNull(Notices.lowRange(d.copy(fuelLiters = 3.0, lowRangeNotified = true)), "nur einmal bis zum Tanken")
        // 100-km-Hinweis: 5 l bei 5,5 l/100 km ≈ 91 km
        val plan = Notices.planRefuel(d.copy(fuelLiters = 5.0))
        assertNotNull(plan)
        assertTrue(plan.body.contains("Diesel"))
        assertNull(Notices.planRefuel(d), "181 km: noch kein Hinweis")
        assertNull(Notices.planRefuel(d.copy(fuelLiters = 5.0, range100Notified = true)), "nur einmal")
        assertNull(Notices.planRefuel(d.copy(fuelLiters = 3.0)), "unter 60 km kommt die andere Warnung")
    }

    @Test fun checklisteUndGang() {
        assertEquals(3, DynoCheck.gear(35.0, 1300.0))
        assertEquals(2, DynoCheck.gear(22.0, 1300.0))
        assertNull(DynoCheck.gear(0.0, 800.0), "steht")
        val ok = DynoCheck.items(true, true, 85.0, 35.0, 1300.0, 1480)
        assertTrue(DynoCheck.ready(ok))
        assertTrue(ok.all { it.state == DynoCheck.State.OK })
        val cold = DynoCheck.items(true, true, 40.0, 35.0, 1300.0, 1480)
        assertTrue(DynoCheck.ready(cold), "kalter Motor ist nur ein Hinweis")
        assertTrue(!DynoCheck.ready(DynoCheck.items(true, true, 85.0, 60.0, 2300.0, 1480)), "Drehzahl zu hoch")
        assertTrue(!DynoCheck.ready(DynoCheck.items(true, true, 85.0, 5.0, 900.0, 1480)), "rollt nicht")
        assertTrue(!DynoCheck.ready(DynoCheck.items(false, false, null, null, null, 1480)))
    }
}
