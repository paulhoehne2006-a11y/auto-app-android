package de.autoapp.obd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.sync.SyncManager
import kotlinx.coroutines.launch

/** Karte „Konto & Abgleich“ in den Einstellungen. */
@Composable
fun AccountCard(sync: SyncManager) {
    val c = colors()
    val s by sync.state.collectAsState()
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    AppCard(spacing = 10.dp) {
        CardTitle("Konto & Abgleich")
        when {
            !s.configured -> Text(
                "Noch nicht eingerichtet. Mit einem Konto haben iPhone, Android und Windows denselben Stand – " +
                    "Anleitung in der README (Abschnitt „Konto & Sync“).",
                color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
            )

            s.email == null && s.resetSentTo != null -> {
                // Passwort vergessen, Schritt 2
                Text(
                    "Wir haben einen Code an ${s.resetSentTo} geschickt. Gib ihn hier ein und wähle ein neues Passwort.",
                    color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                )
                AppTextField(code, { code = it.filter(Char::isDigit).take(10) }, "Code aus der E-Mail", keyboardType = KeyboardType.Number)
                AppTextField(password, { password = it }, "Neues Passwort (mind. 6 Zeichen)", password = true)
                if (s.busy) LoadingRow("Bitte warten …")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        "Passwort setzen",
                        onClick = { scope.launch { sync.resetPassword(code, password); password = ""; code = "" } },
                        enabled = !s.busy && code.length >= 6 && password.length >= 6, modifier = Modifier.weight(1f),
                    )
                    PillButton("Abbrechen", onClick = { sync.cancelPasswordReset(); code = "" }, primary = false, enabled = !s.busy)
                }
                LinkText("Code nochmal schicken", enabled = !s.busy) { scope.launch { sync.sendPasswordReset(s.resetSentTo!!) } }
            }

            s.email == null -> {
                Text(
                    "Melde dich an, damit alle Geräte denselben Stand haben – inklusive Rechnungen und ABEs.",
                    color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
                )
                AppTextField(email, { email = it.trim() }, "E-Mail", keyboardType = KeyboardType.Email)
                AppTextField(password, { password = it }, "Passwort (mind. 6 Zeichen)", password = true)
                val ready = !s.busy && "@" in email && password.length >= 6
                if (s.busy) LoadingRow("Bitte warten …")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        if (s.busy) "Bitte warten …" else "Anmelden",
                        onClick = { scope.launch { sync.signIn(email, password); password = "" } },
                        enabled = ready, modifier = Modifier.weight(1f),
                    )
                    PillButton(
                        "Konto erstellen",
                        onClick = { scope.launch { sync.signUp(email, password) } },
                        enabled = ready, primary = false, modifier = Modifier.weight(1f),
                    )
                }
                LinkText("Passwort vergessen?", enabled = !s.busy && "@" in email) {
                    scope.launch { sync.sendPasswordReset(email) }
                }
                if ("@" !in email) Text("Für „Passwort vergessen“ zuerst die E-Mail eingeben.", color = c.muted, fontSize = 12.sp)
            }

            else -> {
                ListRow(
                    if (s.name.isNotEmpty()) "Angemeldet als ${s.name}" else "Angemeldet", s.email,
                    trailingText = when {
                        s.busy -> "gleicht ab …"
                        s.lastSync != null -> "${s.lastSync!!.hour.toString().padStart(2, '0')}:${s.lastSync!!.minute.toString().padStart(2, '0')} Uhr"
                        else -> null
                    },
                    trailingColor = if (s.error == null) c.ok else c.warn,
                )
                if (s.busy) LoadingRow("Daten werden abgeglichen …")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        "Jetzt abgleichen", onClick = { scope.launch { sync.syncNow() } },
                        enabled = !s.busy, icon = AppIcons.Refresh, modifier = Modifier.weight(1f),
                    )
                    PillButton("Abmelden", onClick = { sync.signOut() }, primary = false, enabled = !s.busy)
                }
                Text(
                    "Gleicht beim Start und nach jeder Änderung automatisch ab. Beim Abmelden bleiben die Daten auf diesem Gerät.",
                    color = c.muted, fontSize = 12.sp, lineHeight = 17.sp,
                )
                CardDivider()
                AccountSettings(sync, s.name, s.busy)
            }
        }
        s.info?.let { Text(it, color = c.accent, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold) }
        s.error?.let { Text(it, color = c.bad, fontSize = 13.sp, lineHeight = 18.sp) }
    }
}

/** Benutzername, Passwort ändern, Konto löschen. */
@Composable
private fun AccountSettings(sync: SyncManager, currentName: String, busy: Boolean) {
    val c = colors()
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<String?>(null) }
    var name by remember(currentName) { mutableStateOf(currentName) }
    var newPassword by remember { mutableStateOf("") }
    var confirmText by remember { mutableStateOf("") }

    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LinkText("Name ändern", enabled = !busy) { open = if (open == "name") null else "name" }
        LinkText("Passwort ändern", enabled = !busy) { open = if (open == "pw") null else "pw" }
        LinkText("Konto löschen", enabled = !busy, color = c.bad) { open = if (open == "del") null else "del" }
    }
    when (open) {
        "name" -> {
            AppTextField(name, { name = it.take(40) }, "Benutzername")
            PillButton("Name speichern", onClick = {
                scope.launch { if (sync.setName(name)) open = null }
            }, enabled = !busy && name.trim() != currentName, modifier = Modifier.fillMaxWidth())
        }
        "pw" -> {
            AppTextField(newPassword, { newPassword = it }, "Neues Passwort (mind. 6 Zeichen)", password = true)
            PillButton("Passwort ändern", onClick = {
                scope.launch { if (sync.changePassword(newPassword)) { newPassword = ""; open = null } }
            }, enabled = !busy && newPassword.length >= 6, modifier = Modifier.fillMaxWidth())
        }
        "del" -> {
            Text(
                "Löscht dein Konto und alles, was auf dem Server liegt (Stand, Rechnungen, ABEs, Fotos) – endgültig, " +
                    "auch für deine anderen Geräte. Die Daten auf diesem Gerät bleiben erhalten.",
                color = c.bad, fontSize = 13.sp, lineHeight = 18.sp,
            )
            AppTextField(confirmText, { confirmText = it }, "Zum Bestätigen LÖSCHEN eingeben")
            PillButton("Konto endgültig löschen", onClick = {
                scope.launch { if (sync.deleteAccount()) { confirmText = ""; open = null } }
            }, enabled = !busy && confirmText.trim().uppercase() == "LÖSCHEN", modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Kleiner Textknopf. */
@Composable
private fun LinkText(text: String, enabled: Boolean = true, color: androidx.compose.ui.graphics.Color = colors().accent, onClick: () -> Unit) {
    Text(
        text, color = if (enabled) color else colors().muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
    )
}
