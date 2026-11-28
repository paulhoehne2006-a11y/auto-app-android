package de.autoapp.obd.sync

import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.Attachment
import de.autoapp.obd.data.Invoice
import de.autoapp.obd.data.LEGACY_ID_LIMIT
import de.autoapp.obd.data.MemoryAttachmentStore
import de.autoapp.obd.data.Parking
import de.autoapp.obd.data.Part
import de.autoapp.obd.data.Reminder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyncMergeTest {
    private fun inv(id: Long, title: String, t: Long, vararg files: String) =
        Invoice(id, title, LocalDate(2026, 1, 1), files = files.map { Attachment(it) }, updatedAt = t)

    @Test fun neuereAenderungGewinntUndBeideNeuenBleiben() {
        val local = AppData(invoices = listOf(inv(10_000_000_001, "HU alt", 100), inv(10_000_000_002, "nur hier", 50)))
        val remote = AppData(invoices = listOf(inv(10_000_000_001, "HU neu", 200), inv(10_000_000_003, "nur dort", 60)))
        val m = SyncMerge.merge(local, remote)
        assertEquals(setOf("HU neu", "nur hier", "nur dort"), m.invoices.map { it.title }.toSet())
    }

    @Test fun geloeschtBleibtGeloescht() {
        val local = AppData(reminders = listOf(Reminder(10_000_000_005, "TÜV", LocalDate(2027, 3, 1), updatedAt = 999)))
        val remote = AppData(deleted = listOf("reminder:10000000005"))
        val m = SyncMerge.merge(local, remote)
        assertTrue(m.reminders.isEmpty())
        assertEquals(listOf("reminder:10000000005"), m.deleted)
    }

    @Test fun einstellungenParkplatzUndDarstellung() {
        val local = AppData(odometerKm = 100, settingsUpdatedAt = 1, darkMode = true,
            parking = Parking(LocalDateTime(2026, 11, 1, 8, 0), 52.5, 13.4))
        val remote = AppData(odometerKm = 90, settingsUpdatedAt = 2, darkMode = false,
            parking = Parking(LocalDateTime(2026, 11, 2, 9, 0), 48.1, 11.6))
        val m = SyncMerge.merge(local, remote)
        assertEquals(90, m.odometerKm) // neuerer Stand, auch wenn kleiner (Korrektur)
        assertEquals(48.1, m.parking?.lat) // jüngster Parkplatz
        assertEquals(true, m.darkMode) // Hell/Dunkel bleibt pro Gerät
    }

    @Test fun dateienReferenziertUndGeloescht() {
        val d = AppData(
            invoices = listOf(inv(10_000_000_001, "A", 1, "a.jpg", "b.pdf")),
            parts = listOf(Part(10_000_000_009, "Felgen", files = listOf(Attachment("c.jpg")))),
            deleted = listOf("file:x.jpg", "invoice:4"),
        )
        assertEquals(setOf("a.jpg", "b.pdf", "c.jpg"), SyncMerge.referencedFiles(d))
        assertEquals(setOf("x.jpg"), SyncMerge.deletedFiles(d))
    }

    @Test fun alteIdsWerdenErsetztUndVerknuepfungBleibt() {
        val store = AppStore(storage = null, scope = CoroutineScope(Dispatchers.Unconfined), attachments = MemoryAttachmentStore(),
            initial = AppData(invoices = listOf(inv(3, "Felgen-Rechnung", 1)), parts = listOf(Part(4, "Felgen", invoiceId = 3))))
        store.rekeyLegacyIds()
        val d = store.data.value
        assertTrue(d.invoices.single().id >= LEGACY_ID_LIMIT)
        assertEquals(d.invoices.single().id, d.parts.single().invoiceId)
    }

    @Test fun loeschenErzeugtVermerkeFuerEintragUndDateien() {
        val store = AppStore(storage = null, scope = CoroutineScope(Dispatchers.Unconfined), attachments = MemoryAttachmentStore(), initial = AppData())
        val saved = store.saveInvoice(Invoice(title = "X", date = LocalDate(2026, 1, 1)), listOf(de.autoapp.obd.data.PickedFile(byteArrayOf(1), "jpg")))
        assertTrue(saved.updatedAt > 0)
        store.removeInvoice(saved.id)
        val del = store.data.value.deleted
        assertTrue("invoice:${saved.id}" in del)
        assertTrue("file:${saved.files.single().file}" in del)
    }
}
