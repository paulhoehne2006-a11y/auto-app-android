package de.autoapp.obd.update

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import platform.Foundation.NSBundle
import kotlin.time.Instant

/** Liest embedded.mobileprovision aus dem App-Paket (fehlt bei App-Store-Installationen). */
actual fun appSignatureExpiresAt(): Instant? = runCatching {
    val path = NSBundle.mainBundle.pathForResource("embedded", "mobileprovision") ?: return null
    val bytes = SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() }
    parseProvisionExpiry(bytes.decodeToString())
}.getOrNull()
