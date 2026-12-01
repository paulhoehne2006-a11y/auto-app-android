package de.autoapp.obd.data

actual val canRecognizeText: Boolean = false

actual suspend fun recognizeText(files: List<PickedFile>): String = ""
