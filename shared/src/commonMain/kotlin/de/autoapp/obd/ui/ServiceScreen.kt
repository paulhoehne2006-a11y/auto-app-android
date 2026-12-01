package de.autoapp.obd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.ConnState
import de.autoapp.obd.ObdUiState
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.Reminder
import de.autoapp.obd.data.ServiceEntry
import de.autoapp.obd.data.de
import de.autoapp.obd.data.parseGermanDate
import de.autoapp.obd.data.parseGermanNumber
import de.autoapp.obd.data.today
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus

/** Kurze deutsche Bedeutungen häufiger Fehlercodes (nur Anzeige, nie löschen). */
private val DtcInfo = mapOf(
    "P0401" to "Abgasrückführung: Durchfluss zu gering",
    "P0402" to "Abgasrückführung: Durchfluss zu hoch",
    "P0299" to "Ladedruck zu gering",
    "P0101" to "Luftmassenmesser: Bereich/Leistung",
    "P2002" to "Partikelfilter: Wirkungsgrad zu gering",
    "P2463" to "Partikelfilter: Rußansammlung",
    "P0380" to "Glühkerzen-Schaltkreis",
    "P0670" to "Glühkerzen-Steuergerät",
    "U0100" to "Keine Kommunikation mit Motorsteuergerät",
)

private fun daysText(days: Int): String = when {
    days < -1 -> "überfällig seit ${-days} Tagen"
    days == -1 -> "überfällig seit 1 Tag"
    days == 0 -> "heute"
    days == 1 -> "morgen"
    else -> "in $days Tagen"
}

@Composable
fun ServiceScreen(data: AppData, store: AppStore, obd: ObdUiState, onReadDtcs: () -> Unit, onOpenAdapter: () -> Unit) {
    val c = colors()
    var showAddReminder by remember { mutableStateOf(false) }
    var showAddService by remember { mutableStateOf(false) }
    var deleteReminder by remember { mutableStateOf<Reminder?>(null) }
    var deleteService by remember { mutableStateOf<ServiceEntry?>(null) }

    val now = today()
    val reminders = data.reminders.sortedBy { it.due }
    val services = data.services.sortedByDescending { it.date }
    val since = now.minus(12, DateTimeUnit.MONTH)
    val cost12 = services.filter { it.date >= since }.sumOf { it.cost ?: 0.0 }

    ScreenColumn {
        ScreenHeader("Service", subtitle = "Auto und Serviceheft" + if (data.isSample) " · Beispielwerte" else "")

        // 1) Vom Auto gemeldet
        AppCard {
            CardTitle("Vom Auto gemeldet")
            if (obd.conn != ConnState.CONNECTED) {
                Text("Kein Adapter verbunden", color = c.muted, fontSize = 14.sp)
                PillButton("Adapter verbinden", onClick = onOpenAdapter, icon = AppIcons.Bluetooth)
            } else {
                PillButton("Fehlercodes lesen", onClick = onReadDtcs)
                obd.milOn?.let { mil ->
                    StatusChip(
                        if (mil) "Motorkontrollleuchte an" else "Motorkontrollleuchte aus",
                        dot = if (mil) c.warn else c.ok,
                    )
                }
                val codes = obd.dtcs
                when {
                    codes == null -> Text("Noch nicht gelesen", color = c.muted, fontSize = 14.sp)
                    codes.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Check, null, tint = c.ok, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Keine gespeicherten Fehlercodes", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    else -> codes.forEachIndexed { i, code ->
                        if (i > 0) CardDivider()
                        val info = de.autoapp.obd.DtcText.describe(code, obd.milOn)
                        ListRow(
                            title = code,
                            subtitle = (DtcInfo[code.uppercase()] ?: info.text) + " · " + info.urgency.label,
                            trailing = {
                                Icon(AppIcons.Warning, null, modifier = Modifier.size(22.dp),
                                    tint = if (info.urgency == de.autoapp.obd.DtcText.Urgency.LOW) c.muted else c.warn)
                            },
                        )
                    }
                }
            }
            Text("Fehlercodes werden nur gelesen, nie gelöscht.", color = c.muted, fontSize = 12.sp, lineHeight = 16.sp)
            Text(
                "Service-Intervall liefert dein Golf (2013) nicht zuverlässig – trag ihn unten selbst ein.",
                color = c.muted, fontSize = 12.sp, lineHeight = 16.sp,
            )
        }

        // 2) Erinnerungen
        AppCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CardTitle("Erinnerungen", Modifier.weight(1f))
                PillButton("Neu", onClick = { showAddReminder = true }, primary = false, icon = AppIcons.Plus)
            }
            if (reminders.isEmpty()) {
                Text("Keine Erinnerungen – z. B. HU, Reifenwechsel, Versicherung.", color = c.muted, fontSize = 14.sp)
            } else {
                reminders.forEachIndexed { i, r ->
                    if (i > 0) CardDivider()
                    val days = now.daysUntil(r.due)
                    ListRow(
                        title = r.title,
                        subtitle = listOfNotNull(r.due.de(), r.note.ifBlank { null }).joinToString(" · "),
                        trailingText = daysText(days),
                        trailingColor = if (days <= 30) c.warn else c.accent,
                        trailing = { DeleteButton("Erinnerung löschen") { deleteReminder = r } },
                    )
                }
            }
        }

        // 3) Serviceheft
        AppCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CardTitle("Serviceheft", Modifier.weight(1f))
                PillButton("Neu", onClick = { showAddService = true }, primary = false, icon = AppIcons.Plus)
            }
            if (services.isEmpty()) {
                Text("Noch keine Einträge – z. B. Ölwechsel, Luftfilter, Bremsen.", color = c.muted, fontSize = 14.sp)
            } else {
                services.forEachIndexed { i, s ->
                    if (i > 0) CardDivider()
                    ListRow(
                        title = s.title,
                        subtitle = listOfNotNull(s.date.de(), s.odometerKm?.let { "${it.de()} km" }, s.note.ifBlank { null })
                            .joinToString(" · "),
                        trailingText = s.cost?.let { "${it.de(2)} €" },
                        trailing = { DeleteButton("Eintrag löschen") { deleteService = s } },
                    )
                }
            }
        }

        // 4) Kosten
        AppCard {
            CardTitle("Service letzte 12 Monate")
            BigValue("${cost12.de(0)} €", null)
        }

        if (data.isSample) SampleHint()
    }

    if (showAddReminder) {
        AddReminderDialog(
            onDismiss = { showAddReminder = false },
            onSave = { title, due, note -> store.addReminder(title, due, note) },
        )
    }
    if (showAddService) {
        AddServiceDialog(
            defaultKm = data.odometerKm,
            onDismiss = { showAddService = false },
            onSave = { title, date, km, cost, note -> store.addService(title, date, km, cost, note) },
        )
    }
    deleteReminder?.let { r ->
        FormDialog(
            title = "Erinnerung löschen?",
            confirmText = "Löschen",
            onDismiss = { deleteReminder = null },
            onConfirm = { store.removeReminder(r.id); true },
        ) { Text("„${r.title}“ wird entfernt.", color = c.text, fontSize = 14.sp) }
    }
    deleteService?.let { s ->
        FormDialog(
            title = "Eintrag löschen?",
            confirmText = "Löschen",
            onDismiss = { deleteService = null },
            onConfirm = { store.removeService(s.id); true },
        ) { Text("„${s.title}“ wird aus dem Serviceheft entfernt.", color = c.text, fontSize = 14.sp) }
    }
}

/** Papierkorb-Knopf mit 44-dp-Touchfläche. */
@Composable
private fun DeleteButton(description: String, onClick: () -> Unit) {
    val c = colors()
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.Trash, description, tint = c.muted, modifier = Modifier.size(20.dp))
    }
}

/** Kleine Schnellauswahl-Chips (füllen das Titelfeld). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickPicks(options: List<String>, onPick: (String) -> Unit) {
    val c = colors()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val shape = RoundedCornerShape(50)
            val press = rememberPress(0.92f)
            Box(
                Modifier.defaultMinSize(minHeight = 40.dp)
                    .then(press.scaleModifier)
                    .clip(shape)
                    .background(c.cardHigh)
                    .border(0.75.dp, c.border, shape)
                    .then(press.clickModifier(onClick = { onPick(o) }))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(o, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AddReminderDialog(onDismiss: () -> Unit, onSave: (String, kotlinx.datetime.LocalDate, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    FormDialog(
        title = "Neue Erinnerung",
        onDismiss = onDismiss,
        error = error,
        onConfirm = {
            val date = parseGermanDate(due)
            when {
                title.isBlank() -> { error = "Bitte einen Titel eingeben."; false }
                date == null -> { error = "Bitte ein Datum wie 31.12.2026 eingeben."; false }
                else -> { onSave(title.trim(), date, note.trim()); true }
            }
        },
    ) {
        QuickPicks(listOf("HU/AU", "Reifenwechsel", "Versicherung", "Ölwechsel")) { title = it }
        AppTextField(title, { title = it }, "Titel")
        DateField(due, { due = it }, "Fällig am")
        AppTextField(note, { note = it }, "Notiz (optional)")
    }
}

@Composable
private fun AddServiceDialog(
    defaultKm: Int?,
    onDismiss: () -> Unit,
    onSave: (String, kotlinx.datetime.LocalDate, Int?, Double?, String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today().de()) }
    var km by remember { mutableStateOf(defaultKm?.toString() ?: "") }
    var cost by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    FormDialog(
        title = "Neuer Serviceeintrag",
        onDismiss = onDismiss,
        error = error,
        onConfirm = {
            val d = parseGermanDate(date)
            val kmVal = km.filter { it.isDigit() }.toIntOrNull()
            val costVal = parseGermanNumber(cost)
            when {
                title.isBlank() -> { error = "Bitte angeben, was gemacht wurde."; false }
                d == null -> { error = "Bitte ein Datum wie 31.12.2026 eingeben."; false }
                km.isNotBlank() && kmVal == null -> { error = "Kilometerstand ist keine gültige Zahl."; false }
                cost.isNotBlank() && (costVal == null || costVal < 0) -> { error = "Kosten sind keine gültige Zahl."; false }
                else -> { onSave(title.trim(), d, kmVal, if (cost.isBlank()) null else costVal, note.trim()); true }
            }
        },
    ) {
        QuickPicks(listOf("Ölwechsel", "Luftfilter", "Pollenfilter", "Bremsen", "Inspektion", "Zahnriemen")) { title = it }
        AppTextField(title, { title = it }, "Was wurde gemacht")
        DateField(date, { date = it }, "Datum")
        AppTextField(km, { km = it }, "Kilometerstand (optional)", keyboardType = KeyboardType.Number)
        AppTextField(cost, { cost = it }, "Kosten in € (optional)", keyboardType = KeyboardType.Decimal)
        AppTextField(note, { note = it }, "Notiz (optional)")
    }
}
