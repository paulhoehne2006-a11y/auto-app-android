package de.autoapp.obd.update

/** Version und Herkunft der App. Bei einem neuen Release VERSION erhöhen und Tag „vX.Y.Z“ auf GitHub anlegen. */
object AppInfo {
    const val NAME = "Auto App"
    const val VERSION = "1.4.0"
    /** GitHub-Repository „besitzer/name“, dessen Releases der Update-Knopf prüft. */
    const val GITHUB_REPO = de.autoapp.obd.sync.SyncConfig.UPDATE_REPO
}

enum class PlatformKind(val label: String) { IOS("iPhone"), ANDROID("Android"), WINDOWS("Windows"), MAC("macOS"), LINUX("Linux") }

/** Auf welchem System die App gerade läuft (für den passenden Download). */
expect val platformKind: PlatformKind
