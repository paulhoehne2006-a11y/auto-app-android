@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.autoapp.obd.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.create
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNRecognizeTextRequest
import platform.Vision.VNRecognizedText
import platform.Vision.VNRecognizedTextObservation
import platform.Vision.VNRequestTextRecognitionLevelAccurate
import kotlin.math.abs

actual val canRecognizeText: Boolean = true

/** iPhone: Apple Vision (Texterkennung auf dem Gerät). PDFs mit Textebene werden direkt gelesen. */
actual suspend fun recognizeText(files: List<PickedFile>): String = withContext(Dispatchers.Default) {
    files.take(8).joinToString("\n") { f ->
        if (f.extension.equals("pdf", ignoreCase = true)) readPdf(f.bytes) else recognizeImage(f.bytes.toNSData())
    }
}

private fun readPdf(bytes: ByteArray): String {
    val doc = PDFDocument(data = bytes.toNSData()) ?: return ""
    val layer = doc.string.orEmpty()
    if (layer.count { it.isLetterOrDigit() } > 40) return layer
    // Gescannte PDF ohne Text: Seiten als Bild rendern und erkennen.
    return (0 until minOf(doc.pageCount.toInt(), 5)).joinToString("\n") { i ->
        val page = doc.pageAtIndex(i.toULong()) ?: return@joinToString ""
        val (w, h) = page.boundsForBox(kPDFDisplayBoxMediaBox).useContents { size.width to size.height }
        val f = 2000.0 / maxOf(w, h, 1.0)
        val image: UIImage = page.thumbnailOfSize(CGSizeMake(w * f, h * f), forBox = kPDFDisplayBoxMediaBox)
        UIImageJPEGRepresentation(image, 0.9)?.let { recognizeImage(it) }.orEmpty()
    }
}

private class Piece(val text: String, val x: Double, val midY: Double, val height: Double)

private fun recognizeImage(data: NSData): String {
    val request = VNRecognizeTextRequest()
    request.recognitionLevel = VNRequestTextRecognitionLevelAccurate
    request.recognitionLanguages = listOf("de-DE", "en-US")
    request.usesLanguageCorrection = true
    val handler = VNImageRequestHandler(data = data, options = emptyMap<Any?, Any?>())
    if (!handler.performRequests(listOf(request), error = null)) return ""
    val pieces = request.results.orEmpty().filterIsInstance<VNRecognizedTextObservation>().mapNotNull { o ->
        val text = (o.topCandidates(1u).firstOrNull() as? VNRecognizedText)?.string ?: return@mapNotNull null
        o.boundingBox.useContents { Piece(text, origin.x, 1.0 - (origin.y + size.height / 2), size.height) }
    }
    // Stücke auf gleicher Höhe zu einer Zeile zusammenfügen (z. B. „Gesamt“ … „123,45 €“).
    val rows = mutableListOf<MutableList<Piece>>()
    for (p in pieces.sortedBy { it.midY }) {
        val row = rows.lastOrNull()
        if (row != null && abs(row.first().midY - p.midY) < minOf(row.first().height, p.height) * 0.5) row += p else rows += mutableListOf(p)
    }
    return rows.joinToString("\n") { r -> r.sortedBy { it.x }.joinToString("  ") { it.text } }
}

private fun ByteArray.toNSData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
