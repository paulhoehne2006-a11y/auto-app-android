package de.autoapp.obd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VwTestsTest {
    private val km = VwTests.all.first { it.did == "295A" }

    @Test
    fun alleBefehleSindNurLesend() {
        (VwTests.all + VwTests.candidates).forEach { t ->
            (listOf("ATSH${t.header}", "ATCRA${t.filter}", "22${t.did}") + VwTests.reset).forEach(ReadOnlyGuard::check)
        }
    }

    @Test
    fun positiveAntwort() {
        val r = VwTests.describe(km, "62 29 5A 01 E2 40")
        assertTrue(r.startsWith("✓"), r)
        assertTrue(r.contains("01 E2 40") && r.contains("123456"), r)
    }

    @Test
    fun mehrzeiligeAntwort() {
        val r = VwTests.describe(km, "008\n0: 62 29 5A 01 E2\n1: 40 00 00")
        assertTrue(r.startsWith("✓") && r.contains("01 E2 40 00 00"), r)
    }

    @Test
    fun negativeAntwort() {
        assertTrue(VwTests.describe(km, "7F 22 31").contains("nicht geliefert"))
        assertTrue(VwTests.describe(km, "NO DATA").contains("NO DATA"))
    }

    @Test
    fun echteGolfAntwortOhneFuellbytes() {
        // Antwort vom Kombi des Golf 7 (Carly-Log): Länge 06, danach Füllbyte AA
        val a = "06 62 22 03 03 B8 F8 AA"
        assertEquals(243_960, VwTests.odometerKm(a))
        assertTrue(VwTests.describe(VwTests.odometer, a).contains("Daten 03 B8 F8 (als Zahl: 243960)"))
        assertNull(VwTests.odometerKm("03 7F 22 31 AA AA AA AA"))
        assertTrue(VwTests.mayBeVwGroup("WVWZZZAUZHW123456"))
        assertTrue(!VwTests.mayBeVwGroup("WBA12345678901234"))
    }
}
