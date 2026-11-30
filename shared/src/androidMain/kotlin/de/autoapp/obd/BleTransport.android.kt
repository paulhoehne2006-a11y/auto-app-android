package de.autoapp.obd

import com.juul.kable.Peripheral

internal actual fun bleTransport(id: String, name: String, kable: () -> Peripheral): ObdTransport = BleTransport(kable(), name)
