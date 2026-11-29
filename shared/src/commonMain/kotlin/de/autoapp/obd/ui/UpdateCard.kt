package de.autoapp.obd.ui

import de.autoapp.obd.update.appSignatureExpiresAt
import de.autoapp.obd.update.hoursUntil
import de.autoapp.obd.data.de
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.resources.Res
import de.autoapp.obd.resources.logo
import de.autoapp.obd.update.AppInfo
import de.autoapp.obd.update.PlatformKind
import de.autoapp.obd.update.UpdateChecker
import de.autoapp.obd.update.UpdateResult
import de.autoapp.obd.update.platformKind
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/** Karte „App“ in den Einstellungen: Logo, Version und Knopf „Nach Updates suchen“. */
@Composable
fun UpdateCard() {
    val c = colors()
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateResult?>(null) }

    AppCard(spacing = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(
                painterResource(Res.drawable.logo), contentDescription = "Logo",
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(11.dp)),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(AppInfo.NAME, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text("Version ${AppInfo.VERSION} · ${platformKind.label}", color = c.muted, fontSize = 12.sp)
                appSignatureExpiresAt()?.let { exp ->
                    Text("Installation gültig bis ${exp.toLocalDateTime(TimeZone.currentSystemDefault()).let { "${it.date.de()} ${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}" }}",
                        color = if (hoursUntil(exp) < 72) c.warn else c.muted, fontSize = 12.sp)
                }
            }
        }

        PillButton(
            if (checking) "Suche nach Updates …" else "Nach Updates suchen",
            onClick = {
                checking = true
                scope.launch {
                    result = UpdateChecker.check()
                    checking = false
                }
            },
            enabled = !checking,
            primary = false,
            icon = AppIcons.Refresh,
            modifier = Modifier.fillMaxWidth(),
        )

        when (val r = result) {
            null -> {}
            is UpdateResult.UpToDate ->
                Text("Du hast die neueste Version (${r.latest}).", color = c.ok, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            UpdateResult.NoRelease ->
                Text("Auf GitHub ist noch keine Version veröffentlicht.", color = c.muted, fontSize = 13.sp)
            is UpdateResult.Failed ->
                Text(r.message, color = c.bad, fontSize = 13.sp, lineHeight = 18.sp)
            is UpdateResult.Available -> {
                CardDivider()
                Text("Version ${r.version} ist da", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                if (r.notes.isNotBlank()) {
                    Text(r.notes, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
                }
                if (platformKind == PlatformKind.IOS) {
                    Text(
                        "Auf dem iPhone installierst du die neue Version über Xcode (oder TestFlight). " +
                            "Die Seite zeigt, was sich geändert hat.",
                        color = c.muted, fontSize = 12.sp, lineHeight = 17.sp,
                    )
                }
                PillButton(
                    if (r.assetName != null) "Herunterladen" else "Auf GitHub ansehen",
                    onClick = { uri.openUri(r.downloadUrl) },
                    icon = if (r.assetName != null) AppIcons.Download else AppIcons.External,
                    modifier = Modifier.fillMaxWidth(),
                )
                r.assetName?.let { Text(it, color = c.muted, fontSize = 11.sp) }
            }
        }
    }
}
