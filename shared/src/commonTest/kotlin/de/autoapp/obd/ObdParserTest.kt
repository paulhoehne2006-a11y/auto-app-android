package de.autoapp.obd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ObdParserTest {
    @Test fun rpm() {
        val d = ObdParser.mode01Data("410C1AF8", 0x0C)!!
        assertEquals(1726.0, ObdPids.RPM.formula(d))
    }

    @Test fun rpmWithSpacesAndSearching() {
        val d = ObdParser.mode01Data("SEARCHING...\n41 0C 0F A0", 0x0C)!!
        assertEquals(1000.0, ObdPids.RPM.formula(d))
    }

    @Test fun noData() = assertNull(ObdParser.mode01Data("NO DATA", 0x2F))

    @Test fun supported() {
        val s = ObdParser.supportedPids("4100BE3FA813", 0x00)
        assertTrue(0x0C in s && 0x0D in s && 0x05 in s && 0x20 in s)
    }

    @Test fun dtcCan() = assertEquals(listOf("P0401"), ObdParser.dtcs("43010401"))

    @Test fun dtcCanMultiFrame() =
        assertEquals(listOf("P0401", "P2002", "U0100"), ObdParser.dtcs("00A\n0:4303040120\n1:02C10000000000"))

    @Test fun voltage() = assertEquals(12.6, ObdParser.voltage("12.6V"))

    @Test fun guardBlocksClear() {
        assertFailsWith<ObdException> { ReadOnlyGuard.check("04") }
        assertFailsWith<ObdException> { ReadOnlyGuard.check("2E1234") }
        assertFailsWith<ObdException> { ReadOnlyGuard.check("ATMA") }
        ReadOnlyGuard.check("010C"); ReadOnlyGuard.check("ATSH7E0"); ReadOnlyGuard.check("22295A")
    }
}
