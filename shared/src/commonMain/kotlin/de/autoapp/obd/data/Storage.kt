package de.autoapp.obd.data

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Ordner, in dem die App ihre Daten ablegt (pro Plattform):
 * - iOS: Application Support/AutoApp
 * - Android: Context.filesDir (wird von MainActivity gesetzt)
 * - Windows: %APPDATA%\AutoApp, macOS: ~/Library/Application Support/AutoApp, Linux: ~/.local/share/autoapp
 * null = kein Speicherort bekannt, die App arbeitet dann nur im Speicher.
 */
expect fun platformDataDir(): String?

/** Hülle um die gespeicherten Daten, damit spätere Versionen das Format umbauen können. */
@Serializable
data class SavedFile(val version: Int = CURRENT_VERSION, val data: AppData) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

sealed interface LoadResult {
    /** Noch nie gespeichert (erster Start). */
    data object Missing : LoadResult
    data class Ok(val data: AppData) : LoadResult
    /** Datei unlesbar. Sie wurde unter [backupName] beiseitegelegt. */
    data class Broken(val reason: String, val backupName: String?) : LoadResult
}

val AppJson = Json {
    ignoreUnknownKeys = true // neuere Felder einer späteren Version nicht als Fehler werten
    encodeDefaults = true
    coerceInputValues = true // unbekannter Enum-Wert (z. B. neue Kategorie) → Standardwert statt Fehler
    prettyPrint = true
}

/** Speichert [AppData] als JSON-Datei. Schreibt erst in eine .tmp-Datei und benennt dann um. */
class FileStorage(val directory: String, val fileName: String = "autoapp.json") {
    private val dir = Path(directory)
    val path = Path(directory, fileName)
    private val tmp = Path(directory, "$fileName.tmp")

    fun load(): LoadResult {
        if (!SystemFileSystem.exists(path)) return LoadResult.Missing
        val text = try {
            SystemFileSystem.source(path).buffered().use { it.readString() }
        } catch (e: Exception) {
            return LoadResult.Broken("Datei nicht lesbar: ${e.message}", null)
        }
        return try {
            LoadResult.Ok(decode(text))
        } catch (e: Exception) {
            LoadResult.Broken(e.message ?: "unbekannter Fehler", moveAside())
        }
    }

    fun save(data: AppData) {
        SystemFileSystem.createDirectories(dir)
        SystemFileSystem.sink(tmp).buffered().use { it.writeString(encode(data)) }
        SystemFileSystem.atomicMove(tmp, path)
    }

    /** Defekte Datei nicht überschreiben, sondern umbenennen, damit nichts verloren geht. */
    private fun moveAside(): String? = runCatching {
        var n = 1
        var target = Path(directory, "autoapp-defekt-$n.json")
        while (SystemFileSystem.exists(target)) target = Path(directory, "autoapp-defekt-${++n}.json")
        SystemFileSystem.atomicMove(path, target)
        target.name
    }.getOrNull()

    companion object {
        fun encode(data: AppData): String = AppJson.encodeToString(SavedFile.serializer(), SavedFile(data = data))

        fun decode(text: String): AppData {
            val file = AppJson.decodeFromString(SavedFile.serializer(), text)
            require(file.version <= SavedFile.CURRENT_VERSION) {
                "Datei stammt aus einer neueren App-Version (${file.version})"
            }
            return file.data
        }

        /** Standard-Speicher der Plattform oder null. */
        fun default(): FileStorage? = platformDataDir()?.let { FileStorage(it) }
    }
}
