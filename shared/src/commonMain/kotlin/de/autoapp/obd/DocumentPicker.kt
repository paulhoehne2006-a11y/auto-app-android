package de.autoapp.obd

import androidx.compose.runtime.Composable
import de.autoapp.obd.data.PickedFile

/** Woher eine Rechnung oder ABE kommt. */
enum class PickSource(val label: String) {
    /** Dokumentenscanner mit Kamera (iPhone: Kanten werden erkannt und gerade gerückt). */
    SCAN("Scannen"),
    /** Fotos aus der Mediathek. */
    PHOTOS("Fotos"),
    /** PDF oder Bild aus „Dateien“ bzw. dem Dateisystem. */
    FILES("Dateien"),
}

/** Holt Scans, Fotos oder PDFs vom Gerät. Ergebnis kommt über den Callback von [rememberDocumentPicker]. */
interface DocumentPicker {
    /** Quellen, die es auf diesem Gerät gibt (Scannen nur mit Kamera, also nicht im Simulator). */
    val sources: List<PickSource>

    /** Öffnet die Auswahl. Abbrechen liefert eine leere Liste. */
    fun launch(source: PickSource)
}

/**
 * @param onPicked ausgewählte Dateien in Reihenfolge; Bilder schon als verkleinertes JPEG
 * @param onError Meldung auf Deutsch, wenn etwas nicht ging
 */
@Composable
expect fun rememberDocumentPicker(onPicked: (List<PickedFile>) -> Unit, onError: (String) -> Unit): DocumentPicker

/** Öffnet eine gespeicherte Datei in der Systemvorschau (Zoomen, Teilen, Drucken). false = geht hier nicht. */
expect fun openWithSystem(path: String): Boolean
