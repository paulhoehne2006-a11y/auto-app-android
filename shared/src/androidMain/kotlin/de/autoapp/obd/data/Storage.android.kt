package de.autoapp.obd.data

/** Wird von MainActivity beim Start gesetzt (Context.filesDir). */
object AndroidStorage {
    var filesDir: String? = null
}

actual fun platformDataDir(): String? = AndroidStorage.filesDir
