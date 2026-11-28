package de.autoapp.obd.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.autoapp.obd.DocumentPicker
import de.autoapp.obd.PickSource
import de.autoapp.obd.data.Attachment
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.PickedFile
import de.autoapp.obd.data.de
import de.autoapp.obd.openWithSystem

/* Gemeinsame Bausteine für Rechnungen und Anbauteile (Seitenleiste, Bildbetrachter, Felder). */

internal fun euro(value: Double): String = "${value.de(2)} €"

internal fun PickSource.icon(): ImageVector = when (this) {
    PickSource.SCAN -> AppIcons.Scan
    PickSource.PHOTOS -> AppIcons.Image
    PickSource.FILES -> AppIcons.File
}

/** Öffnet eine gespeicherte Datei in der Systemvorschau. false = geht nicht. */
internal fun openAttachment(store: AppStore, attachment: Attachment): Boolean {
    val path = store.attachments.pathOf(attachment) ?: return false
    return openWithSystem(path)
}

internal const val NoPreview = "Vorschau geht auf diesem Gerät nicht"

@Composable
private fun fieldColors() = colors().let { c ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = c.text, unfocusedTextColor = c.text,
        focusedBorderColor = c.accent, unfocusedBorderColor = c.border,
        focusedLabelColor = c.accent, unfocusedLabelColor = c.muted,
        cursorColor = c.accent,
        focusedContainerColor = c.bg, unfocusedContainerColor = c.bg,
    )
}

/** Mehrzeiliges Eingabefeld (Notiz, Auflagen). */
@Composable
fun MultiLineField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        minLines = 3,
        maxLines = 8,
        shape = RoundedCornerShape(14.dp),
        colors = fieldColors(),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Datumsfeld im Format TT.MM.JJJJ. */
@Composable
fun DateField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    AppTextField(value, onValueChange, label, modifier, keyboardType = KeyboardType.Number, placeholder = "TT.MM.JJJJ")
}

/** Suchfeld mit Lupe. */
@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val c = colors()
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = c.muted) },
        leadingIcon = { Icon(AppIcons.Search, null, tint = c.muted, modifier = Modifier.size(20.dp)) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { onValueChange("") },
                    contentAlignment = Alignment.Center,
                ) { Icon(AppIcons.Close, "Suche leeren", tint = c.muted, modifier = Modifier.size(18.dp)) }
            }
        } else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        shape = RoundedCornerShape(22.dp),
        colors = fieldColors(),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Auswahl-Chip (Filter, Kategorie). */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = colors()
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.defaultMinSize(minHeight = 44.dp)
            .clip(shape)
            .background(if (selected) c.accent else Color.Transparent)
            .border(1.dp, if (selected) c.accent else c.track, shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = if (selected) c.onAccent else c.text, fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
    }
}

/** Mehrere Chips umbrechend, genau einer gewählt. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> Chip(label(o), o == selected, { onSelect(o) }) }
    }
}

/** Ein Knopf je verfügbarer Quelle (Scannen, Fotos, Dateien). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PickerButtons(picker: DocumentPicker, primary: Boolean = false, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        picker.sources.forEach { s -> PillButton(s.label, onClick = { picker.launch(s) }, primary = primary, icon = s.icon()) }
    }
}

/** Zeile „Label    Wert“ für Detailseiten. */
@Composable
fun InfoRow(label: String, value: String) {
    val c = colors()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(112.dp))
        Text(value, color = c.text, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
    }
}

/** Karte mit Überschrift und nur den ausgefüllten Zeilen. Ohne Zeilen wird nichts gezeigt. */
@Composable
fun InfoCard(title: String, rows: List<Pair<String, String?>>) {
    val filled = rows.mapNotNull { (l, v) -> v?.takeIf { it.isNotBlank() }?.let { l to it } }
    if (filled.isEmpty()) return
    AppCard(spacing = 10.dp) {
        Label(title)
        filled.forEach { (l, v) -> InfoRow(l, v) }
    }
}

/** Kleine runde Vorschau der ersten Seite (Bild, sonst Symbol). */
@Composable
fun DocThumb(store: AppStore, file: Attachment?, icon: ImageVector, size: Dp = 44.dp) {
    val c = colors()
    val bmp = if (file != null) rememberAttachmentBitmap(store.attachments, file) else null
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(c.track), contentAlignment = Alignment.Center) {
        if (bmp != null) {
            Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(if (file?.isPdf == true) AppIcons.File else icon, null, tint = c.muted, modifier = Modifier.size(22.dp))
        }
    }
}

/** Zeile für ein PDF: Name und „Öffnen“. */
@Composable
private fun PdfTile(store: AppStore, file: Attachment) {
    val c = colors()
    var failed by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.track).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(AppIcons.File, null, tint = c.text, modifier = Modifier.size(24.dp))
            Text(
                file.name.ifBlank { "PDF-Dokument" }, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, modifier = Modifier.weight(1f),
            )
            PillButton("Öffnen", onClick = { failed = !openAttachment(store, file) }, primary = false, icon = AppIcons.External)
        }
        if (failed) Text(NoPreview, color = c.bad, fontSize = 12.sp)
    }
}

/** Alle Seiten in voller Breite untereinander. Tippen auf ein Bild ruft [onOpen] mit dem Index auf. */
@Composable
fun DocPages(store: AppStore, files: List<Attachment>, onOpen: (Int) -> Unit) {
    val c = colors()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        files.forEachIndexed { i, f ->
            if (f.isPdf) {
                PdfTile(store, f)
            } else {
                val bmp = rememberAttachmentBitmap(store.attachments, f)
                val shape = RoundedCornerShape(14.dp)
                if (bmp != null) {
                    Image(
                        bmp, "Seite ${i + 1} von ${files.size}",
                        Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
                            .clip(shape).border(1.dp, c.border, shape)
                            .clickable(role = Role.Button) { onOpen(i) },
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Box(Modifier.fillMaxWidth().height(160.dp).clip(shape).background(c.track), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Image, null, tint = c.muted, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

/** Seitenleiste im Formular: vorhandene und neue Seiten, jede mit × zum Entfernen. */
@Composable
fun PageStrip(
    store: AppStore,
    existing: List<Attachment>,
    picked: List<PickedFile>,
    onRemoveExisting: (Attachment) -> Unit,
    onRemovePicked: (PickedFile) -> Unit,
) {
    val c = colors()
    if (existing.isEmpty() && picked.isEmpty()) {
        Text("Noch keine Seiten.", color = c.muted, fontSize = 14.sp)
        return
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        existing.forEachIndexed { i, a ->
            StripTile(i + 1, "Seite ${i + 1} entfernen", { onRemoveExisting(a) }) {
                val bmp = if (a.isPdf) null else rememberAttachmentBitmap(store.attachments, a)
                TileContent(bmp, a.isPdf, a.name)
            }
        }
        picked.forEachIndexed { i, p ->
            StripTile(existing.size + i + 1, "Neue Seite ${i + 1} entfernen", { onRemovePicked(p) }) {
                val bmp = if (p.isPdf) null else rememberPickedBitmap(p)
                TileContent(bmp, p.isPdf, p.name)
            }
        }
    }
}

@Composable
private fun TileContent(bmp: ImageBitmap?, isPdf: Boolean, name: String) {
    val c = colors()
    if (bmp != null) {
        Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    } else {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(if (isPdf) AppIcons.File else AppIcons.Image, null, tint = c.muted, modifier = Modifier.size(24.dp))
            if (isPdf && name.isNotBlank()) {
                Text(name, color = c.muted, fontSize = 10.sp, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun StripTile(number: Int, removeDescription: String, onRemove: () -> Unit, content: @Composable () -> Unit) {
    val c = colors()
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.size(width = 92.dp, height = 120.dp)) {
        Box(
            Modifier.fillMaxSize().padding(top = 6.dp, end = 6.dp).clip(shape).background(c.track).border(1.dp, c.border, shape),
            contentAlignment = Alignment.Center,
        ) { content() }
        Box(
            Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 6.dp)
                .clip(RoundedCornerShape(8.dp)).background(c.card).padding(horizontal = 6.dp, vertical = 2.dp),
        ) { Text("$number", color = c.text, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        Box(
            Modifier.align(Alignment.TopEnd).size(44.dp).clickable(role = Role.Button, onClick = onRemove),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(c.card).border(1.dp, c.track, CircleShape), contentAlignment = Alignment.Center) {
                Icon(AppIcons.Close, removeDescription, tint = c.text, modifier = Modifier.size(14.dp))
            }
        }
    }
}

/** Eine Seite im Vollbild-Betrachter. */
class ViewerPage(val file: Attachment, val caption: String = "")

/** Vollbild-Betrachter: wischen, mit zwei Fingern zoomen, doppelt tippen setzt zurück. */
@Composable
fun DocViewer(store: AppStore, pages: List<ViewerPage>, startIndex: Int = 0, onClose: () -> Unit) {
    if (pages.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val white = Color.White
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, pages.lastIndex)) { pages.size }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                val page = pages[i]
                if (page.file.isPdf) {
                    ViewerPdf(store, page.file)
                } else {
                    val bmp = rememberAttachmentBitmap(store.attachments, page.file)
                    if (bmp != null) ZoomableImage(bmp) else Box(Modifier.fillMaxSize())
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val caption = pages[pager.currentPage].caption
                if (caption.isNotBlank()) {
                    Text(caption, color = white, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
                Text("${pager.currentPage + 1} / ${pages.size}", color = white.copy(alpha = 0.7f), fontSize = 13.sp)
            }
            Box(
                Modifier.align(Alignment.TopEnd).padding(16.dp).size(44.dp).clip(CircleShape)
                    .background(white.copy(alpha = 0.2f)).clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(AppIcons.Close, "Schließen", tint = white, modifier = Modifier.size(22.dp)) }
        }
    }
}

@Composable
private fun ViewerPdf(store: AppStore, file: Attachment) {
    var failed by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Icon(AppIcons.File, null, tint = Color.White, modifier = Modifier.size(48.dp))
        Text(file.name.ifBlank { "PDF-Dokument" }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        PillButton("Öffnen", onClick = { failed = !openAttachment(store, file) }, icon = AppIcons.External)
        if (failed) Text(NoPreview, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun ZoomableImage(bitmap: ImageBitmap) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(o: Offset, s: Float): Offset {
        val mx = size.width * (s - 1f) / 2f
        val my = size.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        // Mit einem Finger und ohne Zoom darf der Pager wischen.
                        if (fingers >= 2 || scale > 1f) {
                            val newScale = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                            val newOffset = if (newScale <= 1f) Offset.Zero else clamp(offset + event.calculatePan(), newScale)
                            scale = newScale
                            offset = newOffset
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        Image(
            bitmap, null,
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale; scaleY = scale
                translationX = offset.x; translationY = offset.y
            },
            contentScale = ContentScale.Fit,
        )
    }
}
