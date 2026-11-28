package de.autoapp.obd

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import de.autoapp.obd.resources.Res
import de.autoapp.obd.resources.logo
import org.jetbrains.compose.resources.painterResource

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Auto App – OBD2",
        icon = painterResource(Res.drawable.logo),
        state = rememberWindowState(width = 480.dp, height = 860.dp),
    ) {
        App()
    }
}
