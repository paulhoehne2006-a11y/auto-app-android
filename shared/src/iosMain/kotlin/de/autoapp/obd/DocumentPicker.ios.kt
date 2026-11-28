@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package de.autoapp.obd

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import de.autoapp.obd.data.PickedFile
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewItemProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIRectFill
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypePDF
import platform.VisionKit.VNDocumentCameraScan
import platform.VisionKit.VNDocumentCameraViewController
import platform.VisionKit.VNDocumentCameraViewControllerDelegateProtocol
import platform.darwin.NSInteger
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Längste Bildseite nach dem Verkleinern (reicht zum Lesen und Drucken einer A4-Seite). */
private const val MAX_SIDE = 2200.0

/**
 * iPhone: Dokumentenscanner (VisionKit, nur mit Kamera – nicht im Simulator),
 * Fotos (PHPicker, braucht keine Freigabe) und Dateien (PDF/Bilder aus der Dateien-App).
 */
@Composable
actual fun rememberDocumentPicker(onPicked: (List<PickedFile>) -> Unit, onError: (String) -> Unit): DocumentPicker {
    val picked by rememberUpdatedState(onPicked)
    val error by rememberUpdatedState(onError)
    val scope = rememberCoroutineScope()
    return remember { IosDocumentPicker(scope, { picked(it) }, { error(it) }) }
}

private class IosDocumentPicker(
    private val scope: CoroutineScope,
    private val onPicked: (List<PickedFile>) -> Unit,
    private val onError: (String) -> Unit,
) : DocumentPicker {
    /** UIKit hält Delegates nur schwach – deshalb hier festhalten, bis die Auswahl fertig ist. */
    private var delegate: NSObject? = null

    override val sources: List<PickSource> = buildList {
        if (VNDocumentCameraViewController.supported) add(PickSource.SCAN)
        add(PickSource.PHOTOS)
        add(PickSource.FILES)
    }

    override fun launch(source: PickSource) {
        val top = topViewController() ?: return onError("Die Auswahl lässt sich gerade nicht öffnen.")
        when (source) {
            PickSource.SCAN -> {
                if (!VNDocumentCameraViewController.supported) return onError("Scannen geht nur auf einem Gerät mit Kamera.")
                val d = ScanDelegate { images, failure ->
                    delegate = null
                    when {
                        failure != null -> onError("Scannen fehlgeschlagen: $failure")
                        else -> deliver { images.mapNotNull { it.toPickedJpeg() } }
                    }
                }
                delegate = d
                val vc = VNDocumentCameraViewController()
                vc.delegate = d
                top.presentViewController(vc, animated = true, completion = null)
            }

            PickSource.PHOTOS -> {
                val d = PhotosDelegate { results ->
                    delegate = null
                    scope.launch {
                        val files = results.mapNotNull { r -> r.loadImage()?.let { withContext(Dispatchers.Default) { it.toPickedJpeg() } } }
                        if (files.size < results.size) onError("${results.size - files.size} Foto(s) ließen sich nicht laden.")
                        onPicked(files)
                    }
                }
                delegate = d
                val config = PHPickerConfiguration()
                config.selectionLimit = 0 // beliebig viele Seiten
                config.filter = PHPickerFilter.imagesFilter
                val vc = PHPickerViewController(configuration = config)
                vc.delegate = d
                top.presentViewController(vc, animated = true, completion = null)
            }

            PickSource.FILES -> {
                val d = FilesDelegate { urls ->
                    delegate = null
                    scope.launch {
                        val files = withContext(Dispatchers.Default) { urls.mapNotNull { readUrl(it) } }
                        if (files.size < urls.size) onError("${urls.size - files.size} Datei(en) ließen sich nicht lesen (erlaubt sind PDF und Bilder).")
                        onPicked(files)
                    }
                }
                delegate = d
                val vc = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypePDF, UTTypeImage), asCopy = true)
                vc.allowsMultipleSelection = true
                vc.delegate = d
                top.presentViewController(vc, animated = true, completion = null)
            }
        }
    }

    /** Bilder im Hintergrund verkleinern und dann auf dem Hauptthread abliefern. */
    private fun deliver(work: () -> List<PickedFile>) {
        scope.launch { onPicked(withContext(Dispatchers.Default) { work() }) }
    }
}

private class ScanDelegate(
    private val finish: (images: List<UIImage>, failure: String?) -> Unit,
) : NSObject(), VNDocumentCameraViewControllerDelegateProtocol {
    override fun documentCameraViewController(controller: VNDocumentCameraViewController, didFinishWithScan: VNDocumentCameraScan) {
        val images = (0uL until didFinishWithScan.pageCount).map { didFinishWithScan.imageOfPageAtIndex(it) }
        controller.dismissViewControllerAnimated(true, completion = null)
        finish(images, null)
    }

    override fun documentCameraViewControllerDidCancel(controller: VNDocumentCameraViewController) {
        controller.dismissViewControllerAnimated(true, completion = null)
        finish(emptyList(), null)
    }

    override fun documentCameraViewController(controller: VNDocumentCameraViewController, didFailWithError: NSError) {
        controller.dismissViewControllerAnimated(true, completion = null)
        finish(emptyList(), didFailWithError.localizedDescription)
    }
}

private class PhotosDelegate(private val finish: (List<PHPickerResult>) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        finish(didFinishPicking.filterIsInstance<PHPickerResult>())
    }
}

private class FilesDelegate(private val finish: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        finish(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        finish(emptyList())
    }
}

private suspend fun PHPickerResult.loadImage(): UIImage? = suspendCancellableCoroutine { cont ->
    val provider = itemProvider
    val type = "public.image" // auch HEIC; UIImage liest alle Fotoformate
    if (!provider.hasItemConformingToTypeIdentifier(type)) {
        cont.resume(null)
    } else {
        provider.loadDataRepresentationForTypeIdentifier(type) { data, _ ->
            cont.resume(data?.let { UIImage(data = it) })
        }
    }
}

private fun readUrl(url: NSURL): PickedFile? {
    val data = NSData.dataWithContentsOfURL(url) ?: return null
    val name = url.lastPathComponent ?: ""
    return if (url.pathExtension?.lowercase() == "pdf") {
        PickedFile(data.toByteArray(), "pdf", name)
    } else {
        UIImage(data = data).toPickedJpeg(name)
    }
}

/** Verkleinert auf höchstens [MAX_SIDE] Pixel, dreht richtig herum und speichert als JPEG (80 %). */
private fun UIImage.toPickedJpeg(name: String = ""): PickedFile? {
    val (w, h) = size.useContents { width to height }
    if (w <= 0.0 || h <= 0.0) return null
    val pxW = w * scale
    val pxH = h * scale
    val f = min(1.0, MAX_SIDE / max(pxW, pxH))
    val outW = floor(pxW * f)
    val outH = floor(pxH * f)
    val format = UIGraphicsImageRendererFormat.preferredFormat()
    format.scale = 1.0
    format.opaque = true
    val renderer = UIGraphicsImageRenderer(size = CGSizeMake(outW, outH), format = format)
    val data = renderer.JPEGDataWithCompressionQuality(0.8) { _ ->
        UIColor.whiteColor.setFill()
        UIRectFill(CGRectMake(0.0, 0.0, outW, outH))
        drawInRect(CGRectMake(0.0, 0.0, outW, outH))
    }
    return PickedFile(data.toByteArray(), "jpg", name)
}

private fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    val out = ByteArray(n)
    if (n > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

@Suppress("DEPRECATION")
private fun topViewController(): UIViewController? {
    val windows = UIApplication.sharedApplication.windows.filterIsInstance<UIWindow>()
    var vc = (windows.firstOrNull { it.keyWindow } ?: windows.firstOrNull())?.rootViewController
    while (vc?.presentedViewController != null) vc = vc.presentedViewController
    return vc
}

/** Vorschau (QuickLook): PDFs und Bilder ansehen, zoomen, teilen, drucken. */
private class PreviewSource(private val url: NSURL) : NSObject(), QLPreviewControllerDataSourceProtocol {
    override fun numberOfPreviewItemsInPreviewController(controller: QLPreviewController): NSInteger = 1

    override fun previewController(controller: QLPreviewController, previewItemAtIndex: NSInteger): QLPreviewItemProtocol =
        url as QLPreviewItemProtocol
}

/** QLPreviewController hält seine Datenquelle nur schwach. */
private var previewSource: PreviewSource? = null

actual fun openWithSystem(path: String): Boolean {
    val top = topViewController() ?: return false
    val source = PreviewSource(NSURL.fileURLWithPath(path))
    previewSource = source
    val vc = QLPreviewController()
    vc.dataSource = source
    top.presentViewController(vc, animated = true, completion = null)
    return true
}
