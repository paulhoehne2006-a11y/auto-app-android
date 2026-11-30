package de.autoapp.obd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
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
import de.autoapp.obd.data.ApprovalType
import de.autoapp.obd.data.Attachment
import de.autoapp.obd.data.Part
import de.autoapp.obd.data.PartCategory
import de.autoapp.obd.data.Parts
import de.autoapp.obd.data.PickedFile
import de.autoapp.obd.data.StatusLevel
import de.autoapp.obd.data.de
import de.autoapp.obd.data.parseGermanDate
import de.autoapp.obd.data.parseGermanNumber
import de.autoapp.obd.data.status
import de.autoapp.obd.rememberDocumentPicker
import kotlinx.coroutines.launch

/** Wo man im Reiter „ABE“ gerade ist. */
private sealed interface AView {
    data object List : AView
    data class Detail(val id: Long) : AView
    /** id null = neues Teil mit den schon gescannten [files]. */
    data class Edit(val id: Long?, val files: kotlin.collections.List<PickedFile>) : AView
}

@Composable
fun AbeScreen(data: AppData, store: AppStore, onOpenInvoice: (Long) -> Unit) {
    var view by remember { mutableStateOf<AView>(AView.List) }
    when (val v = view) {
        AView.List -> PartList(
            data, store,
            onOpen = { view = AView.Detail(it) },
            onNew = { files -> view = AView.Edit(null, files) },
        )
        is AView.Detail -> {
            val part = data.parts.find { it.id == v.id }
            if (part == null) {
                LaunchedEffect(Unit) { view = AView.List }
            } else {
                PartDetail(
                    data, store, part,
                    onBack = { view = AView.List },
                    onEdit = { view = AView.Edit(part.id, emptyList()) },
                    onOpenInvoice = onOpenInvoice,
                )
            }
        }
        is AView.Edit -> PartForm(
            data, store,
            existing = v.id?.let { id -> data.parts.find { it.id == id } },
            initialFiles = v.files,
            onCancel = { view = if (v.id != null) AView.Detail(v.id) else AView.List },
            onSaved = { view = AView.Detail(it) },
        )
    }
}

@Composable
private fun levelColor(level: StatusLevel): Color {
    val c = colors()
    return when (level) {
        StatusLevel.OK -> c.ok
        StatusLevel.INFO -> c.accent
        StatusLevel.WARN -> c.warn
        StatusLevel.NEUTRAL -> c.muted
    }
}

private fun approvalText(p: Part): String =
    p.approval.short + p.approvalNumber.trim().let { if (it.isEmpty()) "" else " $it" }

private fun statusExplanation(p: Part): String = when (p.status.text) {
    "ABE mitführen" -> "Die ABE (oder eine Kopie) gehört ins Auto und muss bei einer Kontrolle gezeigt werden."
    "Abnahme fehlt" -> "Für dieses Teil ist eine Abnahme beim Prüfer (TÜV, DEKRA, GTÜ …) nötig. " +
        "Ohne Abnahme kann die Betriebserlaubnis des Autos erlöschen."
    "Abnahme mitführen" -> "Die Abnahmebescheinigung gehört ins Auto, bis die Änderung in den Fahrzeugpapieren eingetragen ist."
    "Eingetragen" -> "In den Fahrzeugpapieren eingetragen – es muss nichts mehr mitgeführt werden."
    "Prüfzeichen am Teil" -> "Das Prüfzeichen ist am Teil angebracht, Papiere müssen nicht mitgeführt werden."
    "Ausgebaut" -> "Das Teil ist ausgebaut. Der Eintrag bleibt zur Dokumentation erhalten."
    else -> "Für dieses Teil sind keine Papiere nötig."
}

// ---------- Liste ----------

@Composable
private fun PartList(data: AppData, store: AppStore, onOpen: (Long) -> Unit, onNew: (List<PickedFile>) -> Unit) {
    val c = colors()
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var showCarry by remember { mutableStateOf(false) }
    val picker = rememberDocumentPicker(
        onPicked = { files -> if (files.isNotEmpty()) { error = null; onNew(files) } },
        onError = { error = it },
    )

    val installed = data.parts.count { !it.removed }
    val carry = Parts.mustCarry(data.parts)
    val missing = Parts.missingInspection(data.parts)
    val carryPages = carry.flatMap { p -> p.files.map { ViewerPage(it, "${p.name} · ${approvalText(p)}") } }
    val shown = Parts.filter(data.parts, query)

    ScreenColumn {
        ScreenHeader(
            "Anbauteile",
            "$installed eingebaut · " + if (carry.size == 1) "1 ABE mitführen" else "${carry.size} ABEs mitführen",
        )

        AppCard {
            Label("Für die Kontrolle")
            BigValue(carry.size.toString(), if (carry.size == 1) "Dokument im Auto" else "Dokumente im Auto")
            if (carry.isEmpty()) {
                Text("Aktuell musst du keine ABE mitführen.", color = c.muted, fontSize = 13.sp)
            }
            carry.filter { it.files.isEmpty() }.forEach {
                Text("Für ${it.name} fehlt noch der Scan.", color = c.warn, fontSize = 13.sp, lineHeight = 18.sp)
            }
            if (carryPages.isNotEmpty()) {
                PillButton("ABEs zeigen", onClick = { showCarry = true }, icon = AppIcons.Shield)
            }
        }

        if (missing.isNotEmpty()) {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(AppIcons.Warning, null, tint = c.warn, modifier = Modifier.size(22.dp))
                    Text(
                        "Abnahme fehlt: " + missing.joinToString(", ") { it.name },
                        color = c.text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        AppCard {
            Label("Teil hinzufügen")
            PickerButtons(picker, primary = true)
            PillButton("Ohne Scan anlegen", onClick = { onNew(emptyList()) }, primary = false, icon = AppIcons.Plus)
            error?.let { Text(it, color = c.bad, fontSize = 13.sp) }
        }

        if (data.parts.isEmpty()) {
            AppCard {
                Icon(AppIcons.Shield, null, tint = c.muted, modifier = Modifier.size(28.dp))
                Text("Anbauteile und ihre Papiere", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Lege Felgen, Fahrwerk, Auspuff und andere Anbauteile an und scanne ABE, Gutachten oder " +
                        "Abnahmebescheinigung. Die App zeigt dir, was ins Auto gehört und wo noch eine Abnahme fehlt.",
                    color = c.muted, fontSize = 14.sp, lineHeight = 20.sp,
                )
            }
            return@ScreenColumn
        }

        SearchField(query, { query = it }, "Anbauteile durchsuchen")
        if (shown.isEmpty()) {
            Text("Nichts gefunden.", color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        val active = shown.filter { !it.removed }
        PartCategory.entries.forEach { cat ->
            val list = active.filter { it.category == cat }
            if (list.isNotEmpty()) PartGroup(cat.label, list, store, onOpen)
        }
        val removed = shown.filter { it.removed }
        if (removed.isNotEmpty()) PartGroup("Ausgebaut", removed, store, onOpen)
    }

    if (showCarry) DocViewer(store, carryPages) { showCarry = false }
}

@Composable
private fun PartGroup(title: String, list: List<Part>, store: AppStore, onOpen: (Long) -> Unit) {
    Label(title, Modifier.padding(top = 4.dp))
    AppCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), spacing = 0.dp) {
        list.forEachIndexed { i, p ->
            if (i > 0) CardDivider()
            PartRow(store, p) { onOpen(p.id) }
        }
    }
}

@Composable
private fun PartRow(store: AppStore, p: Part, onClick: () -> Unit) {
    val c = colors()
    val st = p.status
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).alpha(if (p.removed) 0.55f else 1f)
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DocThumb(store, p.files.firstOrNull(), AppIcons.Shield)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(p.name, color = c.text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(p.manufacturer.ifBlank { null }, approvalText(p)).joinToString(" · "),
                color = c.muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Row { StatusChip(st.text, levelColor(st.level)) }
        }
    }
}

// ---------- Detail ----------

@Composable
private fun PartDetail(
    data: AppData,
    store: AppStore,
    p: Part,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenInvoice: (Long) -> Unit,
) {
    val c = colors()
    val st = p.status
    var viewerAt by remember { mutableStateOf<Int?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val invoice = p.invoiceId?.let { id -> data.invoices.find { it.id == id } }

    ScreenColumn {
        ScreenHeader("Anbauteil", onBack = onBack)

        AppCard {
            Text(p.name, color = c.text, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            Text(
                listOfNotNull(p.manufacturer.ifBlank { null }, approvalText(p)).joinToString(" · "),
                color = c.muted, fontSize = 13.sp,
            )
            Row { StatusChip(st.text, levelColor(st.level)) }
            Text(statusExplanation(p), color = c.text, fontSize = 14.sp, lineHeight = 20.sp)
            Text(
                "Hinweise ohne Gewähr – maßgeblich sind die Auflagen in deinem Dokument.",
                color = c.muted, fontSize = 12.sp, lineHeight = 16.sp,
            )
        }

        AppCard {
            Label("Dokumente")
            if (p.files.isEmpty()) {
                Text("Noch kein Scan hinterlegt. Über „Bearbeiten“ kannst du ABE oder Gutachten hinzufügen.", color = c.muted, fontSize = 14.sp, lineHeight = 20.sp)
            } else {
                DocPages(store, p.files) { viewerAt = it }
            }
        }

        InfoCard(
            "Teil",
            listOf("Kategorie" to p.category.label, "Hersteller" to p.manufacturer, "Teilenummer" to p.partNumber),
        )
        InfoCard(
            "Genehmigung",
            listOf(
                "Art" to p.approval.label,
                "Nummer" to p.approvalNumber,
                "Auflagen" to p.conditions,
                "Abnahme" to when {
                    !p.needsInspection -> null
                    p.inspectedOn != null -> "Abgenommen am ${p.inspectedOn.de()}"
                    else -> "Nötig, noch nicht erfolgt"
                },
                "Prüfstelle" to p.inspector.takeIf { p.needsInspection },
                "Fahrzeugpapiere" to if (p.registered) "Eingetragen" else null,
            ),
        )
        InfoCard(
            "Einbau",
            listOf("Datum" to p.installedOn?.de(), "Kilometerstand" to p.installedKm?.let { "${it.de()} km" }, "Eingebaut von" to p.installedBy),
        )
        InfoCard(
            "Kauf",
            listOf("Datum" to p.boughtOn?.de(), "Preis" to p.price?.let { euro(it) }, "Händler" to p.seller),
        )
        if (invoice != null) {
            AppCard {
                Label("Verknüpfte Rechnung")
                ListRow(
                    title = invoice.title,
                    subtitle = invoice.date.de(),
                    trailingText = invoice.amount?.let { euro(it) },
                    trailingColor = c.text,
                    onClick = { onOpenInvoice(invoice.id) },
                ) { Icon(AppIcons.ChevronRight, null, tint = c.muted, modifier = Modifier.size(18.dp)) }
            }
        }
        InfoCard("Notiz", listOf("Notiz" to p.note))

        PillButton("Bearbeiten", onClick = onEdit, modifier = Modifier.fillMaxWidth(), icon = AppIcons.Edit)
        PillButton("Löschen", onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth(), primary = false, icon = AppIcons.Trash)
    }

    viewerAt?.let { start ->
        DocViewer(store, p.files.map { ViewerPage(it, "${p.name} · ${approvalText(p)}") }, start) { viewerAt = null }
    }
    if (confirmDelete) {
        val n = p.files.size
        FormDialog(
            title = "Anbauteil löschen?",
            confirmText = "Löschen",
            onDismiss = { confirmDelete = false },
            onConfirm = { store.removePart(p.id); onBack(); true },
        ) {
            Text(
                "„${p.name}“ und " + (if (n == 1) "die 1 Seite" else "die $n Seiten") +
                    " werden von diesem Gerät gelöscht. Die verknüpfte Rechnung bleibt erhalten.",
                color = c.text, fontSize = 14.sp,
            )
        }
    }
}

// ---------- Formular ----------

private fun numberLabel(t: ApprovalType): String? = when (t) {
    ApprovalType.ABE, ApprovalType.ABG -> "KBA-Nummer"
    ApprovalType.EG -> "Prüfzeichen (z. B. E1 12345)"
    ApprovalType.TEILEGUTACHTEN, ApprovalType.EINZEL -> "Gutachten-Nr."
    ApprovalType.KEINE -> null
}

@Composable
private fun PartForm(
    data: AppData,
    store: AppStore,
    existing: Part?,
    initialFiles: List<PickedFile>,
    onCancel: () -> Unit,
    onSaved: (Long) -> Unit,
) {
    val c = colors()
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var category by remember { mutableStateOf(existing?.category ?: PartCategory.SONSTIGES) }
    var manufacturer by remember { mutableStateOf(existing?.manufacturer ?: "") }
    var partNumber by remember { mutableStateOf(existing?.partNumber ?: "") }
    var approval by remember { mutableStateOf(existing?.approval ?: ApprovalType.ABE) }
    var approvalNumber by remember { mutableStateOf(existing?.approvalNumber ?: "") }
    var conditions by remember { mutableStateOf(existing?.conditions ?: "") }
    var inspection by remember { mutableStateOf(existing?.inspectionRequired ?: false) }
    var inspectedOn by remember { mutableStateOf(existing?.inspectedOn?.de() ?: "") }
    var inspector by remember { mutableStateOf(existing?.inspector ?: "") }
    var registered by remember { mutableStateOf(existing?.registered ?: false) }
    var installedOn by remember { mutableStateOf(existing?.installedOn?.de() ?: "") }
    var installedKm by remember { mutableStateOf(existing?.installedKm?.toString() ?: "") }
    var installedBy by remember { mutableStateOf(existing?.installedBy ?: "") }
    var boughtOn by remember { mutableStateOf(existing?.boughtOn?.de() ?: "") }
    var price by remember { mutableStateOf(existing?.price?.de(2) ?: "") }
    var seller by remember { mutableStateOf(existing?.seller ?: "") }
    var invoiceId by remember { mutableStateOf(existing?.invoiceId) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var removed by remember { mutableStateOf(existing?.removed ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pickInvoice by remember { mutableStateOf(false) }
    val kept = remember { mutableStateListOf<Attachment>().also { l -> existing?.let { l.addAll(it.files) } } }
    val added = remember { mutableStateListOf<PickedFile>().also { it.addAll(initialFiles) } }

    val scope = rememberCoroutineScope()
    val ai = rememberDocumentAi(store, "part") { text ->
        val d = DocumentAi.parsePart(text)
        var n = 0
        fun fill(cur: String, v: String?, set: (String) -> Unit) { val nv = fillIfBlank(cur, v); if (nv != cur) { set(nv); n++ } }
        fill(name, d.name) { name = it }
        if (category == PartCategory.SONSTIGES) d.partCategory?.takeIf { it != category }?.let { category = it; n++ }
        fill(manufacturer, d.manufacturer) { manufacturer = it }
        fill(partNumber, d.partNumber) { partNumber = it }
        if (existing == null) d.approvalType?.takeIf { it != approval }?.let { approval = it; n++ }
        fill(approvalNumber, d.approvalNumber) { approvalNumber = it }
        fill(conditions, d.conditions) { conditions = it }
        if (d.inspectionRequired == true && !inspection) { inspection = true; n++ }
        fill(inspectedOn, d.inspectedDate?.de()) { inspectedOn = it }
        fill(inspector, d.inspector) { inspector = it }
        fill(boughtOn, d.boughtDate?.de()) { boughtOn = it }
        fill(price, d.price?.de(2)) { price = it }
        fill(seller, d.seller) { seller = it }
        n
    }
    fun readWithAi() { scope.launch { ai.run(store.pickedFilesOf(kept, added)) } }
    LaunchedEffect(Unit) { if (existing == null && initialFiles.isNotEmpty()) ai.run(initialFiles) }

    val picker = rememberDocumentPicker(
        onPicked = { files -> if (files.isNotEmpty()) { error = null; added.addAll(files); if (existing == null) readWithAi() } },
        onError = { error = it },
    )
    val needsInspection = inspection || approval.alwaysNeedsInspection

    fun save() {
        fun badDate(s: String) = s.isNotBlank() && parseGermanDate(s) == null
        val priceVal = parseGermanNumber(price)
        val kmVal = installedKm.filter { it.isDigit() }.toIntOrNull()
        error = when {
            name.isBlank() -> "Bitte einen Namen eingeben."
            needsInspection && badDate(inspectedOn) -> "Bitte das Abnahmedatum wie 31.12.2026 eingeben."
            badDate(installedOn) -> "Bitte das Einbaudatum wie 31.12.2026 eingeben."
            installedKm.isNotBlank() && kmVal == null -> "Der Kilometerstand ist keine gültige Zahl."
            badDate(boughtOn) -> "Bitte das Kaufdatum wie 31.12.2026 eingeben."
            price.isNotBlank() && (priceVal == null || priceVal < 0) -> "Der Preis ist keine gültige Zahl."
            else -> null
        }
        if (error != null) return
        val base = existing ?: Part(name = "")
        val saved = store.savePart(
            base.copy(
                name = name.trim(),
                category = category,
                manufacturer = manufacturer.trim(),
                partNumber = partNumber.trim(),
                approval = approval,
                approvalNumber = if (approval == ApprovalType.KEINE) "" else approvalNumber.trim(),
                conditions = conditions.trim(),
                inspectionRequired = needsInspection,
                inspectedOn = if (needsInspection) parseGermanDate(inspectedOn) else null,
                inspector = if (needsInspection) inspector.trim() else "",
                registered = registered,
                installedOn = parseGermanDate(installedOn),
                installedKm = if (installedKm.isBlank()) null else kmVal,
                installedBy = installedBy.trim(),
                boughtOn = parseGermanDate(boughtOn),
                price = if (price.isBlank()) null else priceVal,
                seller = seller.trim(),
                invoiceId = invoiceId,
                removed = removed,
                note = note.trim(),
                files = kept.toList(),
            ),
            added.toList(),
        )
        onSaved(saved.id)
    }

    ScreenColumn {
        ScreenHeader(if (existing == null) "Neues Anbauteil" else "Anbauteil bearbeiten", onBack = onCancel)

        AppCard {
            Label("Dokumente")
            PageStrip(store, kept, added, onRemoveExisting = { kept.remove(it) }, onRemovePicked = { added.remove(it) })
            PickerButtons(picker)
            DocumentAiBar(ai, hasFiles = kept.isNotEmpty() || added.isNotEmpty(), onRun = ::readWithAi)
        }

        AppCard {
            Label("Teil")
            AppTextField(name, { name = it }, "Name *", placeholder = "z. B. Sommerfelgen 18 Zoll")
            ChoiceChips(PartCategory.entries, category, { it.label }, { category = it })
            AppTextField(manufacturer, { manufacturer = it }, "Hersteller")
            AppTextField(partNumber, { partNumber = it }, "Teilenummer")
        }

        AppCard {
            Label("Genehmigung")
            ChoiceChips(ApprovalType.entries, approval, { it.short }, { approval = it })
            Text(approval.label, color = c.muted, fontSize = 13.sp)
            numberLabel(approval)?.let { AppTextField(approvalNumber, { approvalNumber = it }, it) }
            MultiLineField(conditions, { conditions = it }, "Auflagen und Hinweise")
            SwitchRow(
                "Abnahme beim Prüfer nötig",
                if (approval.alwaysNeedsInspection) "Bei dieser Art immer nötig" else null,
                needsInspection,
            ) { if (!approval.alwaysNeedsInspection) inspection = it }
            if (needsInspection) {
                DateField(inspectedOn, { inspectedOn = it }, "Abgenommen am")
                AppTextField(inspector, { inspector = it }, "Prüfstelle", placeholder = "z. B. TÜV Süd, Berlin")
            }
            SwitchRow("In Fahrzeugpapiere eingetragen", null, registered) { registered = it }
        }

        AppCard {
            Label("Einbau")
            DateField(installedOn, { installedOn = it }, "Datum")
            AppTextField(installedKm, { installedKm = it }, "Kilometerstand", keyboardType = KeyboardType.Number)
            AppTextField(installedBy, { installedBy = it }, "Eingebaut von")
        }

        AppCard {
            Label("Kauf")
            DateField(boughtOn, { boughtOn = it }, "Datum")
            AppTextField(price, { price = it }, "Preis in €", keyboardType = KeyboardType.Decimal)
            AppTextField(seller, { seller = it }, "Händler")
            val linked = invoiceId?.let { id -> data.invoices.find { it.id == id } }
            ListRow(
                title = "Rechnung verknüpfen",
                subtitle = linked?.let { "${it.title} · ${it.date.de()}" } ?: "Keine",
                onClick = { pickInvoice = true },
            ) { Icon(AppIcons.ChevronRight, null, tint = c.muted, modifier = Modifier.size(18.dp)) }
        }

        AppCard {
            Label("Sonstiges")
            MultiLineField(note, { note = it }, "Notiz")
            SwitchRow("Ausgebaut", "Bleibt zur Dokumentation in der Liste", removed) { removed = it }
        }

        error?.let { Text(it, color = c.bad, fontSize = 13.sp) }
        PillButton("Speichern", onClick = ::save, modifier = Modifier.fillMaxWidth(), icon = AppIcons.Check)
        PillButton("Abbrechen", onClick = onCancel, modifier = Modifier.fillMaxWidth(), primary = false)
    }

    if (pickInvoice) {
        FormDialog(
            title = "Rechnung verknüpfen",
            confirmText = "Schließen",
            onDismiss = { pickInvoice = false },
            onConfirm = { true },
        ) {
            ListRow(title = "Keine", onClick = { invoiceId = null; pickInvoice = false })
            data.invoices.forEach { inv ->
                CardDivider()
                ListRow(
                    title = inv.title,
                    subtitle = inv.date.de(),
                    trailingText = inv.amount?.let { euro(it) },
                    trailingColor = c.text,
                    onClick = { invoiceId = inv.id; pickInvoice = false },
                )
            }
        }
    }
}
