package de.autoapp.obd

import kotlinx.coroutines.flow.Flow

/** Rohe Byte-Verbindung zu einem ELM327-kompatiblen Adapter (BLE, WLAN, COM-Port, Demo). */
interface ObdTransport {
    val description: String
    suspend fun open()
    suspend fun write(data: ByteArray)
    /** Alle vom Adapter empfangenen Bytes. Muss nach [open] aktiv sein. */
    val incoming: Flow<ByteArray>
    suspend fun close()
    /** Meldungen für die Konsole (z. B. gefundene Bluetooth-Kanäle). */
    fun setLogger(log: (String) -> Unit) {}
    /** Kehrt zurück, wenn die Verbindung von außen abbricht (Adapter aus, außer Reichweite). */
    suspend fun awaitClosed() { kotlinx.coroutines.awaitCancellation() }
}

@kotlinx.serialization.Serializable
enum class AdapterKind(val label: String) { BLE("Bluetooth LE"), SERIAL("COM-Port"), WIFI("WLAN"), DEMO("Demo"), CLASSIC("Bluetooth") }

/** Ein gefundener Adapter, mit dem man sich verbinden kann. */
class DiscoveredAdapter(
    val id: String,
    val name: String,
    val kind: AdapterKind,
    val rssi: Int?,
    val createTransport: () -> ObdTransport,
) {
    /** Typische Namen von OBD-Adaptern, damit sie in der Liste oben stehen. */
    val looksLikeObd: Boolean
        get() = OBD_NAME_HINTS.any { name.contains(it, ignoreCase = true) }

    companion object {
        val OBD_NAME_HINTS = listOf(
            "OBD", "ELM", "VLINK", "V-LINK", "VGATE", "ICAR", "CARLY", "VEEPEAK", "KONNWEI", "OBDLINK", "IOS-VLINK",
        )
    }
}

/** Plattformabhängige Suche (BLE auf iOS/Android, COM-Ports auf dem Desktop). */
interface AdapterDiscovery {
    val label: String
    fun scan(): Flow<DiscoveredAdapter>
}

/** null, wenn die Plattform keine Suche anbietet. */
expect fun platformDiscovery(): AdapterDiscovery?

/** Hinweis, der in der Oberfläche zur Suche angezeigt wird. */
expect val platformHint: String

/** Statusleiste (Uhrzeit, Akku) passend zum hellen/dunklen App-Design einfärben. */
expect fun applySystemBarStyle(dark: Boolean)
