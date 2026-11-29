package de.autoapp.obd

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Hier wird nicht zwischen Vorder- und Hintergrund unterschieden. */
actual val appInForeground: StateFlow<Boolean> = MutableStateFlow(true)

actual suspend fun <T> withBackgroundTime(name: String, block: suspend () -> T): T = block()
