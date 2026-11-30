package de.autoapp.obd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.DocumentAi
import de.autoapp.obd.data.fillIfBlank
import de.autoapp.obd.data.Invoice
import de.autoapp.obd.data.InvoiceCategory
import de.autoapp.obd.data.Invoices
import de.autoapp.obd.data.PickedFile
import de.autoapp.obd.data.de
import de.autoapp.obd.data.parseGermanDate
import de.autoapp.obd.data.parseGermanNumber
import de.autoapp.obd.data.today
import de.autoapp.obd.rememberDocumentPicker
import kotlinx.coroutines.launch

/** Wo man im Reiter „Rechnungen“ gerade ist. */
private sealed interface RView {
    data object List : RView
    data class Detail(val id: Long) : RView
    /** id null = neue Rechnung mit den schon gescannten [files]. */
    data class Edit(val id: Long?, val files: kotlin.collections.List<PickedFile>) : RView
}

@Composable
fun RechnungenScreen(data: AppData, store: AppStore, openInvoiceId: Long?, onInvoiceOpened: () -> Unit) {
    var view by remember { mutableStateOf<RView>(if (openInvoiceId != null) RView.Detail(openInvoiceId) else RView.List) }
    LaunchedEffect(openInvoiceId) {
        if (openInvoiceId != null) {
            view = RView.Detail(openInvoiceId)
            onInvoiceOpened()
        }
    }
    when (val v = view) {
        RView.List -> InvoiceList(
            data, store,
            onOpen = { view = RView.Detail(it) },
            onNew = { files -> view = RView.Edit(null, files) },
        )
        is RView.Detail -> {
            val inv = data.invoices.find { it.id == v.id }
            if (inv == null) {
                LaunchedEffect(Unit) { view = RView.List }
            } else {
                InvoiceDetail(
                    data, store, inv,
                    onBack = { view = RView.List },
                    onEdit = { view = RView.Edit(inv.id, emptyList()) },
                )
            }
        }
        is RView.Edit -> InvoiceForm(
            store,
            existing = v.id?.let { id -> data.invoices.find { it.id == id } },
            initialFiles = v.files,
            onCancel = { view = if (v.id != null) RView.Detail(v.id) else RView.List },
            onSaved = { view = RView.Detail(it) },
        )
    }
}

// ---------- Liste ----------

@Composable
private fun InvoiceList(data: AppData, store: AppStore, onOpen: (Long) -> Unit, onNew: (List<PickedFile>) -> Unit) {
    val c = colors()
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<InvoiceCategory?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberDocumentPicker(
        onPicked = { files -> if (files.isNotEmpty()) { error = null; onNew(files) } },
        onError = { error = it },
    )

    val all = data.invoices
    val year = today().year
    val thisYear = all.filter { it.date.year == year }
    val counts = Invoices.countByCategory(all)
    val shown = Invoices.filter(all, category, query)

    val count = if (all.size == 1) "1 Beleg" else "${all.size} Belege"
    ScreenColumn {
        ScreenHeader("Rechnungen", "$count · $year: ${euro(Invoices.total(thisYear))}")

        AppCard {
            Label("Beleg hinzufügen")
            PickerButtons(picker, primary = true)
            PillButton("Ohne Scan anlegen", onClick = { onNew(emptyList()) }, primary = false, icon = AppIcons.Plus)
            error?.let { Text(it, color = c.bad, fontSize = 13.sp) }
        }

        if (all.isEmpty()) {
            AppCard {
                Icon(AppIcons.Receipt, null, tint = c.muted, modifier = Modifier.size(28.dp))
                Text("Hier landen deine Rechnungen", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Scanne Werkstatt-, Teile- oder Tankrechnungen ab. Sie werden nach Jahr und Kategorie sortiert, " +
                        "du findest sie über die Suche und siehst, was das Auto im Jahr kostet. Alles bleibt auf diesem Gerät.",
                    color = c.muted, fontSize = 14.sp, lineHeight = 20.sp,
                )
            }
            return@ScreenColumn
        }

        if (thisYear.isNotEmpty()) YearSummary(year, thisYear)

        SearchField(query, { query = it }, "Rechnungen durchsuchen")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Alle (${all.size})", category == null, { category = null })
            counts.forEach { (cat, n) -> Chip("${cat.label} ($n)", category == cat, { category = if (category == cat) null else cat }) }
        }

        if (shown.isEmpty()) {
            Text("Nichts gefunden.", color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        Invoices.byYear(shown).forEach { (y, list) ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(y.toString(), color = c.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(euro(Invoices.total(list)), color = c.muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            AppCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), spacing = 0.dp) {
                list.forEachIndexed { i, inv ->
                    if (i > 0) CardDivider()
                    InvoiceRow(store, inv) { onOpen(inv.id) }
                }
            }
        }
    }
}

@Composable
private fun YearSummary(year: Int, list: List<Invoice>) {
    val c = colors()
    val byCat = list.groupBy { it.category }
        .map { (cat, l) -> cat to Invoices.total(l) }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .take(3)
    AppCard {
        Label("$year")
        BigValue(Invoices.total(list).de(2), "€")
        Text(
            if (list.size == 1) "1 Rechnung in diesem Jahr" else "${list.size} Rechnungen in diesem Jahr",
            color = c.muted, fontSize = 13.sp,
        )
        val max = byCat.maxOfOrNull { it.second } ?: 0.0
        byCat.forEach { (cat, sum) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(cat.label, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(euro(sum), color = c.muted, fontSize = 13.sp)
                }
                ProgressBar(if (max > 0) (sum / max).toFloat() else 0f)
            }
        }
    }
}

@Composable
private fun InvoiceRow(store: AppStore, inv: Invoice, onClick: () -> Unit) {
    val c = colors()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DocThumb(store, inv.files.firstOrNull(), AppIcons.Receipt)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(inv.title, color = c.text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(inv.vendor.ifBlank { null }, inv.date.de(), inv.category.label).joinToString(" · "),
                color = c.muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            inv.amount?.let { Text(euro(it), color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            if (inv.files.size > 1) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Icon(AppIcons.Paperclip, null, tint = c.muted, modifier = Modifier.size(14.dp))
                    Text("${inv.files.size}", color = c.muted, fontSize = 12.sp)
                }
            }
        }
    }
}

// ---------- Detail ----------

@Composable
private fun InvoiceDetail(data: AppData, store: AppStore, inv: Invoice, onBack: () -> Unit, onEdit: () -> Unit) {
    val c = colors()
    var viewerAt by remember { mutableStateOf<Int?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val linkedParts = data.parts.filter { it.invoiceId == inv.id }

    ScreenColumn {
        ScreenHeader("Rechnung", onBack = onBack)

        AppCard {
            Text(inv.title, color = c.text, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            Row { StatusChip(inv.category.label, dot = c.accent) }
            inv.amount?.let { BigValue(it.de(2), "€") }
        }

        if (inv.files.isNotEmpty()) {
            AppCard {
                Label(if (inv.files.size == 1) "Seite" else "${inv.files.size} Seiten")
                DocPages(store, inv.files) { viewerAt = it }
            }
        }

        InfoCard(
            "Angaben",
            listOf(
                "Datum" to inv.date.de(),
                "Händler / Werkstatt" to inv.vendor,
                "Rechnungsnummer" to inv.invoiceNumber,
                "Kilometerstand" to inv.odometerKm?.let { "${it.de()} km" },
                "Notiz" to inv.note,
            ),
        )

        if (linkedParts.isNotEmpty()) {
            AppCard(spacing = 6.dp) {
                Label("Verknüpfung")
                Text(
                    "Gehört zu Anbauteil: " + linkedParts.joinToString(", ") { it.name },
                    color = c.text, fontSize = 14.sp, lineHeight = 19.sp,
                )
            }
        }

        PillButton("Bearbeiten", onClick = onEdit, modifier = Modifier.fillMaxWidth(), icon = AppIcons.Edit)
        PillButton("Löschen", onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth(), primary = false, icon = AppIcons.Trash)
    }

    viewerAt?.let { start ->
        DocViewer(store, inv.files.map { ViewerPage(it, inv.title) }, start) { viewerAt = null }
    }
    if (confirmDelete) {
        val n = inv.files.size
        FormDialog(
            title = "Rechnung löschen?",
            confirmText = "Löschen",
            onDismiss = { confirmDelete = false },
            onConfirm = { store.removeInvoice(inv.id); onBack(); true },
        ) {
            Text(
                "Die Rechnung und ihre ${if (n == 1) "1 Seite" else "$n Seiten"} werden von diesem Gerät gelöscht.",
                color = c.text, fontSize = 14.sp,
            )
        }
    }
}

// ---------- Formular ----------

@Composable
private fun InvoiceForm(
    store: AppStore,
    existing: Invoice?,
    initialFiles: List<PickedFile>,
    onCancel: () -> Unit,
    onSaved: (Long) -> Unit,
) {
    val c = colors()
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var category by remember { mutableStateOf(existing?.category ?: InvoiceCategory.SONSTIGES) }
    var date by remember { mutableStateOf((existing?.date ?: today()).de()) }
    var amount by remember { mutableStateOf(existing?.amount?.de(2) ?: "") }
    var vendor by remember { mutableStateOf(existing?.vendor ?: "") }
    var number by remember { mutableStateOf(existing?.invoiceNumber ?: "") }
    var km by remember { mutableStateOf(existing?.odometerKm?.toString() ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val kept = remember { mutableStateListOf<de.autoapp.obd.data.Attachment>().also { l -> existing?.let { l.addAll(it.files) } } }
    val added = remember { mutableStateListOf<PickedFile>().also { it.addAll(initialFiles) } }

    val scope = rememberCoroutineScope()
    val ai = rememberDocumentAi(store, "invoice") { text ->
        val d = DocumentAi.parseInvoice(text)
        var n = 0
        fun fill(cur: String, v: String?, set: (String) -> Unit) { val nv = fillIfBlank(cur, v); if (nv != cur) { set(nv); n++ } }
        fill(title, d.title) { title = it }
        if (existing == null) d.invoiceDate?.de()?.takeIf { it != date }?.let { date = it; n++ }
        if (category == InvoiceCategory.SONSTIGES) d.invoiceCategory?.takeIf { it != category }?.let { category = it; n++ }
        fill(amount, d.amount?.de(2)) { amount = it }
        fill(vendor, d.vendor) { vendor = it }
        fill(number, d.invoiceNumber) { number = it }
        fill(km, d.odometerKm?.toString()) { km = it }
        n
    }
    fun readWithAi() { scope.launch { ai.run(store.pickedFilesOf(kept, added)) } }
    LaunchedEffect(Unit) { if (existing == null && initialFiles.isNotEmpty()) ai.run(initialFiles) }

    val picker = rememberDocumentPicker(
        onPicked = { files -> if (files.isNotEmpty()) { error = null; added.addAll(files); if (existing == null) readWithAi() } },
        onError = { error = it },
    )

    fun save() {
        val d = parseGermanDate(date)
        val amountVal = parseGermanNumber(amount)
        val kmVal = km.filter { it.isDigit() }.toIntOrNull()
        error = when {
            title.isBlank() -> "Bitte einen Titel eingeben."
            d == null -> "Bitte ein Datum wie 31.12.2026 eingeben."
            amount.isNotBlank() && (amountVal == null || amountVal < 0) -> "Der Betrag ist keine gültige Zahl."
            km.isNotBlank() && kmVal == null -> "Der Kilometerstand ist keine gültige Zahl."
            else -> null
        }
        if (error != null || d == null) return
        val base = existing ?: Invoice(title = "", date = d)
        val saved = store.saveInvoice(
            base.copy(
                title = title.trim(),
                date = d,
                category = category,
                amount = if (amount.isBlank()) null else amountVal,
                vendor = vendor.trim(),
                invoiceNumber = number.trim(),
                odometerKm = if (km.isBlank()) null else kmVal,
                note = note.trim(),
                files = kept.toList(),
            ),
            added.toList(),
        )
        onSaved(saved.id)
    }

    ScreenColumn {
        ScreenHeader(if (existing == null) "Neue Rechnung" else "Rechnung bearbeiten", onBack = onCancel)

        AppCard {
            Label("Seiten")
            PageStrip(
                store, kept, added,
                onRemoveExisting = { kept.remove(it) },
                onRemovePicked = { added.remove(it) },
            )
            PickerButtons(picker)
            DocumentAiBar(ai, hasFiles = kept.isNotEmpty() || added.isNotEmpty(), onRun = ::readWithAi)
        }

        AppCard {
            AppTextField(title, { title = it }, "Titel *", placeholder = "Inspektion 120.000 km")
            Label("Kategorie")
            ChoiceChips(InvoiceCategory.entries, category, { it.label }, { category = it })
            DateField(date, { date = it }, "Datum *")
            AppTextField(amount, { amount = it }, "Betrag in € (optional)", keyboardType = KeyboardType.Decimal)
            AppTextField(vendor, { vendor = it }, "Händler / Werkstatt")
            AppTextField(number, { number = it }, "Rechnungsnummer")
            AppTextField(km, { km = it }, "Kilometerstand (optional)", keyboardType = KeyboardType.Number)
            MultiLineField(note, { note = it }, "Notiz")
        }

        error?.let { Text(it, color = c.bad, fontSize = 13.sp) }
        PillButton("Speichern", onClick = ::save, modifier = Modifier.fillMaxWidth(), icon = AppIcons.Check)
        PillButton("Abbrechen", onClick = onCancel, modifier = Modifier.fillMaxWidth(), primary = false)
    }
}
