package de.autoapp.obd

/**
 * Fahrzeugauswahl: welche Zusatzwerte der Adapter neben dem OBD-Standard liest.
 * - Automatisch: Marke aus der Fahrgestellnummer (die ersten drei Zeichen = Hersteller).
 * - Allgemein: nur OBD-Standard, funktioniert bei jedem Auto ab ca. 2001 (Benzin) / 2004 (Diesel).
 * - VW-Konzern: zusätzlich Kilometerstand und Tank aus dem Kombiinstrument (VW, Audi, Škoda, Seat/Cupra).
 */
enum class BrandProfile(val key: String, val label: String, val detail: String) {
    AUTO("auto", "Automatisch", "Marke über die Fahrgestellnummer erkennen"),
    GENERIC("generic", "Allgemein", "Nur OBD-Standard – passt für jedes Auto"),
    VW("vw", "VW-Konzern", "VW, Audi, Škoda, Seat, Cupra: dazu km-Stand und Tank aus dem Kombi");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

object VehicleProfiles {
    /** Hersteller-Kennung (WMI) → Marke. Häufige Marken in Deutschland. */
    private val wmi = mapOf(
        "WVW" to "Volkswagen", "WVG" to "Volkswagen", "WV1" to "Volkswagen Nutzfahrzeuge", "WV2" to "Volkswagen Nutzfahrzeuge",
        "1VW" to "Volkswagen", "3VW" to "Volkswagen", "9BW" to "Volkswagen", "VWV" to "Volkswagen",
        "WAU" to "Audi", "WUA" to "Audi Sport", "TMB" to "Škoda", "VSS" to "Seat/Cupra", "WP0" to "Porsche", "WP1" to "Porsche",
        "WBA" to "BMW", "WBS" to "BMW M", "WBY" to "BMW i", "WMW" to "Mini",
        "WDB" to "Mercedes-Benz", "WDD" to "Mercedes-Benz", "W1K" to "Mercedes-Benz", "W1N" to "Mercedes-Benz", "WDC" to "Mercedes-Benz",
        "W0L" to "Opel", "W0V" to "Opel", "WF0" to "Ford", "WF1" to "Ford",
        "VF1" to "Renault", "VF3" to "Peugeot", "VF7" to "Citroën", "VR3" to "Peugeot", "VR7" to "Citroën", "UU1" to "Dacia",
        "ZFA" to "Fiat", "ZAR" to "Alfa Romeo", "JTD" to "Toyota", "JTE" to "Toyota", "JT1" to "Toyota", "SB1" to "Toyota", "VNK" to "Toyota",
        "JMZ" to "Mazda", "JN1" to "Nissan", "SJN" to "Nissan", "JHM" to "Honda", "KMH" to "Hyundai", "TMA" to "Hyundai", "NLH" to "Hyundai",
        "KNA" to "Kia", "KNE" to "Kia", "U5Y" to "Kia", "YV1" to "Volvo", "SAL" to "Land Rover", "SAJ" to "Jaguar",
        "JS3" to "Suzuki", "TSM" to "Suzuki", "JMB" to "Mitsubishi", "5YJ" to "Tesla", "XP7" to "Tesla", "LRW" to "Tesla",
    )

    private val vwGroup = setOf("Volkswagen", "Volkswagen Nutzfahrzeuge", "Audi", "Audi Sport", "Škoda", "Seat/Cupra")

    /** Marke aus der Fahrgestellnummer, oder null, wenn unbekannt. */
    fun brandOf(vin: String?): String? {
        if (vin == null || vin.length != 17) return null
        return wmi[vin.take(3).uppercase()]
    }

    /** Sollen die VW-Kombi-Werte gelesen werden? */
    fun readVwExtras(profile: BrandProfile, vin: String?): Boolean = when (profile) {
        BrandProfile.GENERIC -> false
        BrandProfile.VW -> true
        // Automatisch: bei VW-Konzern ja; ohne lesbare Fahrgestellnummer probieren (die Antwort wird geprüft)
        BrandProfile.AUTO -> brandOf(vin)?.let { it in vwGroup } ?: VwTests.mayBeVwGroup(vin)
    }

    /** Text für die Einstellungen: was gerade gilt. */
    fun describe(profile: BrandProfile, vin: String?): String {
        val brand = brandOf(vin)
        return when (profile) {
            BrandProfile.AUTO -> when {
                brand != null && readVwExtras(profile, vin) -> "Erkannt: $brand – mit VW-Zusatzwerten"
                brand != null -> "Erkannt: $brand – OBD-Standard"
                else -> "Noch nicht erkannt – Fahrgestellnummer kommt beim Verbinden"
            }
            else -> profile.detail
        }
    }
}
