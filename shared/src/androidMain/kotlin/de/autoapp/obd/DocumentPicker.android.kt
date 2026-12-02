package de.autoapp.obd

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import de.autoapp.obd.data.PickedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

private const val MAX_SIDE = 2200

/**
 * Android: Dokumentenscanner (Google ML Kit: Kanten erkennen, gerade rücken, mehrere Seiten),
 * Fotoauswahl des Systems und Dateiauswahl (PDF/Bilder).
 */
@Composable
actual fun rememberDocumentPicker(onPicked: (List<PickedFile>) -> Unit, onError: (String) -> Unit): DocumentPicker {
    val activity = LocalContext.current.findActivity()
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
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val pages = if (r.resultCode == Activity.RESULT_OK) {
            GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages?.map { it.imageUri }.orEmpty()
        } else emptyList()
        handle(pages)
    }
    return remember(photos, documents, scanner, activity) {
        object : DocumentPicker {
            override val sources = buildList {
                if (activity != null) add(PickSource.SCAN)
                add(PickSource.PHOTOS)
                add(PickSource.FILES)
            }

            override fun launch(source: PickSource) {
                try {
                    when (source) {
                        PickSource.SCAN -> {
                            val a = activity ?: return error("Scannen geht hier nicht.")
                            val options = GmsDocumentScannerOptions.Builder()
                                .setGalleryImportAllowed(true)
                                .setPageLimit(20)
                                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                                .build()
                            GmsDocumentScanning.getClient(options).getStartScanIntent(a)
                                .addOnSuccessListener { sender -> scanner.launch(IntentSenderRequest.Builder(sender).build()) }
                                .addOnFailureListener {
                                    error("Scanner nicht verfügbar – Google-Play-Dienste fehlen oder müssen aktualisiert werden. „Fotos“ geht trotzdem.")
                                }
                        }
                        PickSource.FILES -> documents.launch(arrayOf("application/pdf", "image/*"))
                        PickSource.PHOTOS -> photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Öffnet die Datei in einer passenden App (PDF-Betrachter, Galerie) – zum Zoomen, Teilen, Drucken. */
actual fun openWithSystem(path: String): Boolean {
    val ctx = AndroidApp.contextOrNull ?: return false
    return try {
        val file = File(path)
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.dateien", file)
        val type = when (file.extension.lowercase()) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "csv" -> "text/csv"
            else -> "*/*"
        }
        // Tabellen (Fahrtenbuch) teilen – dafür gibt es fast nie eine Anzeige-App; alles andere öffnen
        val view = if (type == "text/csv") {
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                file.name,
            )
        } else {
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val activity = AndroidApp.activity
        if (activity != null) activity.startActivity(view)
        else ctx.startActivity(view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: Exception) {
        trace("Öffnen fehlgeschlagen: ${e.message}")
        false
    }
}
