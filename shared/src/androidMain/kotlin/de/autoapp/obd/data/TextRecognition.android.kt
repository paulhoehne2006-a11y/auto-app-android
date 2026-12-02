package de.autoapp.obd.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import de.autoapp.obd.AndroidApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs

/** Android: Texterkennung von Google ML Kit (läuft auf dem Gerät, über die Play-Dienste). */
actual val canRecognizeText: Boolean = true

actual suspend fun recognizeText(files: List<PickedFile>): String = withContext(Dispatchers.Default) {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val out = mutableListOf<String>()
        for (f in files.take(8)) {
            val pages = if (f.extension.equals("pdf", ignoreCase = true)) renderPdf(f.bytes)
            else listOfNotNull(BitmapFactory.decodeByteArray(f.bytes, 0, f.bytes.size))
            for (bmp in pages) {
                out += recognize(recognizer, bmp)
                bmp.recycle()
            }
        }
        out.joinToString("\n")
    } finally {
        recognizer.close()
    }
}

private suspend fun recognize(recognizer: com.google.mlkit.vision.text.TextRecognizer, bmp: Bitmap): String {
    val text = withTimeoutOrNull(30_000) {
        suspendCancellableCoroutine<Text?> { cont ->
            recognizer.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }
    } ?: return ""
    return toRows(text)
}

private class Piece(val text: String, val x: Int, val midY: Int, val height: Int)

/** Stücke auf gleicher Höhe zu einer Zeile zusammenfügen (z. B. „Gesamt“ … „123,45 €“), wie auf dem iPhone. */
private fun toRows(text: Text): String {
    val pieces = text.textBlocks.flatMap { it.lines }.mapNotNull { l ->
        val b = l.boundingBox ?: return@mapNotNull null
        Piece(l.text, b.left, b.centerY(), b.height().coerceAtLeast(1))
    }
    val rows = mutableListOf<MutableList<Piece>>()
    for (p in pieces.sortedBy { it.midY }) {
        val row = rows.lastOrNull()
        if (row != null && abs(row.first().midY - p.midY) < minOf(row.first().height, p.height) * 0.5) row += p else rows += mutableListOf(p)
    }
    return rows.joinToString("\n") { r -> r.sortedBy { it.x }.joinToString("  ") { it.text } }
}

/** PDF-Seiten als Bild (höchstens 5 Seiten, lange Seite 2000 px). */
private fun renderPdf(bytes: ByteArray): List<Bitmap> {
    val dir = AndroidApp.contextOrNull?.cacheDir ?: return emptyList()
    val tmp = File.createTempFile("ocr", ".pdf", dir)
    return try {
        tmp.writeBytes(bytes)
        ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                (0 until minOf(pdf.pageCount, 5)).map { i ->
                    pdf.openPage(i).use { page ->
                        val f = 2000.0 / maxOf(page.width, page.height, 1)
                        val bmp = Bitmap.createBitmap((page.width * f).toInt().coerceAtLeast(1), (page.height * f).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }
    } catch (e: Exception) {
        emptyList()
    } finally {
        tmp.delete()
    }
}
