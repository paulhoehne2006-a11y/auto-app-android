package de.autoapp.obd

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import de.autoapp.obd.data.PickedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

private const val MAX_SIDE = 2200

/**
 * Android: Fotoauswahl des Systems und Dateiauswahl (PDF/Bilder).
 * Kamera-Scan fehlt noch (bräuchte einen FileProvider bzw. den ML-Kit-Dokumentenscanner).
 */
@Composable
actual fun rememberDocumentPicker(onPicked: (List<PickedFile>) -> Unit, onError: (String) -> Unit): DocumentPicker {
    val context = LocalContext.current.applicationContext
    val picked by rememberUpdatedState(onPicked)
    val error by rememberUpdatedState(onError)
    val scope = rememberCoroutineScope()
    val handle: (List<Uri>) -> Unit = { uris ->
        scope.launch {
            val files = withContext(Dispatchers.IO) { uris.mapNotNull { readUri(context, it) } }
            if (files.size < uris.size) error("${uris.size - files.size} Datei(en) ließen sich nicht lesen (erlaubt sind PDF und Bilder).")
            picked(files)
        }
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { handle(it) }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { handle(it) }
    return remember(photos, documents) {
        object : DocumentPicker {
            override val sources = listOf(PickSource.PHOTOS, PickSource.FILES)

            override fun launch(source: PickSource) {
                try {
                    when (source) {
                        PickSource.FILES -> documents.launch(arrayOf("application/pdf", "image/*"))
                        else -> photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                } catch (e: ActivityNotFoundException) {
                    error("Keine App zum Auswählen gefunden.")
                }
            }
        }
    }
}

private fun readUri(context: Context, uri: Uri): PickedFile? = runCatching {
    val cr = context.contentResolver
    val type = cr.getType(uri).orEmpty()
    val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }.orEmpty()
    if (type == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)) {
        val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return null
        return PickedFile(bytes, "pdf", name)
    }
    val bitmap = decodeScaled(context, uri) ?: return null
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
    PickedFile(out.toByteArray(), "jpg", name)
}.getOrNull()

/** Lädt das Bild verkleinert (längste Seite höchstens 2200 px), ab Android 9 richtig gedreht. */
private fun decodeScaled(context: Context, uri: Uri): Bitmap? {
    val cr = context.contentResolver
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, uri)) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val f = minOf(1.0, MAX_SIDE.toDouble() / max(w, h))
            if (f < 1.0) decoder.setTargetSize((w * f).toInt().coerceAtLeast(1), (h * f).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
}

/** Öffnen mit anderen Apps bräuchte auf Android einen FileProvider – Bilder zeigt die App selbst an. */
actual fun openWithSystem(path: String): Boolean = false
