package de.autoapp.obd

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
actual fun rememberNotifier(): Notifier = remember {
    object : Notifier {
        override fun requestPermission() {}
        override fun notify(id: String, title: String, body: String) = trace("Mitteilung: $title – $body")
    }
}
