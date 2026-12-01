package de.autoapp.obd.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.PickSource
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.rememberDocumentPicker
import de.autoapp.obd.resources.Res
import de.autoapp.obd.resources.golf
import de.autoapp.obd.resources.logo
import org.jetbrains.compose.resources.painterResource

/*
 * Bild oben auf der Startseite: Logo (Standard), das Golf-Beispiel oder ein eigenes Autobild.
 * Für das eigene Bild gibt es einen KI-Prompt, damit es zum gezeichneten Stil des Golf-Bilds passt.
 */

/** Prompt für ChatGPT, Gemini & Co.: Foto vom eigenen Auto anhängen, Ergebnis in der App auswählen. */
const val HERO_IMAGE_PROMPT =
    "Erstelle aus dem angehängten Foto meines Autos eine detaillierte digitale Illustration im Stil eines " +
        "hochwertigen Auto-Renderings: Ansicht schräg von vorne links (3/4-Ansicht), das Auto steht auf einem " +
        "kleinen, ovalen Rasenstück, weiches Studiolicht, saubere Linien, realistische Proportionen und Felgen, " +
        "Originalfarbe und Details meines Autos beibehalten. Transparenter Hintergrund (PNG), Querformat etwa 2:1, " +
        "keine Schrift, kein lesbares Kennzeichen, keine Personen."

/** Das gewählte Bild, unten ausgerichtet (das Auto „steht“ auf dem Leuchten). */
@Composable
fun HeroPicture(data: AppData, store: AppStore, modifier: Modifier = Modifier) {
    val photo = data.heroPhoto
    when {
        data.heroImage == "own" && photo != null -> {
            val bitmap = rememberAttachmentBitmap(store.attachments, photo)
            if (bitmap != null) {
                Image(bitmap, "Mein Auto", modifier.fillMaxSize(), alignment = Alignment.BottomCenter, contentScale = ContentScale.Fit)
            }
        }
        data.heroImage == "golf" ->
            Image(painterResource(Res.drawable.golf), "Golf 7", modifier.fillMaxSize(), alignment = Alignment.BottomCenter, contentScale = ContentScale.Fit)
        else -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // Logo schwebt leicht über dem Drehteller und leuchtet
            val c = colors()
            val bob by breathing(-5f, 5f, 2600)
            val shape = RoundedCornerShape(34.dp)
            Image(
                painterResource(Res.drawable.logo), "Logo",
                Modifier.padding(bottom = 26.dp).size(128.dp)
                    .graphicsLayer { translationY = bob.dp.toPx() }
                    .glow(shape, c.glow, radius = 34.dp, alpha = { 0.75f }, offsetY = 10.dp)
                    .clip(shape)
                    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.04f))), shape),
            )
        }
    }
}

/** Karte in den Einstellungen: Bild oben wählen, eigenes Bild laden, KI-Prompt kopieren. */
@Composable
fun HeroImageSettings(data: AppData, store: AppStore) {
    val c = colors()
    val clipboard = LocalClipboardManager.current
    var message by remember { mutableStateOf<String?>(null) }
    val picker = rememberDocumentPicker(
        onPicked = { files -> files.firstOrNull { !it.isPdf }?.let { store.setHeroPhoto(it); message = null } },
        onError = { message = it },
    )
    val kinds = listOf("logo", "golf", "own")
    AppCard(spacing = 10.dp) {
        CardTitle("Bild oben")
        SegmentedControl(
            listOf("Logo", "Golf", "Eigenes"),
            kinds.indexOf(data.heroImage).coerceAtLeast(0),
            { i ->
                if (kinds[i] == "own" && data.heroPhoto == null) picker.launch(PickSource.PHOTOS)
                else store.setHeroImage(kinds[i])
            },
        )
        if (data.heroImage == "own" || data.heroPhoto != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                picker.sources.filter { it != PickSource.SCAN }.forEach { src ->
                    PillButton(
                        if (data.heroPhoto == null) "Aus ${src.label}" else "Neu aus ${src.label}",
                        onClick = { picker.launch(src) }, primary = false, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        CardDivider()
        Text("Eigenes Auto im gleichen Stil", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Prompt kopieren, in ChatGPT oder Gemini einfügen und ein Foto deines Autos anhängen. " +
                "Das Ergebnis speichern und oben unter „Eigenes“ auswählen. Das Golf-Bild zeigt, wie es aussehen soll.",
            color = c.muted, fontSize = 13.sp, lineHeight = 18.sp,
        )
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.cardHigh).padding(14.dp),
        ) {
            Text(HERO_IMAGE_PROMPT, color = c.subtle, fontSize = 12.sp, lineHeight = 17.sp)
        }
        PillButton(
            "KI-Prompt kopieren", icon = AppIcons.Copy,
            onClick = { clipboard.setText(AnnotatedString(HERO_IMAGE_PROMPT)); message = "Prompt kopiert" },
            modifier = Modifier.fillMaxWidth(),
        )
        message?.let { Text(it, color = if (it == "Prompt kopiert") c.ok else c.warn, fontSize = 12.sp) }
    }
}
