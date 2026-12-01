# Ideen für später

Gesammelt beim Umbau auf das Design „Nachtfahrt“. Nichts davon ist umgesetzt. Grob sortiert nach Aufwand und Nutzen.

## Schnell machbar, großer Effekt

| Idee | Was es bringt | Warum es passt |
| --- | --- | --- |
| **Wartungs-Vorhersage** | „Ölwechsel in ca. 6 Wochen“ statt nur Datum: rechnet aus dem km-Verlauf hoch, wann das nächste Intervall fällig ist | Kilometerstand und Serviceheft sind schon da |
| **Preisalarm Tanken** | Mitteilung, wenn Diesel im Umkreis unter einen Wunschpreis fällt | Tankerkönig-Abfrage und Mitteilungen gibt es schon |
| **Fehlercodes in Klartext** | Schweregrad (fahren ok / bald Werkstatt / sofort anhalten), typische Ursachen, Verlauf | Fehlercodes werden schon gelesen, `DtcText.kt` ist der Anfang |
| **Batterie-Gesundheit** | Ruhespannung über Wochen als Kurve, Warnung bevor die Batterie im Winter aufgibt | Spannung kommt schon über `ATRV` |
| **Meilensteine** | Kleine Feier mit Konfetti bei 130.000 km, 100. Tankung, 1 Jahr Fahrtenbuch | Macht Laune, kostet wenig |

## Mittel

| Idee | Was es bringt |
| --- | --- |
| **Live-Cockpit** | Vollbild im Querformat für die Handyhalterung: große Rundinstrumente für Ladedruck, Öl, Kühlwasser, Momentanverbrauch – im Stil des Tank-Rings |
| **Fahrstil-Bewertung** | Eco-Punkte pro Fahrt (Beschleunigen, Drehzahl, Leerlauf) und ein Trend über die Wochen |
| **Fahrt auf der Karte** | Strecke einer Fahrt als Linie, eingefärbt nach Tempo oder Verbrauch |
| **Rußfilter-Verlauf** | Diagramm der Beladung und Reinigungen, Hinweis „mal wieder Autobahn fahren“ |
| **Kosten-Donut und Prognose** | Kosten pro Kategorie als Ring, Hochrechnung aufs Jahr, Vergleich mit dem Vorjahr |
| **Parkuhr** | Parkzeit mit Erinnerung, dazu Foto vom Stellplatz oder Parkhaus-Etage |
| **Jahresrückblick** | „Mein Golf 2026“ wie Spotify Wrapped: km, Liter, Kosten, längste Fahrt – als Bild zum Teilen |

## Groß

| Idee | Was es bringt | Hinweis |
| --- | --- | --- |
| **Live Activity / Dynamic Island** (iPhone) | Laufende Fahrt, „Rußfilter reinigt – nicht abstellen“, Parkzeit direkt auf dem Sperrbildschirm | Braucht Swift-Code neben Compose, wie das bestehende Widget |
| **Widgets im neuen Look** | Reichweiten-Ring und Parkplatz auf dem Homescreen | Widget gibt es schon, nur das Aussehen ändern |
| **Mehrere Autos (Garage)** | Auf der Startseite zwischen Autos wischen, jedes mit eigenem Bild auf dem Drehteller | Datenmodell muss pro Auto getrennt werden |
| **Apple Watch** | Reichweite und Parkplatz am Handgelenk | Eigenes Ziel im Xcode-Projekt |
| **Siri / Kurzbefehle** | „Wo steht mein Auto?“, „Wie weit komme ich noch?“ | App Intents in Swift |

## Design – nächste Ausbaustufe

- **Echter Glas-Blur** hinter der Leiste unten und hinter Dialogen (z. B. mit der Bibliothek *Haze*), statt nur halbdurchsichtig
- **Drehteller zum Anfassen:** eigenes Auto aus mehreren Winkeln, per Wischen drehen
- **Gemeinsame Übergänge:** Karte auf der Startseite verwandelt sich beim Antippen in die Detailseite
- **Ziehen zum Aktualisieren** mit kleiner Tacho-Animation
- **App-Icon** im neuen Indigo-Violett-Look
