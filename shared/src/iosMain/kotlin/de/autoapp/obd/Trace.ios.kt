package de.autoapp.obd

/** Startmeldungen erscheinen in der Xcode-Konsole. */
actual fun trace(message: String) = println("[AutoApp] $message")
