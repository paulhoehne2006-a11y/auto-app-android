package de.autoapp.obd

import com.juul.kable.Peripheral

internal actual fun bleTransport(id: String, name: String, kable: () -> Peripheral): ObdTransport = IosBleTransport(id, name)

internal actual fun mobileDiscovery(): AdapterDiscovery = BleDiscovery()

/** Klassisches Bluetooth (SPP) gibt es auf dem iPhone nicht. */
internal actual fun otherReconnect(adapter: RememberedAdapter): ObdTransport? = null
