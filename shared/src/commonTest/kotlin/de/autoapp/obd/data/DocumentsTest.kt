package de.autoapp.obd.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DocumentsTest {
    private fun inv(id: Long, title: String, y: Int, m: Int, d: Int, cat: InvoiceCategory, amount: Double? = null, vendor: String = "") =
        Invoice(id, title, LocalDate(y, m, d), cat, amount, vendor)

    private val list = listOf(
        inv(1, "Inspektion", 2025, 3, 10, InvoiceCategory.WERKSTATT, 420.0, "Autohaus Nord"),
        inv(2, "Winterreifen", 2026, 10, 2, InvoiceCategory.REIFEN, 612.5),
        inv(3, "HU", 2026, 4, 1, InvoiceCategory.PRUEFUNG, 139.0),
        inv(4, "Wäsche", 2026, 4, 1, InvoiceCategory.PFLEGE),
    )

    @Test fun neuesteZuerstUndGruppiertNachJahr() {
        val years = Invoices.byYear(list)
        assertEquals(listOf(2026, 2025), years.map { it.first })
        assertEquals(listOf(2L, 4L, 3L), years[0].second.map { it.id }) // gleiches Datum: zuletzt angelegte zuerst
        assertEquals(751.5, Invoices.total(years[0].second))
    }

    @Test fun filterNachKategorieUndSuche() {
        assertEquals(listOf(1L), Invoices.filter(list, InvoiceCategory.WERKSTATT, "").map { it.id })
        assertEquals(listOf(1L), Invoices.filter(list, null, "nord").map { it.id })
        assertEquals(listOf(3L), Invoices.filter(list, null, "tüv").map { it.id }) // Kategorie-Name „TÜV & Prüfung“
        assertEquals(4, Invoices.countByCategory(list).sumOf { it.second })
    }

    @Test fun statusDerAnbauteile() {
        val abe = Part(name = "Felgen", approval = ApprovalType.ABE)
        assertEquals("ABE mitführen", abe.status.text)
        assertTrue(abe.status.mustCarry)
        val gutachten = Part(name = "Fahrwerk", approval = ApprovalType.TEILEGUTACHTEN)
        assertEquals(StatusLevel.WARN, gutachten.status.level) // Gutachten braucht immer Abnahme
        assertEquals("Abnahme mitführen", gutachten.copy(inspectedOn = LocalDate(2026, 5, 1)).status.text)
        assertEquals("Eingetragen", gutachten.copy(inspectedOn = LocalDate(2026, 5, 1), registered = true).status.text)
        assertEquals("Prüfzeichen am Teil", Part(name = "Scheinwerfer", approval = ApprovalType.EG).status.text)
        assertEquals("Abnahme fehlt", abe.copy(inspectionRequired = true).status.text) // ABE mit Auflage
        assertEquals("Ausgebaut", abe.copy(removed = true).status.text)
        assertEquals(listOf("Felgen"), Parts.mustCarry(listOf(abe, gutachten)).map { it.name })
        assertEquals(listOf("Fahrwerk"), Parts.missingInspection(listOf(abe, gutachten)).map { it.name })
    }

    @Test fun speichernAendernUndLoeschenMitDateien() {
        val files = MemoryAttachmentStore()
        val store = AppStore(storage = null, scope = CoroutineScope(Dispatchers.Unconfined), initial = AppData(), attachments = files)
        val pages = listOf(PickedFile(byteArrayOf(1, 2), "jpg"), PickedFile(byteArrayOf(3), "pdf", "abe.pdf"))
        val saved = store.saveInvoice(Invoice(title = "Felgen", date = LocalDate(2026, 6, 1)), pages)
        assertTrue(saved.id > 0)
        assertEquals(2, files.count)
        assertTrue(saved.files[1].isPdf)

        // Seite 1 entfernen → Datei wird gelöscht
        store.saveInvoice(saved.copy(files = saved.files.drop(1)))
        assertEquals(1, files.count)
        assertEquals(1, store.data.value.invoices.single().files.size)

        val part = store.savePart(Part(name = "Felgen", invoiceId = saved.id), listOf(PickedFile(byteArrayOf(9), "jpg")))
        assertEquals(2, files.count)
        store.removeInvoice(saved.id)
        assertNull(store.data.value.parts.single { it.id == part.id }.invoiceId) // Verknüpfung gelöst
        store.removePart(part.id)
        assertEquals(0, files.count)
    }

    @Test fun beispieldatenEntfernenBehaeltRechnungen() {
        val store = AppStore(storage = null, scope = CoroutineScope(Dispatchers.Unconfined), initial = AppData(isSample = true), attachments = MemoryAttachmentStore())
        store.saveInvoice(Invoice(title = "HU", date = LocalDate(2026, 1, 1)))
        store.clearSampleData()
        assertEquals(1, store.data.value.invoices.size)
    }

    @Test fun unbekannteKategorieWirdSonstiges() {
        val json = FileStorage.encode(AppData(invoices = listOf(Invoice(1, "X", LocalDate(2026, 1, 1), InvoiceCategory.REIFEN))))
            .replace("\"REIFEN\"", "\"GIBTSNOCHNICHT\"")
        assertEquals(InvoiceCategory.SONSTIGES, FileStorage.decode(json).invoices.single().category)
    }
}
