package de.autoapp.obd.data

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * KI-Auslesen: Was die Supabase-Funktion „read-document“ (Claude) aus ABE, Gutachten oder Rechnung liest.
 * Alles kann fehlen (null). Die Formulare übernehmen nur Felder, die noch leer sind.
 */

/** Felder eines Anbauteils aus ABE, Gutachten, Abnahme oder Kaufbeleg. */
@Serializable
data class PartDraft(
    val name: String? = null,
    val category: String? = null,
    val manufacturer: String? = null,
    val partNumber: String? = null,
    val approval: String? = null,
    val approvalNumber: String? = null,
    val conditions: String? = null,
    val inspectionRequired: Boolean? = null,
    val inspectedOn: String? = null,
    val inspector: String? = null,
    val boughtOn: String? = null,
    val price: Double? = null,
    val seller: String? = null,
) {
    val partCategory: PartCategory? get() = PartCategory.entries.find { it.name == category }
    val approvalType: ApprovalType? get() = ApprovalType.entries.find { it.name == approval }
    val inspectedDate: LocalDate? get() = isoDate(inspectedOn)
    val boughtDate: LocalDate? get() = isoDate(boughtOn)
}

/** Felder einer Rechnung. */
@Serializable
data class InvoiceDraft(
    val title: String? = null,
    val date: String? = null,
    val category: String? = null,
    val amount: Double? = null,
    val vendor: String? = null,
    val invoiceNumber: String? = null,
    val odometerKm: Int? = null,
) {
    val invoiceCategory: InvoiceCategory? get() = InvoiceCategory.entries.find { it.name == category }
    val invoiceDate: LocalDate? get() = isoDate(date)
}

object DocumentAi {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    fun parsePart(text: String): PartDraft = json.decodeFromString(PartDraft.serializer(), text)
    fun parseInvoice(text: String): InvoiceDraft = json.decodeFromString(InvoiceDraft.serializer(), text)

    /** Dateityp für die KI. */
    fun mediaType(file: PickedFile): String = when (file.extension.lowercase()) {
        "pdf" -> "application/pdf"
        "png" -> "image/png"
        else -> "image/jpeg"
    }
}

private fun isoDate(s: String?): LocalDate? = s?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** Leere Textfelder bekommen den Wert der KI, ausgefüllte bleiben. */
fun fillIfBlank(current: String, value: String?): String = if (current.isBlank() && !value.isNullOrBlank()) value.trim() else current
