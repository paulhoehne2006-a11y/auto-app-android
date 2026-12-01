package de.autoapp.obd.data

import kotlinx.datetime.LocalDate

/*
 * Automatisches Auslesen ohne Server und ohne Schlüssel:
 * Das iPhone erkennt den Text (Apple Vision, siehe recognizeText), hier wird er in Felder übersetzt.
 * Alles kann fehlen (null). Die Formulare übernehmen nur Felder, die noch leer sind.
 */

/** Felder eines Anbauteils aus ABE, Gutachten, Abnahme oder Kaufbeleg. */
data class PartDraft(
    val name: String? = null,
    val partCategory: PartCategory? = null,
    val manufacturer: String? = null,
    val partNumber: String? = null,
    val approvalType: ApprovalType? = null,
    val approvalNumber: String? = null,
    val conditions: String? = null,
    val inspectionRequired: Boolean? = null,
    val inspectedDate: LocalDate? = null,
    val inspector: String? = null,
    val boughtDate: LocalDate? = null,
    val price: Double? = null,
    val seller: String? = null,
)

/** Felder einer Rechnung. */
data class InvoiceDraft(
    val title: String? = null,
    val invoiceDate: LocalDate? = null,
    val invoiceCategory: InvoiceCategory? = null,
    val amount: Double? = null,
    val vendor: String? = null,
    val invoiceNumber: String? = null,
    val odometerKm: Int? = null,
)

object DocumentAi {

    // ---------- Rechnung ----------

    fun parseInvoice(text: String): InvoiceDraft {
        val lines = lines(text)
        val low = text.lowercase()
        val category = bestOf(INVOICE_WORDS, low)
        return InvoiceDraft(
            title = INVOICE_TITLES.firstOrNull { (w, _) -> w in low }?.second ?: category?.takeIf { it != InvoiceCategory.SONSTIGES }?.label,
            invoiceDate = labeledDate(lines, listOf("rechnungsdatum", "belegdatum", "datum")) ?: firstDate(lines),
            invoiceCategory = category,
            amount = total(lines),
            vendor = vendor(lines),
            invoiceNumber = INVOICE_NO.find(text)?.groupValues?.get(2)?.trim(),
            odometerKm = KM.find(text)?.groupValues?.get(2)?.filter { it.isDigit() }?.toIntOrNull()?.takeIf { it in 1..2_000_000 },
        )
    }

    // ---------- Anbauteil ----------

    fun parsePart(text: String): PartDraft {
        val lines = lines(text)
        val low = text.lowercase()
        val approval = approvalType(low, text)
        val isInspection = listOf("abnahmebescheinigung", "§ 19 abs. 3", "§19 abs. 3", "änderungsabnahme", "prüfingenieur").any { it in low }
        val isReceipt = !isInspection && approval == null && listOf("rechnung", "kassenbon", "quittung", "bestellung").any { it in low }
        val receipt = if (isReceipt) parseInvoice(text) else null
        return PartDraft(
            name = labeled(lines, listOf("art des teiles", "art des teils", "genehmigungsgegenstand", "gegenstand", "fahrzeugteil", "bezeichnung", "teilebezeichnung"))
                ?: receipt?.title,
            partCategory = bestOf(PART_WORDS, low)?.let {
                // Felgen-Gutachten nennen ständig Reifengrößen – das Teil ist trotzdem die Felge.
                if (it == PartCategory.REIFEN && PART_WORDS.getValue(PartCategory.RAEDER).any { w -> w in low }) PartCategory.RAEDER else it
            },
            manufacturer = labeled(lines, listOf("hersteller", "inhaber der genehmigung", "inhaber", "antragsteller")),
            partNumber = PART_NO.find(text)?.groupValues?.get(2)?.trim()?.trimEnd('.', ','),
            approvalType = approval,
            approvalNumber = approvalNumber(text),
            conditions = conditions(lines),
            inspectionRequired = when {
                approval?.alwaysNeedsInspection == true -> true
                NEEDS_INSPECTION.containsMatchIn(low) -> true
                else -> null
            },
            inspectedDate = if (isInspection) labeledDate(lines, listOf("datum der abnahme", "abnahmedatum", "datum")) ?: firstDate(lines) else null,
            inspector = if (isInspection) INSPECTORS.firstOrNull { Regex("\\b$it\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) } else null,
            boughtDate = receipt?.invoiceDate,
            price = receipt?.amount,
            seller = receipt?.vendor,
        )
    }

    private fun approvalType(low: String, text: String): ApprovalType? = when {
        "teilegutachten" in low -> ApprovalType.TEILEGUTACHTEN
        "allgemeine bauartgenehmigung" in low || Regex("\\bABG\\b").containsMatchIn(text) -> ApprovalType.ABG
        "allgemeine betriebserlaubnis" in low || Regex("\\bABE\\b").containsMatchIn(text) || KBA.containsMatchIn(text) -> ApprovalType.ABE
        "einzelabnahme" in low || "§ 21" in low || "§21" in low -> ApprovalType.EINZEL
        E_MARK.containsMatchIn(text) || "ece-r" in low || "ece r" in low -> ApprovalType.EG
        else -> null
    }

    private fun approvalNumber(text: String): String? {
        KBA.find(text)?.let { return "KBA ${it.groupValues[1]}" }
        GUTACHTEN_NO.find(text)?.let { return it.groupValues[2].trim().trimEnd('.', ',') }
        E_MARK.find(text)?.let { return it.value.trim().replace(Regex("\\s+"), " ") }
        return null
    }

    /** Auflagen und Hinweise: Zeilen mit typischen Stichworten, höchstens 8. */
    private fun conditions(lines: List<String>): String? {
        val hits = lines.filter { l -> val w = l.lowercase(); CONDITION_WORDS.any { it in w } }
            .map { it.trim().removePrefix("-").removePrefix("•").trim().let { s -> if (s.length > 140) s.take(137) + "…" else s } }
            .filter { it.length >= 8 }
            .distinct()
            .take(8)
        return hits.takeIf { it.isNotEmpty() }?.joinToString("\n") { "• $it" }
    }

    // ---------- Hilfen ----------

    private fun lines(text: String) = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    /** Wert hinter einem Stichwort („Hersteller: X“) oder in der Zeile darunter. */
    private fun labeled(lines: List<String>, labels: List<String>): String? {
        for (label in labels) {
            for ((i, l) in lines.withIndex()) {
                val idx = l.lowercase().indexOf(label)
                if (idx < 0) continue
                val rest = l.substring(idx + label.length).trimStart(' ', ':', '.', '-', '\t').trim()
                val value = rest.ifEmpty { lines.getOrNull(i + 1).orEmpty() }.trim()
                if (value.length >= 2 && value.any { it.isLetterOrDigit() }) return value.take(80)
            }
        }
        return null
    }

    private fun labeledDate(lines: List<String>, labels: List<String>): LocalDate? {
        for (label in labels) {
            for ((i, l) in lines.withIndex()) {
                if (label !in l.lowercase()) continue
                (dates(l) + dates(lines.getOrNull(i + 1).orEmpty())).firstOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun firstDate(lines: List<String>): LocalDate? = lines.firstNotNullOfOrNull { dates(it).firstOrNull() }

    internal fun dates(line: String): List<LocalDate> = DATE.findAll(line).mapNotNull { m ->
        val (d, mo, y) = m.destructured
        val year = y.toInt().let { if (it < 100) 2000 + it else it }
        if (year !in 1980..2100) null else runCatching { LocalDate(year, mo.toInt(), d.toInt()) }.getOrNull()
    }.toList() + ISO_DATE.findAll(line).mapNotNull { runCatching { LocalDate.parse(it.value) }.getOrNull() }

    internal fun amounts(line: String): List<Double> = AMOUNT.findAll(line).mapNotNull { m ->
        (m.groupValues[1].filter { it.isDigit() } + "." + m.groupValues[2]).toDoubleOrNull()
    }.toList()

    /** Gesamtbetrag: Zeile mit „Gesamt“, „Endbetrag“ … (nicht „netto“), sonst der größte Betrag. */
    private fun total(lines: List<String>): Double? {
        for (key in TOTAL_WORDS) {
            for ((i, l) in lines.withIndex()) {
                val w = l.lowercase()
                if (key !in w || ("netto" in w && "brutto" !in w) || "mwst" in w || "ust" in w.split(' ')) continue
                (amounts(l).lastOrNull() ?: amounts(lines.getOrNull(i + 1).orEmpty()).firstOrNull())?.let { return it }
            }
        }
        return lines.flatMap { amounts(it) }.maxOrNull()
    }

    /** Firma: Zeile mit GmbH, AG, Autohaus … weit oben, sonst die erste sinnvolle Zeile. */
    private fun vendor(lines: List<String>): String? {
        val top = lines.take(15)
        top.firstOrNull { l -> COMPANY.containsMatchIn(l) }?.let { return it.take(60) }
        return top.firstOrNull { l ->
            val w = l.lowercase()
            l.count { it.isLetter() } >= 3 && SKIP_VENDOR.none { it in w } && dates(l).isEmpty() && amounts(l).isEmpty()
        }?.take(60)
    }

    /** Kategorie mit den meisten Stichwort-Treffern. */
    private fun <T> bestOf(words: Map<T, List<String>>, low: String): T? =
        words.mapValues { (_, ws) -> ws.sumOf { w -> Regex(Regex.escape(w)).findAll(low).count() } }
            .filterValues { it > 0 }.maxByOrNull { it.value }?.key

    private val DATE = Regex("""\b(\d{1,2})\.\s?(\d{1,2})\.\s?(\d{4}|\d{2})\b""")
    private val ISO_DATE = Regex("""\b\d{4}-\d{2}-\d{2}\b""")
    private val AMOUNT = Regex("""(?<![\d,.])(\d{1,3}(?:[.  ]\d{3})+|\d+),(\d{2})(?!\d)""")
    private val INVOICE_NO = Regex("""(?i)(rechnungs?\s?-?\s?(?:nr|nummer|no)|beleg\s?-?\s?(?:nr|nummer)|invoice\s?(?:no|number|#))\.?\s*[:#]?\s*([A-Z0-9][A-Z0-9\-/]{2,})""")
    private val KM = Regex("""(?i)(km-?stand|kilometerstand|laufleistung|tachostand|km\s?-?\s?stand)\D{0,15}(\d{1,3}(?:[.  ]\d{3})+|\d{2,7})""")
    private val KBA = Regex("""(?i)\bKBA[\s\-]*(?:Nr\.?|Nummer)?\s*[:.]?\s*(\d{5,6})\b""")
    private val E_MARK = Regex("""\b[eE]\s?\d{1,2}\s?[*\-]?\s?\d{2}R?\s?[\-–]?\s?\d{2,}(?:[\s\-*]\d{2,})*\b""")
    private val GUTACHTEN_NO = Regex("""(?i)(gutachten\s?-?\s?(?:nr|nummer)|prüfbericht\s?-?\s?(?:nr|nummer))\.?\s*[:]?\s*([A-Z0-9][A-Z0-9\-/.]{3,})""")
    private val PART_NO = Regex("""(?i)(teile\s?-?\s?nr|art(?:ikel)?\.?\s?-?\s?nr|typ(?:bezeichnung)?|typ)\.?\s*[:]\s*([A-Z0-9][A-Z0-9\-./ ]{2,30})""")
    private val NEEDS_INSPECTION = Regex("""abnahme[^.\n]{0,40}(erforderlich|notwendig|vorzuführen|durchzuführen)|änderungsabnahme|unverzüglich[^.\n]{0,60}vorzuführen""")
    private val COMPANY = Regex("""(?i)\b(gmbh|ag|kg|ohg|e\.\s?k\.|ug|autohaus|kfz|werkstatt|reifen|tankstelle|aral|shell|esso|jet|total|dekra|tüv|gtü|küs|atu|a\.t\.u)\b""")

    private val INSPECTORS = listOf("TÜV", "DEKRA", "GTÜ", "KÜS", "FSP")
    private val TOTAL_WORDS = listOf("gesamtbetrag", "rechnungsbetrag", "endbetrag", "zu zahlen", "zahlbetrag", "brutto", "gesamtsumme", "gesamt", "summe", "total", "betrag")
    private val SKIP_VENDOR = listOf("rechnung", "seite", "datum", "kunde", "beleg", "quittung", "kassenbon", "lieferschein")
    private val CONDITION_WORDS = listOf("auflage", "zulässig", "mitzuführen", "mitführ", "eintrag", "nur für", "nur in verbindung", "einpresstiefe", "reifengröße", "bereifung", "freigängigkeit", "hinweis")

    private val INVOICE_TITLES = listOf(
        "hauptuntersuchung" to "Hauptuntersuchung (TÜV)", "inspektion" to "Inspektion", "ölwechsel" to "Ölwechsel",
        "reifenwechsel" to "Reifenwechsel", "radwechsel" to "Reifenwechsel", "winterreifen" to "Winterreifen", "sommerreifen" to "Sommerreifen",
        "bremse" to "Bremsen", "zahnriemen" to "Zahnriemen", "batterie" to "Batterie", "kfz-steuer" to "Kfz-Steuer",
        "haftpflicht" to "Kfz-Versicherung", "waschanlage" to "Autowäsche",
    )

    private val INVOICE_WORDS = mapOf(
        InvoiceCategory.TANKEN to listOf("kraftstoff", "super e10", "super e5", "super plus", "diesel", "zapfsäule", "tankstelle", "eur/l", "€/l"),
        InvoiceCategory.REIFEN to listOf("reifen", "radwechsel", "auswuchten", "felge"),
        InvoiceCategory.PRUEFUNG to listOf("hauptuntersuchung", "abgasuntersuchung", "prüfbericht", "§ 29", "plakette"),
        InvoiceCategory.VERSICHERUNG to listOf("versicherung", "versicherungsschein", "beitrag", "haftpflicht", "kasko"),
        InvoiceCategory.STEUER to listOf("kraftfahrzeugsteuer", "kfz-steuer", "hauptzollamt"),
        InvoiceCategory.PFLEGE to listOf("wäsche", "waschanlage", "waschstraße", "aufbereitung", "politur", "innenreinigung"),
        InvoiceCategory.PARKEN to listOf("parkhaus", "parkschein", "parken", "parkgebühr", "maut", "vignette"),
        InvoiceCategory.WERKSTATT to listOf("inspektion", "ölwechsel", "arbeitslohn", "arbeitswert", "werkstatt", "reparatur", "montage", "diagnose", "fahrzeug-ident"),
        InvoiceCategory.TEILE to listOf("artikel", "versand", "versandkosten", "bestellung", "menge", "art.-nr", "artikelnummer"),
    )

    private val PART_WORDS = mapOf(
        PartCategory.RAEDER to listOf("felge", "sonderrad", "leichtmetallrad", "räder", "spurverbreiterung", "spurplatte", "einpresstiefe"),
        PartCategory.REIFEN to listOf("reifen", "bereifung"),
        PartCategory.FAHRWERK to listOf("fahrwerk", "federn", "tieferlegung", "stoßdämpfer", "domlager", "stabilisator"),
        PartCategory.BREMSEN to listOf("bremse", "bremsscheibe", "bremsbel", "bremssattel"),
        PartCategory.ABGAS to listOf("auspuff", "abgasanlage", "schalldämpfer", "endrohr", "katalysator", "downpipe"),
        PartCategory.BELEUCHTUNG to listOf("scheinwerfer", "leuchte", "blinker", "nebelschein", "tagfahrlicht", "led-"),
        PartCategory.KAROSSERIE to listOf("spoiler", "schürze", "diffusor", "kotflügel", "schweller", "kühlergrill", "lippe", "heckflügel"),
        PartCategory.INNENRAUM to listOf("lenkrad", "sportsitz", "sitzschale", "schaltknauf", "pedal"),
        PartCategory.MOTOR to listOf("leistungssteigerung", "chiptuning", "steuergerät", "luftfilter", "ansaug", "turbolader", "ladeluftkühler"),
        PartCategory.ELEKTRIK to listOf("radio", "navigation", "lautsprecher", "kamera", "anhängerkupplung"),
    )
}

/** Leere Textfelder bekommen den gelesenen Wert, ausgefüllte bleiben. */
fun fillIfBlank(current: String, value: String?): String = if (current.isBlank() && !value.isNullOrBlank()) value.trim() else current
