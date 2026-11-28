package de.autoapp.obd.data

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlin.random.Random
import kotlin.time.Clock

/**
 * Vom Gerät geholte Datei (Scan-Seite, Foto oder PDF), noch nicht gespeichert.
 * Fotos und Scans kommen schon verkleinert als JPEG an (längste Seite höchstens 2200 px).
 */
class PickedFile(val bytes: ByteArray, val extension: String, val name: String = "") {
    val isPdf: Boolean get() = extension.equals("pdf", ignoreCase = true)
}

/** Ablage für die Dateien von Rechnungen und Anbauteilen. */
interface AttachmentStore {
    /** Legt die Datei ab und gibt den Verweis zurück. */
    fun save(file: PickedFile): Attachment
    fun read(attachment: Attachment): ByteArray?
    fun exists(attachment: Attachment): Boolean
    /** Datei unter festem Namen ablegen (beim Abgleich von einem anderen Gerät geholt). */
    fun saveAs(fileName: String, bytes: ByteArray)
    fun delete(attachment: Attachment)
    /** Voller Pfad (für „Öffnen mit …“), null wenn die Datei nur im Speicher liegt. */
    fun pathOf(attachment: Attachment): String?

    companion object {
        /** Eindeutiger Dateiname, z. B. "1764321234567-a3f9c1.jpg". */
        fun newFileName(extension: String): String {
            val ext = extension.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "bin" }
            val rnd = Random.nextInt(0, 0xFFFFFF).toString(16).padStart(6, '0')
            return "${Clock.System.now().toEpochMilliseconds()}-$rnd.$ext"
        }
    }
}

/** Dateien im Ordner [directory] (normalerweise <Datenordner>/belege). */
class FileAttachmentStore(val directory: String) : AttachmentStore {
    private val dir = Path(directory)

    override fun save(file: PickedFile): Attachment {
        SystemFileSystem.createDirectories(dir)
        val name = AttachmentStore.newFileName(file.extension)
        SystemFileSystem.sink(Path(dir, name)).buffered().use { it.write(file.bytes) }
        return Attachment(file = name, name = file.name)
    }

    override fun read(attachment: Attachment): ByteArray? {
        val p = Path(dir, attachment.file)
        if (!SystemFileSystem.exists(p)) return null
        return runCatching { SystemFileSystem.source(p).buffered().use { it.readByteArray() } }.getOrNull()
    }

    override fun exists(attachment: Attachment): Boolean = SystemFileSystem.exists(Path(dir, attachment.file))

    override fun saveAs(fileName: String, bytes: ByteArray) {
        SystemFileSystem.createDirectories(dir)
        SystemFileSystem.sink(Path(dir, fileName)).buffered().use { it.write(bytes) }
    }

    override fun delete(attachment: Attachment) {
        runCatching { SystemFileSystem.delete(Path(dir, attachment.file), mustExist = false) }
    }

    override fun pathOf(attachment: Attachment): String = Path(dir, attachment.file).toString()
}

/** Nur im Speicher (Tests, Plattformen ohne Datenordner). */
class MemoryAttachmentStore : AttachmentStore {
    private val files = mutableMapOf<String, ByteArray>()
    val count: Int get() = files.size

    override fun save(file: PickedFile): Attachment {
        val name = AttachmentStore.newFileName(file.extension)
        files[name] = file.bytes
        return Attachment(file = name, name = file.name)
    }

    override fun read(attachment: Attachment): ByteArray? = files[attachment.file]
    override fun exists(attachment: Attachment): Boolean = attachment.file in files
    override fun saveAs(fileName: String, bytes: ByteArray) { files[fileName] = bytes }
    override fun delete(attachment: Attachment) { files.remove(attachment.file) }
    override fun pathOf(attachment: Attachment): String? = null
}
