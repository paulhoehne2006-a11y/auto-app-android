package de.autoapp.obd

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSNotificationCenter

/** Die Swift-Seite hört darauf und ruft WidgetCenter.reloadAllTimelines() – WidgetKit ist aus Kotlin nicht erreichbar. */
private const val CHANGED = "AutoAppWidgetChanged"

actual fun publishWidget(json: String) {
    val id = NSBundle.mainBundle.bundleIdentifier ?: return
    val dir = NSFileManager.defaultManager.containerURLForSecurityApplicationGroupIdentifier("group.$id")?.path ?: return
    runCatching {
        val tmp = Path(dir, "widget.json.tmp")
        SystemFileSystem.sink(tmp).buffered().use { it.writeString(json) }
        SystemFileSystem.atomicMove(tmp, Path(dir, "widget.json"))
        NSNotificationCenter.defaultCenter.postNotificationName(CHANGED, null)
    }.onFailure { trace("Widget: ${it.message}") }
}
