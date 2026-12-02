package de.autoapp.obd

import androidx.core.view.WindowCompat

actual val platformHint: String =
    "Android: Bluetooth- (auch klassisch, vorher koppeln) oder WLAN-Adapter. Bluetooth-Berechtigung beim Start erlauben."

/** Uhrzeit und Akku oben sowie die Gestenleiste unten hell oder dunkel – passend zum App-Design. */
actual fun applySystemBarStyle(dark: Boolean) {
    val activity = AndroidApp.activity ?: return
    activity.runOnUiThread {
        val c = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        c.isAppearanceLightStatusBars = !dark
        c.isAppearanceLightNavigationBars = !dark
    }
}
