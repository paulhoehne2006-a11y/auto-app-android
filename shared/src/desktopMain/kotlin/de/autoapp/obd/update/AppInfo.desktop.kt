package de.autoapp.obd.update

actual val platformKind: PlatformKind = System.getProperty("os.name").orEmpty().lowercase().let {
    when {
        it.contains("win") -> PlatformKind.WINDOWS
        it.contains("mac") -> PlatformKind.MAC
        else -> PlatformKind.LINUX
    }
}
