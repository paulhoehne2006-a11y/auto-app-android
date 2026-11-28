# Golf App – Übergabe für Claude Code

Stand: 28.11.2026. Diese Datei fasst alles zusammen, was bisher zur App überlegt und entworfen wurde.
Bisher gibt es **keinen fertigen Code**, nur Machbarkeit, Design und Funktionsliste.

## Ziel

Eine eigene App, die den Zustand meines Autos zeigt (Kilometerstand, Reichweite, Tank, Verbrauch, Service, Parkplatz, Tankpreise).
Sie soll auf **iPhone, Mac und Windows** laufen.

## Das Auto und die Hardware

- **Auto:** VW Golf 7, Baujahr 2013, 2.0 TDI (Motor CRBC), Schaltgetriebe
- **Rechner:** Mac (macOS, Intel x64)
- **Adapter vorhanden:** Carly (OBD). Noch nicht getestet, ob er mit fremden Apps im ELM327-Modus funktioniert.
  Test: App „Car Scanner“ auf dem iPhone, per Bluetooth verbinden, Werte ablesen.
- **Falls Carly nicht geht:** Vgate iCar Pro 2S (Bluetooth LE) oder vLinker MC+.
  Ein WLAN-Adapter (z. B. Vgate iCar 2 WiFi) geht auch: meist WLAN „VLINK“, TCP `192.168.0.10:35000`.

## Plattform-Entscheidung (Vorschlag)

- **Flutter** mit einem gemeinsamen Code für iOS, macOS und Windows.
- Bluetooth LE über das Paket **`universal_ble`** (unterstützt iOS, macOS und Windows).
- Alternativ WLAN-Adapter per TCP-Socket, das geht auf allen drei Systemen ohne Bluetooth-Paket.
- iPhone und Mac werden auf dem Mac gebaut (Xcode nötig). **Die Windows-Version muss auf einem Windows-PC gebaut werden**, Flutter baut Windows nicht vom Mac aus.
- iPhone: Mit kostenlosem Apple-Konto läuft die App nur 7 Tage, dann neu aufspielen. Mit dem Apple Developer Program (99 USD/Jahr) ein Jahr, plus TestFlight für automatische Updates.
- Ein Web-App-Ansatz scheidet fürs iPhone aus: Safari unterstützt kein Web Bluetooth.

## Wichtige Regeln

- **Nur lesen.** Keine Schreib-, Codier- oder Löschbefehle ans Auto senden (auch keine Fehlercodes löschen ohne ausdrückliche Bestätigung).
- Eigenes Premium-Design, **kein BMW-Logo und keine BMW-Originaloptik**.
- Werte, die das Auto nicht liefert, kann man von Hand eintragen. Die App muss ohne Adapter sinnvoll funktionieren.
- Beispielwerte im Entwurf klar als Beispiel kennzeichnen.

## Was das Auto (2013) wahrscheinlich liefert

Quelle: OBDb, github.com/OBDb/Volkswagen-Golf (CC BY-SA 4.0). Alles am echten Auto testen.

| Wert | Abfrage | Stand für 2013 |
| --- | --- | --- |
| Drehzahl, Tempo, Kühlwasser | `010C`, `010D`, `0105` | Standard, sollte gehen |
| Batteriespannung | `ATRV` | geht am Adapter |
| Fehlercodes | `0101`, `03` | Standard |
| Tankfüllstand | `012F` | erst ab 2015 belegt, für 2013 unsicher |
| Tank (VW-spezifisch) | `222206` an Motor `7E0` oder Kombiinstrument `714` | nur von anderen VW-Modellen bekannt |
| Kilometerstand | `22295A` an `7E0` | für 2014–2019 belegt, 2013 als nicht unterstützt gelistet |
| Reichweite | `222294` an `714` | für 2013 als nicht unterstützt gelistet |
| Verbrauch | `015E` / `22113F` | nur 2015 belegt; 2013 hat Luftmasse (MAF), daraus schätzen |
| Serviceintervall | – | keine verlässliche Abfrage gefunden, von Hand eintragen |

Init-Folge für ELM327: `ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0`, `0100`. Für UDS-Abfragen Header setzen: Motor `ATSH7E0` / `ATCRA7E8`, Kombiinstrument `ATSH714` / Antwort `77E`.

## Tankpreise

- **Tankerkönig-API** `list.php` mit `lat`, `lng`, `rad` (max. 25), `type` (`e5`, `e10`, `diesel`, `all`), `sort`, `apikey`.
- Höchstens 1 Abfrage pro Minute, nur auf Nutzeraktion. Quellenangabe nach CC BY 4.0 anzeigen. Ergebnisse nicht eigenmächtig filtern.
- Am 27.11.2026 war die Registrierung für neue API-Schlüssel wegen Wartung pausiert.

## Design

Entwurf in Claude Design: https://claude.ai/artifact/RDYJ65Skg3aQN7Y13mS7Xe
Bild vom Auto (freigestellt): `golf.png` in diesem Ordner.

**Dunkles Design (Startseite, Verbrauch)**
- Hintergrund `#090D12`, Karten `#121922`, Rahmen `#202B36`, Leiste unten `#0E141B`
- Text `#F3F6F9`, gedämpft `#9FADBC`, Akzent `#7CCBF5`
- Schrift: Manrope

**Helles Design („Cockpit“)**
- Hintergrund `#EEF1F4`, Karten weiß mit Rahmen `#DDE3E9`
- Text `#101418`, gedämpft `#52606D`, Akzent `#0B62B0`

**Bildschirme**
1. **Start:** „Mein Golf“, Autobild mit Knopf „Foto ändern“, Kilometerstand, Reichweite, Tank (z. B. 31 von 50 l), Ø-Verbrauch mit Link zu Details, Karte mit Parkplatz und „Zum Auto“.
2. **Verbrauch:** „+ Tankung“, Zeitraum 3/6/12 Monate, Balkendiagramm Verbrauch pro Monat, Kacheln (km, Spritkosten, Kosten pro 100 km), Liniendiagramm Kosten.
3. **Service:** vom Auto gemeldet (Fehler) und eigenes Serviceheft (z. B. Luftfilter mit Datum und km).
4. **Tanken:** Karte mit aktuellen Preisen.
- Leiste unten: Start, Verbrauch, Service, Tanken.
- Hell und dunkel in den Einstellungen wählbar.

## Funktionsliste

Volle Liste mit Status und Machbarkeit: https://claude.ai/artifact/7Yz3NaMbUD4rBttxkZQPZz

| Funktion | Machbarkeit | Bereich |
| --- | --- | --- |
| Hochwertiges Design | Einfach | Allgemein |
| Dunkel und Hell wählbar | Einfach | Allgemein |
| Werte automatisch aktualisieren (bei verbundenem Adapter) | Testen | Allgemein |
| App automatisch aktualisieren (TestFlight, Apple-Konto nötig) | Aufwendig | Allgemein |
| Läuft auf iPhone, Mac und Windows | Aufwendig | Allgemein |
| Foto vom Auto | Einfach | Start |
| Kilometerstand (sonst eintippen) | Testen | Start |
| Restreichweite (aus Tank und Verbrauch schätzen) | Testen | Start |
| Parkplatz speichern und hinfinden (per Knopf, GPS) | Einfach | Start |
| Parkplatz automatisch speichern (wenn Motor aus) | Aufwendig | Start |
| Tank-Ring auch im dunklen Design | Einfach | Start |
| Status: Fehler und Batterie | Testen | Start |
| Letzte Fahrt | Aufwendig | Start |
| Diesel in der Nähe | Einfach | Start |
| Verbrauch mit Diagrammen (aus Tankungen) | Einfach | Verbrauch |
| Tankung eintragen (Liter, Preis, km) | Einfach | Verbrauch |
| Live-Verbrauch aus dem Auto | Testen | Verbrauch |
| Kostenübersicht (Sprit, Service, Versicherung, Steuer) | Einfach | Verbrauch |
| Service-Anzeige vom Auto | Testen | Service |
| Eigenes Serviceheft | Einfach | Service |
| Erinnerungen (HU, Reifen, Versicherung) | Einfach | Service |
| Digitales Handschuhfach (Rechnungen fotografieren) | Einfach | Service |
| Dieselpartikelfilter-Anzeige | Testen | Service |
| Tankpreise auf der Karte | Einfach | Tanken |
| Widget auf dem Sperrbildschirm (Reichweite, Parkplatz) | Aufwendig | Widget |

## Vorgeschlagene Reihenfolge

1. Flutter installieren, Projekt für iOS, macOS und Windows anlegen.
2. Bildschirme mit Beispielwerten und manueller Eingabe bauen (Start, Verbrauch, Service, Tanken), hell und dunkel.
3. Daten lokal speichern (Tankungen, Serviceheft, Parkplatz, Foto).
4. Adapter anbinden: erst nur verbinden und `ATRV`, `010C`, `010D` lesen, dann die unsicheren VW-Werte testen.
5. Tankpreise mit Tankerkönig-Schlüssel.
6. Erst danach Extras: Widget, automatischer Parkplatz, Updates über TestFlight.

## Offene Punkte

- Funktioniert der Carly-Adapter mit Car Scanner? Name des Adapters und Werte notieren.
- Welche der unsicheren Werte (Tank, km, Reichweite) liefert mein Auto wirklich?
- Tankerkönig-API-Schlüssel besorgen.
- Apple Developer Program ja oder nein?
- Steht für die Windows-Version ein Windows-PC zum Bauen bereit?
