package de.autoapp.obd

import kotlinx.coroutines.flow.StateFlow

/** Sichtbar oder nicht – kommt aus MainActivity (onStart/onStop). */
actual val appInForeground: StateFlow<Boolean> = AndroidApp.foreground

/** Android: Der Vordergrund-Dienst ([AutoService]) hält die App wach, solange auf das Auto gewartet wird. */
actual suspend fun <T> withBackgroundTime(name: String, block: suspend () -> T): T = block()
