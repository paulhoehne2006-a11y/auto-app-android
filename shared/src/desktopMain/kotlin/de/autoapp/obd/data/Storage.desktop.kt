package de.autoapp.obd.data

actual fun platformDataDir(): String? {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val home = System.getProperty("user.home") ?: return null
    return when {
        os.contains("win") -> (System.getenv("APPDATA") ?: "$home\\AppData\\Roaming") + "\\AutoApp"
        os.contains("mac") -> "$home/Library/Application Support/AutoApp"
        else -> (System.getenv("XDG_DATA_HOME") ?: "$home/.local/share") + "/autoapp"
    }
}
