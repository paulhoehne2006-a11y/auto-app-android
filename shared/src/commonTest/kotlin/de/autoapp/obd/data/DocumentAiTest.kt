package de.autoapp.obd.data

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DocumentAiTest {
    @Test
    fun werkstattRechnung() {
        val d = DocumentAi.parseInvoice(
            """
            Autohaus Müller GmbH
            Hauptstraße 5  12345 Musterstadt
            RECHNUNG
            Rechnungs-Nr.: R-2026-0815  Rechnungsdatum: 14.03.2026
            Fahrzeug: VW Golf  Km-Stand: 123.456
            Inspektion nach Herstellervorgabe  189,00
            Motoröl 5W-30 4,5 Liter  72,45
            Nettobetrag  220,55
            MwSt 19 %  41,90
            Gesamtbetrag  262,45 €
            """.trimIndent(),
        )
        assertEquals("Autohaus Müller GmbH", d.vendor)
        assertEquals("R-2026-0815", d.invoiceNumber)
        assertEquals(LocalDate(2026, 3, 14), d.invoiceDate)
        assertEquals(262.45, d.amount)
        assertEquals(123456, d.odometerKm)
        assertEquals(InvoiceCategory.WERKSTATT, d.invoiceCategory)
        assertEquals("Inspektion", d.title)
    }

    @Test
    fun tankBeleg() {
        val d = DocumentAi.parseInvoice("ARAL Tankstelle\n12.01.26  09:41\nSuper E10  41,23 Liter\n1,789 EUR/l\nSumme EUR  73,76")
        assertEquals(InvoiceCategory.TANKEN, d.invoiceCategory)
        assertEquals(73.76, d.amount)
        assertEquals(LocalDate(2026, 1, 12), d.invoiceDate)
    }

    @Test
    fun abeAuspuff() {
        val d = DocumentAi.parsePart(
            """
            Kraftfahrt-Bundesamt
            Allgemeine Betriebserlaubnis (ABE) nach § 22 StVZO
            KBA 47110
            Art des Teiles: Sportauspuff Endschalldämpfer
            Typ: GOLF7-ESD
            Hersteller: Remus Innovation GmbH
            Die Abgasanlage ist nur zulässig für VW Golf VII mit Motor CJXA.
            Die ABE ist im Fahrzeug mitzuführen.
            """.trimIndent(),
        )
        assertEquals(ApprovalType.ABE, d.approvalType)
        assertEquals("KBA 47110", d.approvalNumber)
        assertEquals("Sportauspuff Endschalldämpfer", d.name)
        assertEquals("Remus Innovation GmbH", d.manufacturer)
        assertEquals("GOLF7-ESD", d.partNumber)
        assertEquals(PartCategory.ABGAS, d.partCategory)
        assertTrue(d.conditions!!.lines().size == 2 && d.conditions!!.startsWith("• "))
        assertNull(d.price)
    }

    @Test
    fun felgenGutachtenIstRaederNichtReifen() {
        val d = DocumentAi.parsePart(
            "Teilegutachten Nr. 55-0123-04\nSonderrad 8x18 ET45\nReifengröße 225/40 R18\nReifen 235/35 R18\nAbnahme nach § 19 Abs. 3 erforderlich",
        )
        assertEquals(ApprovalType.TEILEGUTACHTEN, d.approvalType)
        assertEquals(PartCategory.RAEDER, d.partCategory)
        assertEquals(true, d.inspectionRequired)
    }

    @Test
    fun nurLeereFelderFuellen() {
        assertEquals("neu", fillIfBlank("", "neu"))
        assertEquals("Ich", fillIfBlank("Ich", "neu"))
        assertEquals("", fillIfBlank("", "  "))
    }
}
