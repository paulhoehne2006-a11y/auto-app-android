package de.autoapp.obd.ui

import androidx.compose.foundation.layout.Arrangement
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

    AppCard(spacing = 10.dp) {
        Label("Konto & Abgleich")
        when {
            !s.configured -> Text(
                "Noch nicht eingerichtet. Mit einem Konto haben iPhone, Android und Windows denselben Stand – " +
                    "Anleitung in der README (Abschnitt „Konto & Sync“).",
                color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
            )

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
            }

            else -> {
                ListRow(
                    "Angemeldet", s.email,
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
            }
        }
        s.info?.let { Text(it, color = c.accent, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold) }
        s.error?.let { Text(it, color = c.bad, fontSize = 13.sp, lineHeight = 18.sp) }
    }
}
