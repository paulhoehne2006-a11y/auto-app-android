package de.autoapp.obd.data

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Rechnungen (Reiter „Rechnungen“) und Anbauteile mit ABE / Gutachten (Reiter „ABE“).
 * Die eingescannten Seiten liegen als Dateien im Ordner „belege“ neben autoapp.json.
 */

/** Datei zu einer Rechnung oder einem Anbauteil (Scan-Seite, Foto oder PDF). */
@Serializable
data class Attachment(
    /** Dateiname im Ordner „belege“, z. B. "1764321234567-a3f9c1.jpg". */
    val file: String,
    /** Ursprünglicher Name (bei PDFs aus „Dateien“), sonst leer. */
    val name: String = "",
) {
    val isPdf: Boolean get() = file.endsWith(".pdf", ignoreCase = true)
}

@Serializable
enum class InvoiceCategory(val label: String) {
    WERKSTATT("Werkstatt"),
    TEILE("Teile & Zubehör"),
    REIFEN("Reifen"),
    TANKEN("Tanken"),
    PRUEFUNG("TÜV & Prüfung"),
    VERSICHERUNG("Versicherung"),
    STEUER("Kfz-Steuer"),
    PFLEGE("Pflege & Wäsche"),
    PARKEN("Parken & Maut"),
    SONSTIGES("Sonstiges"),
}

/** Eine Rechnung oder ein Beleg. id = 0 heißt „noch nicht gespeichert“. */
@Serializable
data class Invoice(
    val id: Long = 0,
    val title: String,
    val date: LocalDate,
    val category: InvoiceCategory = InvoiceCategory.SONSTIGES,
    /** Betrag in Euro (brutto). */
    val amount: Double? = null,
    /** Werkstatt, Händler, Shop … */
    val vendor: String = "",
    val invoiceNumber: String = "",
    val odometerKm: Int? = null,
    val note: String = "",
    /** Seiten in Scan-Reihenfolge. */
    val files: List<Attachment> = emptyList(),
    val updatedAt: Long = 0,
)

/** Art der Genehmigung eines Anbauteils. */
@Serializable
enum class ApprovalType(val label: String, val short: String) {
    ABE("Allgemeine Betriebserlaubnis", "ABE"),
    ABG("Allgemeine Bauartgenehmigung", "ABG"),
    TEILEGUTACHTEN("Teilegutachten", "Gutachten"),
    EG("EG-/ECE-Genehmigung (E-Nummer)", "E-Nummer"),
    EINZEL("Einzelabnahme", "Einzelabnahme"),
    KEINE("Keine Papiere nötig", "ohne Papiere"),
    ;

    /** Teilegutachten und Einzelabnahme brauchen immer eine Abnahme beim Prüfer. */
    val alwaysNeedsInspection: Boolean get() = this == TEILEGUTACHTEN || this == EINZEL
}

@Serializable
enum class PartCategory(val label: String) {
    RAEDER("Felgen & Räder"),
    REIFEN("Reifen"),
    FAHRWERK("Fahrwerk"),
    BREMSEN("Bremsen"),
    ABGAS("Abgasanlage"),
    BELEUCHTUNG("Beleuchtung"),
    KAROSSERIE("Karosserie & Aerodynamik"),
    INNENRAUM("Innenraum"),
    MOTOR("Motor & Leistung"),
    ELEKTRIK("Elektrik & Multimedia"),
    SONSTIGES("Sonstiges"),
}

/** Ein Anbauteil mit ABE, Gutachten oder Prüfzeichen. id = 0 heißt „noch nicht gespeichert“. */
@Serializable
data class Part(
    val id: Long = 0,
    val name: String,
    val category: PartCategory = PartCategory.SONSTIGES,
    val manufacturer: String = "",
    /** Artikel- bzw. Teilenummer des Herstellers. */
    val partNumber: String = "",

    // Genehmigung
    val approval: ApprovalType = ApprovalType.ABE,
    /** KBA-Nummer oder Prüfzeichen, z. B. „KBA 47110“ oder „E1 12345“. */
    val approvalNumber: String = "",
    /** Auflagen und Hinweise aus dem Dokument (Reifengrößen, Distanzscheiben, Fahrzeugtypen …). */
    val conditions: String = "",
    /** Abnahme beim Prüfer nötig (TÜV, DEKRA, GTÜ …). Bei Gutachten und Einzelabnahme immer. */
    val inspectionRequired: Boolean = false,
    /** Datum der Abnahme. null = noch nicht abgenommen. */
    val inspectedOn: LocalDate? = null,
    /** Prüfstelle, z. B. „TÜV Süd, Berlin“. */
    val inspector: String = "",
    /** In die Fahrzeugpapiere eingetragen. Dann muss nichts mehr mitgeführt werden. */
    val registered: Boolean = false,

    // Einbau
    val installedOn: LocalDate? = null,
    val installedKm: Int? = null,
    val installedBy: String = "",

    // Kauf
    val boughtOn: LocalDate? = null,
    val price: Double? = null,
    val seller: String = "",
    /** Verknüpfte Rechnung aus dem Reiter „Rechnungen“. */
    val invoiceId: Long? = null,

    /** Ausgebaut. Bleibt zur Dokumentation in der Liste. */
    val removed: Boolean = false,
    val note: String = "",
    /** Scans: ABE, Gutachten, Abnahmebescheinigung, Fotos vom Teil. */
    val files: List<Attachment> = emptyList(),
    val updatedAt: Long = 0,
) {
    val needsInspection: Boolean get() = inspectionRequired || approval.alwaysNeedsInspection
}

enum class StatusLevel { OK, INFO, WARN, NEUTRAL }

/**
 * Was für das Teil zu tun ist. Nur ein Hinweis – maßgeblich sind die Auflagen im Dokument.
 * @param mustCarry Dokument im Auto mitführen (ABE oder Abnahmebescheinigung bis zur Eintragung).
 */
data class PartStatus(val text: String, val level: StatusLevel, val mustCarry: Boolean)

val Part.status: PartStatus
    get() = when {
        removed -> PartStatus("Ausgebaut", StatusLevel.NEUTRAL, false)
        registered -> PartStatus("Eingetragen", StatusLevel.OK, false)
        needsInspection && inspectedOn == null -> PartStatus("Abnahme fehlt", StatusLevel.WARN, false)
        needsInspection -> PartStatus("Abnahme mitführen", StatusLevel.INFO, true)
        approval == ApprovalType.ABE -> PartStatus("ABE mitführen", StatusLevel.INFO, true)
        approval == ApprovalType.ABG || approval == ApprovalType.EG -> PartStatus("Prüfzeichen am Teil", StatusLevel.OK, false)
        else -> PartStatus("Ohne Papiere", StatusLevel.OK, false)
    }

/** Sortieren, Filtern und Summen für den Reiter „Rechnungen“. */
object Invoices {
    /** Neueste zuerst; bei gleichem Datum die zuletzt angelegte zuerst. */
    val order: Comparator<Invoice> = compareByDescending<Invoice> { it.date }.thenByDescending { it.id }

    /** [category] null = alle. [query] sucht in Titel, Händler, Rechnungsnummer, Notiz und Kategorie. */
    fun filter(list: List<Invoice>, category: InvoiceCategory?, query: String): List<Invoice> {
        val q = query.trim()
        return list.filter { inv ->
            (category == null || inv.category == category) &&
                (q.isEmpty() || listOf(inv.title, inv.vendor, inv.invoiceNumber, inv.note, inv.category.label)
                    .any { it.contains(q, ignoreCase = true) })
        }.sortedWith(order)
    }

    /** Nach Jahr gruppiert, neuestes Jahr zuerst, innerhalb des Jahres nach [order]. */
    fun byYear(list: List<Invoice>): List<Pair<Int, List<Invoice>>> =
        list.groupBy { it.date.year }.toList().sortedByDescending { it.first }.map { (y, l) -> y to l.sortedWith(order) }

    fun total(list: List<Invoice>): Double = list.sumOf { it.amount ?: 0.0 }

    /** Anzahl je Kategorie, nur Kategorien mit Einträgen, in Enum-Reihenfolge. */
    fun countByCategory(list: List<Invoice>): List<Pair<InvoiceCategory, Int>> =
        InvoiceCategory.entries.mapNotNull { c -> list.count { it.category == c }.takeIf { it > 0 }?.let { c to it } }
}

/** Sortieren und Auswerten für den Reiter „ABE“. */
object Parts {
    /** Eingebaute zuerst, dann nach Kategorie und Name. */
    val order: Comparator<Part> = compareBy<Part> { it.removed }.thenBy { it.category.ordinal }.thenBy { it.name.lowercase() }

    fun filter(list: List<Part>, query: String): List<Part> {
        val q = query.trim()
        return list.filter { p ->
            q.isEmpty() || listOf(p.name, p.manufacturer, p.partNumber, p.approvalNumber, p.category.label, p.approval.short, p.note)
                .any { it.contains(q, ignoreCase = true) }
        }.sortedWith(order)
    }

    /** Teile, deren Dokument im Auto mitgeführt werden muss. */
    fun mustCarry(list: List<Part>): List<Part> = list.filter { it.status.mustCarry }.sortedWith(order)

    /** Teile, bei denen die Abnahme noch fehlt. */
    fun missingInspection(list: List<Part>): List<Part> = list.filter { it.status.level == StatusLevel.WARN }.sortedWith(order)
}
