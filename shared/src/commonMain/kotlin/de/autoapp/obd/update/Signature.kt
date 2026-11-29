package de.autoapp.obd.update

import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Ablauf der Installation. Mit einem kostenlosen Apple-Konto signiert Xcode die App nur für 7 Tage –
 * danach startet sie auf dem iPhone nicht mehr, bis sie neu installiert wird.
 * null = läuft nicht ab (Android, Desktop, App Store) oder unbekannt.
 */
expect fun appSignatureExpiresAt(): Instant?

/** Liest das Ablaufdatum aus dem Text einer embedded.mobileprovision. */
fun parseProvisionExpiry(text: String): Instant? {
    val m = Regex("<key>ExpirationDate</key>\\s*<date>([^<]+)</date>").find(text) ?: return null
    return runCatching { Instant.parse(m.groupValues[1].trim()) }.getOrNull()
}

/** Verbleibende Stunden bis zum Ablauf (negativ = schon abgelaufen). */
fun hoursUntil(expiry: Instant, now: Instant = Clock.System.now()): Long = (expiry - now).inWholeHours
