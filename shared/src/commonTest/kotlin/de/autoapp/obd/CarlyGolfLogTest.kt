package de.autoapp.obd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Echte Antworten aus dem Carly-Log am Golf 7 (01.12.2026), Werte mit dem Tacho-Foto abgeglichen. */
class CarlyGolfLogTest {
    private fun value(p: Pid, answer: String): Double {
        val d = assertNotNull(ObdParser.mode01Data(answer, p.code), "keine Daten für ${p.name}: $answer")
        return p.formula(d)
    }

    @Test fun unterstuetzteWerte() {
        val s = ObdParser.supportedPids("06 41 00 98 3B A0 13 00", 0x00)
        assertEquals(setOf(0x01, 0x04, 0x05, 0x0B, 0x0C, 0x0D, 0x0F, 0x10, 0x11, 0x13, 0x1C, 0x1F, 0x20), s)
    }

    @Test fun liveWerte() {
        assertEquals(813.0, value(ObdPids.RPM, "04 41 0C 0C B4 00 00 00"))
        assertEquals(0.0, value(ObdPids.SPEED, "03 41 0D 00 00 00 00 00"))
        assertEquals(101.0, value(ObdPids.MAP, "03 41 0B 65 00 00 00 00"))
        assertEquals(273.3, value(ObdPids.RAIL_PRESSURE, "04 41 23 0A AD 00 00 00"), 0.01)
        assertEquals(12.24, value(ObdPids.MAF, "04 41 10 04 C8 00 00 00"), 0.001)
        assertEquals(44.0, value(ObdPids.COOLANT, "03 41 05 54 00 00 00 00"))
        assertEquals(2.0, value(ObdPids.AMBIENT, "03 41 46 2A 00 00 00 00")) // Tacho: 0,5 °C
        assertEquals(14.48, value(ObdPids.MODULE_VOLTAGE, "04 41 42 38 90 00 00 00"), 0.001) // Tacho: 14,50 V
        assertEquals(98.0, value(ObdPids.BARO, "03 41 33 62 00 00 00 00"))
        assertEquals(975.0, value(ObdPids.DIST_CLEARED, "04 41 31 03 CF 00 00 00"))
        val boost = ObdPids.boostBar(101.0, 98.0)!!
        assertEquals(0.03, boost, 0.001) // Leerlauf: praktisch kein Ladedruck
    }

    @Test fun kombiWerte() {
        assertEquals(243_960, VwTests.odometerKm("06 62 22 03 03 B8 F8 AA")) // Tacho: 243960 km
        assertEquals(20.0, VwTests.fuelValue("04 62 22 D4 14 AA AA AA"))
    }

    @Test fun langeAntwortOhneRahmenbytes() {
        // Carly zeigt lange Antworten als rohe Rahmen: „10 LL …“, dann „21 …“, „22 …“
        val vin = "10 14 49 02 01 57 56 57\n21 5A 5A 5A 41 55 5A 48\n22 57 31 32 33 34 35 36\n"
        val b = ObdParser.hexBytes(vin)
        assertEquals(listOf(0x49, 0x02, 0x01), b.take(3))
        assertEquals("WVWZZZAUZHW123456", b.drop(3).map { it.toChar() }.joinToString(""))
        // Fehlercodes über mehrere Rahmen: Folgenummern (21) dürfen keine Codes werden
        val dtc = "10 0A 43 04 01 33 04 01\n21 02 44 05 00 AA AA AA\n"
        assertEquals(listOf("P0133", "P0401", "P0244", "P0500"), ObdParser.dtcs(dtc))
        assertTrue(ObdParser.dtcs("02 43 00 AA AA AA AA AA").isEmpty(), "keine Fehler, Füllbytes sind keine Codes")
    }
}
