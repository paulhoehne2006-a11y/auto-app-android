package de.autoapp.obd

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import de.autoapp.obd.data.PickedFile
import java.awt.Color
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.max
import kotlin.math.roundToInt

private val ALLOWED = setOf("pdf", "jpg", "jpeg", "png", "gif", "bmp")
private const val MAX_SIDE = 2200

/** Desktop (Windows/macOS): Dateiauswahl für PDFs und Bilder. Scannen geht über den Scanner/Handy und dann „Dateien“. */
@Composable
actual fun rememberDocumentPicker(onPicked: (List<PickedFile>) -> Unit, onError: (String) -> Unit): DocumentPicker {
    val picked by rememberUpdatedState(onPicked)
    val error by rememberUpdatedState(onError)
    return remember {
        object : DocumentPicker {
            override val sources = listOf(PickSource.FILES)

            override fun launch(source: PickSource) {
                val dialog = FileDialog(null as Frame?, "Rechnung oder ABE auswählen", FileDialog.LOAD).apply {
                    isMultipleMode = true
                    setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in ALLOWED }
                    isVisible = true // blockiert, bis etwas gewählt oder abgebrochen wurde
                }
                val files = dialog.files.orEmpty().toList()
                val result = mutableListOf<PickedFile>()
                val failed = mutableListOf<String>()
                files.forEach { f -> readFile(f)?.let(result::add) ?: failed.add(f.name) }
                if (failed.isNotEmpty()) error("Nicht lesbar: ${failed.joinToString()} (erlaubt sind PDF, JPG und PNG)")
                picked(result)
            }
        }
    }
}

private fun readFile(f: File): PickedFile? = runCatching {
    val ext = f.extension.lowercase()
    if (ext !in ALLOWED) return null
    if (ext == "pdf") return PickedFile(f.readBytes(), "pdf", f.name)
    val src = ImageIO.read(f) ?: return null
    PickedFile(toJpeg(src), "jpg", f.name)
}.getOrNull()

/** Verkleinert auf höchstens 2200 px und speichert als JPEG (80 %). Transparenz wird weiß. */
private fun toJpeg(src: BufferedImage): ByteArray {
    val scale = minOf(1.0, MAX_SIDE.toDouble() / max(src.width, src.height))
    val w = (src.width * scale).roundToInt().coerceAtLeast(1)
    val h = (src.height * scale).roundToInt().coerceAtLeast(1)
    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    img.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        color = Color.WHITE
        fillRect(0, 0, w, h)
        drawImage(src, 0, 0, w, h, null)
        dispose()
    }
    val out = ByteArrayOutputStream()
    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    ImageIO.createImageOutputStream(out).use { ios ->
        writer.output = ios
        val param = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = 0.8f
        }
        writer.write(null, IIOImage(img, null, null), param)
        writer.dispose()
    }
    return out.toByteArray()
}

actual fun openWithSystem(path: String): Boolean = runCatching {
    if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) return false
    Desktop.getDesktop().open(File(path))
    true
}.getOrDefault(false)
