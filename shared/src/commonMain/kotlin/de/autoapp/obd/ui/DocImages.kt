package de.autoapp.obd.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import de.autoapp.obd.data.Attachment
import de.autoapp.obd.data.AttachmentStore
import de.autoapp.obd.data.PickedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap

/**
 * Bilder von Rechnungen und ABEs laden. Dekodiert im Hintergrund und merkt sich die letzten Bilder,
 * damit beim Scrollen nicht ständig neu geladen wird. PDFs liefern immer null.
 */
private object BitmapCache {
    private const val MAX = 16
    private val map = LinkedHashMap<String, ImageBitmap>()

    fun get(key: String): ImageBitmap? = map.remove(key)?.also { map[key] = it }

    fun put(key: String, bitmap: ImageBitmap) {
        map.remove(key)
        map[key] = bitmap
        while (map.size > MAX) map.remove(map.keys.first())
    }
}

private suspend fun decode(bytes: ByteArray?): ImageBitmap? =
    if (bytes == null) null else withContext(Dispatchers.Default) { runCatching { bytes.decodeToImageBitmap() }.getOrNull() }

/** Gespeicherte Seite als Bild (null solange geladen wird, bei PDFs oder wenn die Datei fehlt). */
@Composable
fun rememberAttachmentBitmap(store: AttachmentStore, attachment: Attachment): ImageBitmap? {
    val state = produceState(BitmapCache.get(attachment.file), attachment.file) {
        if (value != null || attachment.isPdf) return@produceState
        val bytes = withContext(Dispatchers.Default) { store.read(attachment) }
        decode(bytes)?.let { BitmapCache.put(attachment.file, it); value = it }
    }
    return state.value
}

/** Noch nicht gespeicherte Seite (gerade gescannt) als Bild. */
@Composable
fun rememberPickedBitmap(file: PickedFile): ImageBitmap? {
    val state = produceState<ImageBitmap?>(null, file) {
        if (!file.isPdf) value = decode(file.bytes)
    }
    return state.value
}
