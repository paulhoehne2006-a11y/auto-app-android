package de.autoapp.obd.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RangeTest {
    @Test fun golfOhneTankbelegeWieAufDemTacho() {
        // Kombi meldet 20 % von 50 l = 10 l, Diesel ohne Belege → 5,5 l/100 km → ca. 180 km (Tacho: 180 km)
        val d = AppData(fuelLiters = 10.0)
        assertEquals(181, Consumption.rangeKm(d))
        assertNull(Consumption.rangeKm(AppData()))
    }

    @Test fun lerntVerbrauchUndStartetNachTankenNeu() {
        var d = AppData()
        fun step(km: Int, l: Double) { val r = Consumption.learn(d, km, l); d = d.copy(learnedAvg = r.avg, fuelTrackKm = r.trackKm, fuelTrackL = r.trackL) }
        step(243_960, 10.0)
        step(243_990, 8.5) // erst 30 km: noch nichts gelernt
        assertNull(d.learnedAvg)
        step(244_060, 4.0) // 100 km, 6 l → 6,0 l/100 km
        assertEquals(6.0, d.learnedAvg!!, 0.01)
        step(244_070, 50.0) // nachgetankt: neue Messung, gelernter Wert bleibt
        assertEquals(244_070, d.fuelTrackKm)
        assertEquals(6.0, d.learnedAvg!!, 0.01)
        assertEquals(833, Consumption.rangeKm(d.copy(fuelLiters = 50.0)))
    }

    @Test fun nachtankenErkennen() {
        assertEquals(37.5, Consumption.detectRefuel(10.0, 47.6)) // 20 % → 95 % bei 50 l
        assertNull(Consumption.detectRefuel(10.0, 12.0), "Schwankung, kein Tanken")
        assertNull(Consumption.detectRefuel(null, 40.0))
    }

    @Test fun tankstellePreisAusTankerkoenig() {
        val body = """{"ok":true,"stations":[
            {"name":"Weit weg","brand":"B","dist":0.9,"price":1.559,"isOpen":true},
            {"name":"Aral Hauptstr.","brand":"ARAL","dist":0.05,"price":1.679,"isOpen":true},
            {"name":"Ohne Preis","brand":"C","dist":0.01,"price":null,"isOpen":false}]}"""
        val s = FuelPrices.parseNearest(body)!!
        assertEquals("ARAL", s.name)
        assertEquals(1.679, s.price)
        assertNull(FuelPrices.parseNearest("""{"ok":true,"stations":[{"name":"X","dist":0.8,"price":1.5}]}"""), "keine Tankstelle direkt hier")
        assertNull(FuelPrices.parseNearest("""{"ok":false,"message":"apikey nicht gültig"}"""))
        assertEquals("diesel", FuelPrices.type("Diesel"))
    }
}
