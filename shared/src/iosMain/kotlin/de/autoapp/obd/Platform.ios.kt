package de.autoapp.obd

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

actual val platformHint: String =
    "iPhone: nur Bluetooth-LE- oder WLAN-Adapter. Klassische Bluetooth-Adapter (SPP) gehen auf iOS nicht. " +
        "Im Simulator gibt es kein Bluetooth – dort den Demo-Modus nutzen."

@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController {
    trace("MainViewController")
    return ComposeUIViewController { App() }
}

@Suppress("DEPRECATION")
actual fun applySystemBarStyle(dark: Boolean) {
    val style = if (dark) platform.UIKit.UIUserInterfaceStyle.UIUserInterfaceStyleDark
    else platform.UIKit.UIUserInterfaceStyle.UIUserInterfaceStyleLight
    platform.UIKit.UIApplication.sharedApplication.windows.forEach { w ->
        (w as? platform.UIKit.UIWindow)?.overrideUserInterfaceStyle = style
    }
}
