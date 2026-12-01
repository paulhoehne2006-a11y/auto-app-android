package de.autoapp.obd.data

/** Ob dieses Gerät Text in Bildern und PDFs erkennen kann (iPhone: ja). */
expect val canRecognizeText: Boolean

/**
 * Erkennt den Text auf allen Seiten direkt auf dem Gerät (kein Server, kein Schlüssel).
 * Zeilen in Lesereihenfolge; Teile einer Zeile mit zwei Leerzeichen getrennt.
 */
expect suspend fun recognizeText(files: List<PickedFile>): String
