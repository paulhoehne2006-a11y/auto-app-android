package de.autoapp.obd

import kotlinx.coroutines.flow.StateFlow
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Der Adapter, der dauerhaft im Auto steckt. Gilt nur für dieses Gerät
 * (die Bluetooth-Kennung ist je Handy verschieden), daher nicht im Abgleich.
 */
@Serializable
data class RememberedAdapter(
    val kind: AdapterKind,
    /** BLE-Kennung, COM-Port oder "host:port". */
    val id: String,
    val name: String,
    val host: String = "",
    val port: Int = 0,
    /** Automatisch verbinden, sobald der Adapter erreichbar ist. */
    val auto: Boolean = true,
)

/** Merkt sich den Adapter in adapter.json im Datenordner. */
internal class AdapterMemory(directory: String?) {
    private val file = directory?.let { Path(it, "adapter.json") }
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): RememberedAdapter? = runCatching {
        val f = file ?: return null
        if (!SystemFileSystem.exists(f)) return null
        json.decodeFromString(RememberedAdapter.serializer(), SystemFileSystem.source(f).buffered().use { it.readString() })
    }.getOrNull()

    fun save(adapter: RememberedAdapter?) {
        val f = file ?: return
        runCatching {
            if (adapter == null) {
                SystemFileSystem.delete(f, mustExist = false)
            } else {
                f.parent?.let { SystemFileSystem.createDirectories(it) }
                SystemFileSystem.sink(f).buffered().use { it.writeString(json.encodeToString(RememberedAdapter.serializer(), adapter)) }
            }
        }
    }
}

/** true, solange die App sichtbar ist. Im Hintergrund werden keine Live-Werte abgefragt. */
expect val appInForeground: StateFlow<Boolean>

/** Bittet das System um etwas Zeit, damit [block] auch im Hintergrund fertig wird (iOS: bis ca. 30 s). */
expect suspend fun <T> withBackgroundTime(name: String, block: suspend () -> T): T

/**
 * Verbindung zu einem gemerkten Adapter ohne neue Suche. Bei Bluetooth LE auf dem iPhone bleibt
 * der Verbindungswunsch beim System liegen: iOS verbindet, sobald der Adapter aufwacht, und weckt die App.
 * null = auf dieser Plattform nicht möglich.
 */
expect fun reconnectTransport(adapter: RememberedAdapter): ObdTransport?
