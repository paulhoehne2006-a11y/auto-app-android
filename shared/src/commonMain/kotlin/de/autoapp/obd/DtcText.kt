package de.autoapp.obd

/** Fehlercodes in Klartext, mit Einschätzung, wie dringend es ist. */
object DtcText {
    enum class Urgency(val label: String) { LOW("beobachten"), MEDIUM("bald in die Werkstatt"), HIGH("zeitnah prüfen lassen") }

    data class Info(val code: String, val text: String, val urgency: Urgency)

    private val known: Map<String, Pair<String, Urgency>> = mapOf(
        // Luft- und Kraftstoffmessung
        "P0100" to ("Luftmassenmesser: Stromkreis gestört" to Urgency.MEDIUM),
        "P0101" to ("Luftmassenmesser: Messwert unplausibel" to Urgency.MEDIUM),
        "P0102" to ("Luftmassenmesser: Signal zu niedrig" to Urgency.MEDIUM),
        "P0103" to ("Luftmassenmesser: Signal zu hoch" to Urgency.MEDIUM),
        "P0105" to ("Saugrohrdruck-Sensor: Stromkreis gestört" to Urgency.MEDIUM),
        "P0106" to ("Saugrohrdruck-Sensor: Messwert unplausibel" to Urgency.MEDIUM),
        "P0110" to ("Ansauglufttemperatur-Sensor: Stromkreis gestört" to Urgency.LOW),
        "P0112" to ("Ansauglufttemperatur-Sensor: Signal zu niedrig" to Urgency.LOW),
        "P0113" to ("Ansauglufttemperatur-Sensor: Signal zu hoch" to Urgency.LOW),
        "P0115" to ("Kühlmitteltemperatur-Sensor: Stromkreis gestört" to Urgency.MEDIUM),
        "P0116" to ("Kühlmitteltemperatur-Sensor: Messwert unplausibel" to Urgency.MEDIUM),
        "P0117" to ("Kühlmitteltemperatur-Sensor: Signal zu niedrig" to Urgency.MEDIUM),
        "P0118" to ("Kühlmitteltemperatur-Sensor: Signal zu hoch" to Urgency.MEDIUM),
        "P0128" to ("Kühlmittel wird nicht warm genug – Thermostat klemmt offen?" to Urgency.MEDIUM),
        "P0130" to ("Lambdasonde vorn: Stromkreis gestört" to Urgency.MEDIUM),
        "P0170" to ("Gemischaufbereitung: Fehlfunktion" to Urgency.MEDIUM),
        "P0171" to ("Gemisch zu mager (Falschluft?)" to Urgency.MEDIUM),
        "P0172" to ("Gemisch zu fett" to Urgency.MEDIUM),
        "P0087" to ("Kraftstoffdruck im Rail zu niedrig (Filter, Pumpe?)" to Urgency.HIGH),
        "P0088" to ("Kraftstoffdruck im Rail zu hoch" to Urgency.HIGH),
        "P0089" to ("Kraftstoffdruckregler: Fehlfunktion" to Urgency.HIGH),
        "P0090" to ("Kraftstoff-Zumessventil: Stromkreis gestört" to Urgency.HIGH),
        "P0093" to ("Großes Kraftstoffleck erkannt" to Urgency.HIGH),
        "P0190" to ("Raildruck-Sensor: Stromkreis gestört" to Urgency.HIGH),
        "P0191" to ("Raildruck-Sensor: Messwert unplausibel" to Urgency.HIGH),
        "P0192" to ("Raildruck-Sensor: Signal zu niedrig" to Urgency.HIGH),
        "P0193" to ("Raildruck-Sensor: Signal zu hoch" to Urgency.HIGH),
        // Einspritzung
        "P0200" to ("Einspritzdüsen: Stromkreis gestört" to Urgency.HIGH),
        "P0201" to ("Einspritzdüse Zylinder 1: Stromkreis gestört" to Urgency.HIGH),
        "P0202" to ("Einspritzdüse Zylinder 2: Stromkreis gestört" to Urgency.HIGH),
        "P0203" to ("Einspritzdüse Zylinder 3: Stromkreis gestört" to Urgency.HIGH),
        "P0204" to ("Einspritzdüse Zylinder 4: Stromkreis gestört" to Urgency.HIGH),
        "P0234" to ("Ladedruck zu hoch (Overboost)" to Urgency.HIGH),
        "P0235" to ("Ladedruck-Sensor: Stromkreis gestört" to Urgency.MEDIUM),
        "P0236" to ("Ladedruck-Sensor: Messwert unplausibel" to Urgency.MEDIUM),
        "P0299" to ("Ladedruck zu niedrig (Unterladung – Schlauch, Turbo, Steller?)" to Urgency.MEDIUM),
        // Zündung / Glühanlage
        "P0300" to ("Verbrennungsaussetzer erkannt" to Urgency.HIGH),
        "P0301" to ("Verbrennungsaussetzer Zylinder 1" to Urgency.HIGH),
        "P0302" to ("Verbrennungsaussetzer Zylinder 2" to Urgency.HIGH),
        "P0303" to ("Verbrennungsaussetzer Zylinder 3" to Urgency.HIGH),
        "P0304" to ("Verbrennungsaussetzer Zylinder 4" to Urgency.HIGH),
        "P0335" to ("Kurbelwellen-Sensor: Stromkreis gestört" to Urgency.HIGH),
        "P0336" to ("Kurbelwellen-Sensor: Signal unplausibel" to Urgency.HIGH),
        "P0340" to ("Nockenwellen-Sensor: Stromkreis gestört" to Urgency.HIGH),
        "P0341" to ("Nockenwellen-Sensor: Signal unplausibel" to Urgency.HIGH),
        "P0380" to ("Glühkerzen: Stromkreis gestört (Kaltstart schlechter)" to Urgency.MEDIUM),
        "P0381" to ("Glühkontrollleuchte: Stromkreis gestört" to Urgency.LOW),
        "P0670" to ("Glühzeitsteuergerät: Stromkreis gestört" to Urgency.MEDIUM),
        "P0671" to ("Glühkerze Zylinder 1: Stromkreis gestört" to Urgency.MEDIUM),
        "P0672" to ("Glühkerze Zylinder 2: Stromkreis gestört" to Urgency.MEDIUM),
        "P0673" to ("Glühkerze Zylinder 3: Stromkreis gestört" to Urgency.MEDIUM),
        "P0674" to ("Glühkerze Zylinder 4: Stromkreis gestört" to Urgency.MEDIUM),
        // Abgas
        "P0400" to ("Abgasrückführung (AGR): Durchfluss fehlerhaft" to Urgency.MEDIUM),
        "P0401" to ("Abgasrückführung: Durchfluss zu gering (verrußt?)" to Urgency.MEDIUM),
        "P0402" to ("Abgasrückführung: Durchfluss zu hoch" to Urgency.MEDIUM),
        "P0403" to ("AGR-Ventil: Stromkreis gestört" to Urgency.MEDIUM),
        "P0404" to ("AGR-Ventil: Bereich/Funktion" to Urgency.MEDIUM),
        "P0405" to ("AGR-Positionssensor: Signal zu niedrig" to Urgency.MEDIUM),
        "P0406" to ("AGR-Positionssensor: Signal zu hoch" to Urgency.MEDIUM),
        "P0420" to ("Katalysator: Wirkung zu gering" to Urgency.MEDIUM),
        "P0470" to ("Abgasdruck-Sensor: Stromkreis gestört" to Urgency.MEDIUM),
        "P0471" to ("Abgasdruck-Sensor: Messwert unplausibel" to Urgency.MEDIUM),
        "P0544" to ("Abgastemperatur-Sensor 1: Stromkreis gestört" to Urgency.MEDIUM),
        "P0545" to ("Abgastemperatur-Sensor 1: Signal zu niedrig" to Urgency.MEDIUM),
        "P0546" to ("Abgastemperatur-Sensor 1: Signal zu hoch" to Urgency.MEDIUM),
        // Tempo, Leerlauf, Spannung
        "P0500" to ("Geschwindigkeitssignal: Fehlfunktion" to Urgency.MEDIUM),
        "P0501" to ("Geschwindigkeitssignal unplausibel" to Urgency.MEDIUM),
        "P0504" to ("Bremslichtschalter: Signale unplausibel" to Urgency.MEDIUM),
        "P0506" to ("Leerlaufdrehzahl zu niedrig" to Urgency.LOW),
        "P0507" to ("Leerlaufdrehzahl zu hoch" to Urgency.LOW),
        "P0560" to ("Bordspannung: Fehlfunktion" to Urgency.MEDIUM),
        "P0562" to ("Bordspannung zu niedrig (Batterie/Lichtmaschine)" to Urgency.MEDIUM),
        "P0563" to ("Bordspannung zu hoch (Laderegler?)" to Urgency.HIGH),
        "P0571" to ("Bremslichtschalter: Stromkreis gestört" to Urgency.MEDIUM),
        // Steuergerät
        "P0600" to ("Datenbus-Verbindung: Fehlfunktion" to Urgency.MEDIUM),
        "P0601" to ("Motorsteuergerät: Speicherfehler" to Urgency.HIGH),
        "P0606" to ("Motorsteuergerät: Prozessorfehler" to Urgency.HIGH),
        "P0627" to ("Kraftstoffpumpe: Stromkreis gestört" to Urgency.HIGH),
        // Getriebe
        "P0700" to ("Getriebesteuerung meldet einen Fehler" to Urgency.MEDIUM),
        "P0705" to ("Wählhebel-Sensor: Fehlfunktion" to Urgency.MEDIUM),
        "P0715" to ("Getriebe-Eingangsdrehzahl-Sensor: Fehlfunktion" to Urgency.MEDIUM),
        "P0720" to ("Getriebe-Ausgangsdrehzahl-Sensor: Fehlfunktion" to Urgency.MEDIUM),
        // Diesel: Rußfilter, Turbo, AGR, Ansaugklappen
        "P2002" to ("Rußfilter: Wirkung zu gering" to Urgency.HIGH),
        "P2004" to ("Saugrohrklappe klemmt offen" to Urgency.MEDIUM),
        "P2008" to ("Saugrohrklappen-Steller: Stromkreis gestört" to Urgency.MEDIUM),
        "P2015" to ("Saugrohrklappe: Positionssensor unplausibel" to Urgency.MEDIUM),
        "P2031" to ("Abgastemperatur-Sensor 2: Stromkreis gestört" to Urgency.MEDIUM),
        "P2032" to ("Abgastemperatur-Sensor 2: Signal zu niedrig" to Urgency.MEDIUM),
        "P2033" to ("Abgastemperatur-Sensor 2: Signal zu hoch" to Urgency.MEDIUM),
        "P2080" to ("Abgastemperatur-Sensor 1: Messwert unplausibel" to Urgency.MEDIUM),
        "P2085" to ("Abgastemperatur-Sensor 2: Messwert unplausibel" to Urgency.MEDIUM),
        "P2100" to ("Drosselklappen-Steller: Stromkreis gestört" to Urgency.MEDIUM),
        "P2122" to ("Gaspedal-Sensor 1: Signal zu niedrig" to Urgency.HIGH),
        "P2127" to ("Gaspedal-Sensor 2: Signal zu niedrig" to Urgency.HIGH),
        "P2138" to ("Gaspedal-Sensoren: Signale unplausibel" to Urgency.HIGH),
        "P2263" to ("Ladedruck-System: Leistung zu gering (Turbo, Schlauch?)" to Urgency.MEDIUM),
        "P2279" to ("Falschluft im Ansaugsystem" to Urgency.MEDIUM),
        "P2425" to ("AGR-Kühlerventil: Stromkreis gestört" to Urgency.MEDIUM),
        "P2452" to ("Rußfilter-Differenzdrucksensor: Stromkreis gestört" to Urgency.HIGH),
        "P2453" to ("Rußfilter-Differenzdrucksensor: Messwert unplausibel" to Urgency.HIGH),
        "P2454" to ("Rußfilter-Differenzdrucksensor: Signal zu niedrig" to Urgency.HIGH),
        "P2455" to ("Rußfilter-Differenzdrucksensor: Signal zu hoch" to Urgency.HIGH),
        "P2458" to ("Rußfilter-Reinigung: Dauer überschritten" to Urgency.HIGH),
        "P2459" to ("Rußfilter-Reinigung: zu oft (viel Kurzstrecke?)" to Urgency.MEDIUM),
        "P2463" to ("Rußfilter: zu viel Ruß – längere Autobahnfahrt oder Werkstatt" to Urgency.HIGH),
        "P2563" to ("Turbo-Ladedrucksteller: Positionssensor unplausibel" to Urgency.MEDIUM),
        "P2564" to ("Turbo-Ladedrucksteller: Signal zu niedrig" to Urgency.MEDIUM),
        "P2565" to ("Turbo-Ladedrucksteller: Signal zu hoch" to Urgency.MEDIUM),
        "P242F" to ("Rußfilter: Aschebeladung zu hoch – Filter tauschen" to Urgency.HIGH),
        "P244A" to ("Rußfilter-Differenzdruck zu niedrig (Filter oder Schlauch?)" to Urgency.HIGH),
        "P244B" to ("Rußfilter-Differenzdruck zu hoch (verstopft)" to Urgency.HIGH),
        "P20EE" to ("SCR-Katalysator: Wirkung zu gering (AdBlue)" to Urgency.MEDIUM),
        "P0480" to ("Kühlerlüfter: Stromkreis gestört" to Urgency.HIGH),
        "P0520" to ("Öldruck-Sensor/Schalter: Stromkreis gestört" to Urgency.HIGH),
        "P0524" to ("Öldruck zu niedrig – Motor abstellen, Öl prüfen" to Urgency.HIGH),
        "P0016" to ("Kurbelwelle/Nockenwelle: Zuordnung unplausibel (Zahnriemen?)" to Urgency.HIGH),
        "P0045" to ("Turbo-Ladedrucksteller: Stromkreis gestört" to Urgency.MEDIUM),
        "P0068" to ("Saugrohrdruck/Luftmasse: unplausibel (Falschluft?)" to Urgency.MEDIUM),
    )

    /** Grobe Einordnung nach dem Aufbau des Codes, wenn er nicht in der Liste steht. */
    private fun category(code: String): String {
        val c = code.uppercase()
        if (c.length != 5) return "Unbekannter Fehlercode"
        val system = when (c[0]) {
            'P' -> "Motor/Getriebe"
            'C' -> "Fahrwerk (ABS, ESP, Lenkung)"
            'B' -> "Karosserie (Airbag, Komfort, Licht)"
            'U' -> "Datenbus/Kommunikation zwischen Steuergeräten"
            else -> "Unbekannt"
        }
        if (c[0] != 'P') return "$system – Hersteller-Code"
        val maker = c[1] == '1' || c[1] == '3'
        val area = when (c[2]) {
            '0', '1', '2' -> "Luft-/Kraftstoffversorgung und Einspritzung"
            '3' -> "Zündung bzw. Glühanlage, Aussetzer"
            '4' -> "Abgasreinigung (AGR, Katalysator, Rußfilter)"
            '5' -> "Tempo, Leerlauf, Bordspannung"
            '6' -> "Steuergerät und Ausgänge"
            '7', '8', '9' -> "Getriebe"
            'A', 'B', 'C' -> "Hybrid-/Elektroantrieb"
            else -> "Motor"
        }
        return "$area" + if (maker) " (Hersteller-Code)" else ""
    }

    fun describe(code: String, milOn: Boolean? = null): Info {
        val k = known[code.uppercase()]
        val urgency = when {
            k != null -> k.second
            milOn == true -> Urgency.MEDIUM
            code.startsWith("U") -> Urgency.MEDIUM
            else -> Urgency.LOW
        }
        return Info(code.uppercase(), k?.first ?: category(code), urgency)
    }
}
