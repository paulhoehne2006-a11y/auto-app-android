package de.autoapp.obd.update

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Ergebnis der Update-Prüfung. */
sealed interface UpdateResult {
    data class UpToDate(val latest: String) : UpdateResult

    /**
     * @param downloadUrl Datei für dieses System (APK, MSI, DMG …) oder die Release-Seite (iPhone)
     * @param assetName Dateiname des Downloads, null = nur die Seite
     */
    data class Available(
        val version: String,
        val notes: String,
        val downloadUrl: String,
        val pageUrl: String,
        val assetName: String?,
    ) : UpdateResult

    /** Auf GitHub gibt es noch kein Release. */
    data object NoRelease : UpdateResult
    data class Failed(val message: String) : UpdateResult
}

@Serializable
internal data class GhAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
)

@Serializable
internal data class GhRelease(
    @SerialName("tag_name") val tag: String,
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GhAsset> = emptyList(),
)

/** Fragt die neueste Version bei GitHub-Releases ab (öffentliches Repo, ohne Anmeldung). */
object UpdateChecker {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun check(
        current: String = AppInfo.VERSION,
        repo: String = AppInfo.GITHUB_REPO,
        platform: PlatformKind = platformKind,
    ): UpdateResult {
        val client = HttpClient()
        return try {
            val response = client.get("https://api.github.com/repos/$repo/releases/latest") {
                header("Accept", "application/vnd.github+json")
                header("User-Agent", "AutoApp-Update-Check")
            }
            when (response.status.value) {
                200 -> evaluate(response.bodyAsText(), current, platform)
                404 -> UpdateResult.NoRelease
                403, 429 -> UpdateResult.Failed("GitHub lässt gerade keine Abfrage zu. Bitte später nochmal versuchen.")
                else -> UpdateResult.Failed("GitHub antwortet mit Fehler ${response.status.value}.")
            }
        } catch (e: Exception) {
            UpdateResult.Failed("Keine Verbindung zu GitHub. Bist du online?")
        } finally {
            client.close()
        }
    }

    /** Wertet die Antwort von /releases/latest aus. */
    fun evaluate(releaseJson: String, current: String, platform: PlatformKind): UpdateResult {
        val release = runCatching { json.decodeFromString(GhRelease.serializer(), releaseJson) }.getOrElse {
            return UpdateResult.Failed("Antwort von GitHub nicht lesbar.")
        }
        if (release.draft) return UpdateResult.NoRelease
        val latest = release.tag.removePrefix("v").removePrefix("V")
        if (compareVersions(latest, current) <= 0) return UpdateResult.UpToDate(latest)
        val asset = pickAsset(release.assets.map { it.name }, platform)?.let { n -> release.assets.first { it.name == n } }
        return UpdateResult.Available(
            version = latest,
            notes = release.body.orEmpty().trim(),
            downloadUrl = asset?.url ?: release.htmlUrl,
            pageUrl = release.htmlUrl,
            assetName = asset?.name,
        )
    }

    /** Vergleicht „1.10.0“ mit „1.9“ zahlenweise. Ein vorangestelltes v und Zusätze wie „-beta“ werden ignoriert. */
    fun compareVersions(a: String, b: String): Int {
        fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
            .split('.').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
            if (d != 0) return if (d > 0) 1 else -1
        }
        return 0
    }

    /** Passende Datei im Release: APK für Android, MSI/EXE für Windows, DMG für macOS, DEB/RPM für Linux. iPhone: keine. */
    fun pickAsset(names: List<String>, platform: PlatformKind): String? {
        val endings = when (platform) {
            PlatformKind.ANDROID -> listOf(".apk")
            PlatformKind.WINDOWS -> listOf(".msi", ".exe")
            PlatformKind.MAC -> listOf(".dmg", ".pkg")
            PlatformKind.LINUX -> listOf(".deb", ".rpm", ".appimage")
            PlatformKind.IOS -> emptyList()
        }
        for (e in endings) names.firstOrNull { it.endsWith(e, ignoreCase = true) }?.let { return it }
        return null
    }
}
