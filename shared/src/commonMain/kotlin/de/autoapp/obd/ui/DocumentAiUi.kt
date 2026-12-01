package de.autoapp.obd.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.Attachment
import de.autoapp.obd.data.PickedFile
import de.autoapp.obd.data.canRecognizeText
import de.autoapp.obd.data.recognizeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Automatisches Auslesen in den Formularen „Neues Anbauteil“ und „Neue Rechnung“:
 * Datei rein → das iPhone erkennt den Text (ohne Server) → leere Felder werden ausgefüllt.
 */

class DocumentAiRunner internal constructor(private val start: (List<PickedFile>) -> Unit) {
    var busy by mutableStateOf(false)
        internal set
    /** Ergebnis-Meldung; [failed] = rot statt grün. */
    var message by mutableStateOf<String?>(null)
        internal set
    var failed by mutableStateOf(false)
        internal set

    fun run(files: List<PickedFile>) { if (!busy && files.isNotEmpty()) start(files) }
}

/**
 * @param onResult bekommt den erkannten Text und gibt zurück, wie viele Felder ausgefüllt wurden
 */
@Composable
fun rememberDocumentAi(onResult: (String) -> Int): DocumentAiRunner {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onResult)
    return remember {
        lateinit var runner: DocumentAiRunner
        runner = DocumentAiRunner { files ->
            if (!canRecognizeText) return@DocumentAiRunner
            scope.launch {
                runner.busy = true; runner.message = null; runner.failed = false
                try {
                    val text = recognizeText(files)
                    val filled = if (text.isBlank()) 0 else latest(text)
                    runner.message = when {
                        text.isBlank() -> "Kein Text erkannt. Tipp: Seite gerade und hell scannen."
                        filled > 0 -> "$filled Felder automatisch ausgefüllt – bitte kurz prüfen."
                        else -> "Nichts Neues gefunden."
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    runner.failed = true
                    runner.message = "Auslesen fehlgeschlagen."
                } finally {
                    runner.busy = false
                }
            }
        }
        runner
    }
}

/** Gespeicherte Seiten wieder als Datei laden, damit sie gelesen werden können. */
suspend fun AppStore.pickedFilesOf(kept: List<Attachment>, added: List<PickedFile>): List<PickedFile> =
    withContext(Dispatchers.IO) {
        kept.mapNotNull { a -> attachments.read(a)?.let { PickedFile(it, a.file.substringAfterLast('.', "jpg"), a.name) } }
    } + added

/** Zeile unter den Dokumenten: Knopf „Automatisch auslesen“, Ladeanzeige oder Ergebnis. */
@Composable
fun DocumentAiBar(runner: DocumentAiRunner, hasFiles: Boolean, onRun: () -> Unit) {
    val c = colors()
    when {
        runner.busy -> LoadingRow("Dokument wird gelesen …", c.accent)
        hasFiles && canRecognizeText -> Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton("Automatisch auslesen", onClick = onRun, icon = AppIcons.Sparkle, primary = false, modifier = Modifier.weight(1f))
        }
    }
    runner.message?.let { Text(it, color = if (runner.failed) c.warn else c.ok, fontSize = 12.sp, lineHeight = 16.sp) }
}
