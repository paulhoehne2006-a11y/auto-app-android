package de.autoapp.obd.data

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DocumentAiTest {
    @Test
    fun abeAntwortLesen() {
        val d = DocumentAi.parsePart(
            """{"name":"Sportauspuff","category":"ABGAS","manufacturer":"Remus","partNumber":null,"approval":"ABE",
               "approvalNumber":"KBA 12345","conditions":"• nur Golf 7","inspectionRequired":false,"inspectedOn":null,
               "inspector":null,"boughtOn":"2026-03-01","price":499.9,"seller":null}""",
        )
        assertEquals(PartCategory.ABGAS, d.partCategory)
        assertEquals(ApprovalType.ABE, d.approvalType)
        assertEquals(LocalDate(2026, 3, 1), d.boughtDate)
        assertNull(d.inspectedDate)
    }

    @Test
    fun unbekannteWerteWerdenIgnoriert() {
        val d = DocumentAi.parseInvoice("""{"title":"Inspektion","date":"31.12.2026","category":"QUATSCH","amount":null,"neu":1}""")
        assertNull(d.invoiceCategory)
        assertNull(d.invoiceDate)
        assertEquals("Inspektion", d.title)
    }

    @Test
    fun nurLeereFelderFuellen() {
        assertEquals("KI", fillIfBlank("", "KI"))
        assertEquals("Ich", fillIfBlank("Ich", "KI"))
        assertEquals("", fillIfBlank("", "  "))
    }
}
