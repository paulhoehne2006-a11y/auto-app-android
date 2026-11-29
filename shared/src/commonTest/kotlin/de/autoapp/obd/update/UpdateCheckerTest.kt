package de.autoapp.obd.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class UpdateCheckerTest {
    private val release = """
        {"tag_name":"v1.2.0","body":"Neu: Rechnungen","html_url":"https://github.com/o/r/releases/tag/v1.2.0","draft":false,
         "assets":[{"name":"AutoApp-1.2.0.apk","browser_download_url":"https://x/a.apk"},
                   {"name":"AutoApp-1.2.0.msi","browser_download_url":"https://x/a.msi"}],"extra":1}
    """.trimIndent()

    @Test fun versionenVergleichen() {
        assertEquals(1, UpdateChecker.compareVersions("1.10.0", "1.9"))
        assertEquals(0, UpdateChecker.compareVersions("v1.0", "1.0.0"))
        assertEquals(-1, UpdateChecker.compareVersions("1.0.0-beta", "1.0.1"))
    }

    @Test fun neueVersionMitPassendemDownload() {
        val android = UpdateChecker.evaluate(release, "1.0.0", PlatformKind.ANDROID)
        assertIs<UpdateResult.Available>(android)
        assertEquals("1.2.0", android.version)
        assertEquals("https://x/a.apk", android.downloadUrl)
        val ios = UpdateChecker.evaluate(release, "1.0.0", PlatformKind.IOS) as UpdateResult.Available
        assertNull(ios.assetName)
        assertEquals("https://github.com/o/r/releases/tag/v1.2.0", ios.downloadUrl)
    }

    @Test fun schonAktuellOderKaputt() {
        assertIs<UpdateResult.UpToDate>(UpdateChecker.evaluate(release, "1.2.0", PlatformKind.MAC))
        assertIs<UpdateResult.Failed>(UpdateChecker.evaluate("kein json", "1.0.0", PlatformKind.MAC))
    }
}

class SignatureTest {
    @Test
    fun ablaufdatumAusProvisioningProfil() {
        val text = "\u0000binär<plist><dict><key>ExpirationDate</key>\n\t<date>2026-12-05T21:20:13Z</date><key>Name</key></dict></plist>"
        assertEquals(kotlin.time.Instant.parse("2026-12-05T21:20:13Z"), parseProvisionExpiry(text))
        assertEquals(null, parseProvisionExpiry("kein Profil"))
        assertEquals(24, hoursUntil(kotlin.time.Instant.parse("2026-12-05T21:20:13Z"), kotlin.time.Instant.parse("2026-12-04T21:20:13Z")))
    }
}
