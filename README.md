# Auto App – OBD2

App für einen VW Golf 7 (Baujahr 2013, 2.0 TDI, Motor CRBC), gebaut mit Kotlin Multiplatform und Compose Multiplatform.
Sie läuft auf iPhone, Android, Windows und Mac und liest Werte über einen ELM327-kompatiblen OBD2-Adapter.
Dazu kommen Tankbuch, Serviceheft, Rechnungen, ABE-Papiere, Parkplatz und ein Abgleich zwischen allen Geräten.

> `CLAUDE_4.md` schlägt Flutter vor. Entschieden wurde für Kotlin Multiplatform. Dieses README beschreibt den aktuellen Stand.

**Aktuelle Version:** 1.2.0 ([Releases](https://github.com/tn082k6/auto-app/releases))

---

## Kurzfassung

| Ich will … | So geht's |
| --- | --- |
| die App aufs iPhone bringen | iPhone per Kabel anschließen, entsperren, `scripts/iphone-install.sh` ausführen |
| wissen, ob die Installation bald abläuft | App → Einstellungen → „Installation gültig bis …“ (Warnung 3 Tage vorher auf der Startseite) |
| den Adapter verbinden | App → Einstellungen → Adapter & Diagnose → „Bluetooth suchen“ → Adapter → „Verbinden“ |
| sehen, warum der Adapter nicht geht | Adapter & Diagnose → Konsole → „kopieren“ und den Text weitergeben |
| eine neue Version veröffentlichen | siehe [Neue Version veröffentlichen](#neue-version-veröffentlichen) |
| dass etwas wieder läuft | siehe [Fehlerhilfe](#fehlerhilfe) |

---

## Was die App kann

**Auto (OBD2, nur lesend)**
- Adapter suchen und verbinden: Bluetooth LE (iPhone, Android), COM-Port (Windows, Mac), WLAN (alle), Demo-Modus
- Live-Werte (Mode 01), nur die, die das Auto unterstützt; Batteriespannung (`ATRV`)
- Fehlercodes (Mode 03) und Motorkontrollleuchte, Fahrgestellnummer (`0902`)
- Konsole für eigene Lese-Befehle, z. B. `ATSH7E0` und danach `22295A`, plus Testknöpfe für VW-Werte
- **Adapter dauerhaft im Auto:** verbindet sich von selbst, sobald das Auto an ist (iPhone auch im Hintergrund), übernimmt
  Batterie, Tank, Kühlwasser, Fehlercodes und – falls das Auto ihn meldet – den Kilometerstand. Beim Abstellen merkt
  sich die App den Parkplatz. Details: [Adapter dauerhaft im Auto](#adapter-dauerhaft-im-auto)

**Reiter**
- **Start:** Kilometerstand, Reichweite, Tank, Verbrauch, Fehler- und Batteriestatus, nächste Erinnerung, Parkplatz
- **Verbrauch:** Tankbuch, Verbrauch Voll-zu-Voll
- **Service:** Serviceheft, Erinnerungen (HU, Reifen …), Fehlercodes vom Auto
- **Tanken:** Spritpreise (mit Tankerkönig-Schlüssel)
- **Rechnungen:** scannen (iPhone-Dokumentenscanner), aus Fotos oder als PDF; sortiert nach Jahr und Kategorie, Suche, Summen
- **ABE:** Anbauteile mit ABE, Gutachten oder Prüfzeichen, Auflagen, Abnahme, Eintragung, Einbau- und Kaufdaten, Scans;
  zeigt, welche Papiere ins Auto gehören

**Sonst**
- **Parkplatz-Karte:** iPhone mit Apple Karten, sonst OpenStreetMap; Vorschau antippen = Vollbild; „Route“ öffnet die Karten-App
- **Kalender** in allen Datumsfeldern (Symbol rechts im Feld), Eintippen geht weiterhin
- **Konto & Abgleich** (Supabase): alle Geräte haben denselben Stand, inklusive Scans
- **Nach Updates suchen:** prüft die GitHub-Releases
- **Animationen:** Seitenwechsel, Leiste unten, Karten, hochzählende Werte, Auto fährt ins Bild, Leuchten bei Verbindung
- Hell/Dunkel, Werte von Hand eintragen (alles, was das Auto nicht liefert)

Die Daten liegen auf dem Gerät (`autoapp.json` und Ordner `belege` im App-Datenordner), mit Konto zusätzlich in Supabase.

---

## Wichtige Regeln

- **Nur lesen.** `ReadOnlyGuard` in `shared/src/commonMain/kotlin/de/autoapp/obd/Elm327.kt` prüft jeden Befehl, bevor er
  zum Adapter geht. Erlaubt: Mode 01, 02, 03, 06, 07, 09, 0A, UDS 19 und 22, AT-Befehle nur für Einstellungen.
  Alles andere wird blockiert, auch in der Konsole. **Fehlercodes löschen (Mode 04) ist gesperrt.** Ein Test prüft,
  dass nur lesende Befehle rausgehen (`AutoConnectTest`).
- **Bluetooth-Kanalsuche** schreibt nur `ATI`/`ATE0`/`ATZ` (Version, Echo aus, Adapter-Neustart – nichts am Auto) und nie in
  Firmware-Update-Dienste der Bluetooth-Chips (TI OAD `F000FFC0`, Nordic DFU). Dort wird höchstens *mitgehört*.
- **Beispielwerte** sind als solche markiert und werden nie hochgeladen.
- **Geheimes nie einchecken:** `supabase.properties` (Supabase-Adresse und Schlüssel) und `iosApp/Config/Local.xcconfig`
  (Apple-Team-ID, Bundle-ID) stehen in `.gitignore`. Eingecheckt sind nur die `.example`-Vorlagen.
  Für Supabase nur den *publishable* Key verwenden, **nie** den `service_role`/secret Key.

---

## iPhone

### Installieren

```bash
scripts/iphone-install.sh
```

Das Skript baut die App (außerhalb des iCloud-Schreibtischs, siehe Fehlerhilfe), spielt sie auf das angeschlossene
iPhone, startet sie und prüft, dass sie ihr erstes Bild zeichnet. Danach zeigt es, bis wann die Installation gilt.
Mehrere iPhones: `DEVICE="Name" scripts/iphone-install.sh`.

Alternativ in Xcode: `iosApp/iosApp.xcodeproj` öffnen, oben das iPhone wählen, ▶.

### Einmalig einrichten

1. `iosApp/Config/Local.xcconfig.example` nach `iosApp/Config/Local.xcconfig` kopieren, eigene Bundle-ID und
   Apple-Team-ID eintragen.
2. In Xcode unter *Settings → Accounts* mit der Apple-ID angemeldet sein.
3. Auf dem iPhone: *Einstellungen → Datenschutz & Sicherheit → Entwicklermodus* an; beim ersten Start
   *Einstellungen → Allgemein → VPN & Geräteverwaltung* dem Entwickler vertrauen.
4. In der App beim Standort **„Immer erlauben“** wählen (für den Parkplatz mit dem Handy in der Tasche).

### Zwei Dinge, die man wissen muss

- **Ohne Debugger starten.** Xcode ▶ startet die App ohne Debugger (geteiltes Schema `iosApp`). Mit angehängtem
  Debugger blieb die App beim Laden weiß bzw. schwarz stehen, bevor ihr eigener Code lief. Debugger nur bei Bedarf:
  *Product → Scheme → Edit Scheme → Run → „Debug executable“*.
- **7-Tage-Grenze.** Mit einem kostenlosen Apple-Konto ist jede Installation nur 7 Tage gültig, danach startet die App
  nicht mehr (sieht aus wie ein Fehler, ist keiner). Die App warnt 3 Tage vorher auf der Startseite; das Datum steht in
  den Einstellungen. Lösung: Skript erneut ausführen. Ganz ohne Grenze nur mit bezahltem Apple-Entwicklerkonto
  (99 €/Jahr, dann TestFlight).
- **Kein Selbst-Update.** Apple erlaubt Apps nur aus App Store, TestFlight oder Xcode. Der Update-Knopf zeigt auf dem
  iPhone nur an, dass es eine neue Version gibt; installiert wird über das Skript oder Xcode.

---

## Adapter

### Welcher Adapter?

- **iPhone:** nur **Bluetooth LE** oder **WLAN**. Klassische Bluetooth-Adapter (SPP) gehen unter iOS nicht.
- **Muss ELM327 sprechen** (wie bei Car Scanner, Torque, EOBD Facile).
- **Dauerhaft im Auto:** einen mit automatischem Schlafmodus nehmen, sonst leert er die Autobatterie.
- **Nur eine App gleichzeitig:** Car Scanner, Carly usw. vorher ganz schließen (wegwischen).
- **Windows:** klassischen Bluetooth-Adapter erst in Windows koppeln (PIN meist `1234`/`0000`), erscheint dann als COM-Port.
- **WLAN-Adapter:** meist Netz „VLINK“, `192.168.0.10`, Port `35000` (Dialog „WLAN-Adapter“).
- **Simulator:** kein Bluetooth, Demo-Modus nutzen. Demo-Werte sind Beispielwerte.

**Carly-Adapter** (`CarlyFBF474`, Bluetooth LE, Kanal `FFE1`, TI-Chip mit OAD-Dienst): Stand 30.11.2026 steht die
Verbindung stabil, das Mithören ist bestätigt, die Befehle kommen an – der Adapter schickt aber kein einziges Byte zurück,
auch nicht auf `ATI`, nicht mit `\r\n` und auch nicht auf den Firmware-Kanälen (`f000ffc1/2`, letzter Test im Auto
mit ausgestecktem Adapter). Er gilt damit als **nicht kompatibel**. Lesezugriffe (Geräteinfo) ließen ihn hängen und werden nicht mehr gemacht. Laut Nutzerberichten
sind manche Carly-Adapter auf die Carly-App beschränkt. Bleibt er stumm, zeigt die App das klar an. **Sicher kompatibel:**
vLinker MC+, OBDLink CX, Vgate iCar Pro BLE (alle Bluetooth LE, ELM327).

### So verbindet die App

Die Bluetooth-Kanäle sind je Hersteller verschieden. Die App kennt die üblichen (vLinker `18F0`, OBDLink/Veepeak `FFF0`,
Klone/Carly `FFE0`, Vgate `E7810A71`), probiert aber jeden Schreibkanal aus:

1. Auf allen Notify-Kanälen mithören, warten bis iOS das bestätigt, dann 2 s Pause (manche Chips brauchen das).
2. Je Kanal, erst ohne, dann mit Schreibbestätigung: `ATI`, `ATE0`, zuletzt `ATZ`; danach `ATI`/`ATE0` mit Zeilenende
   `\r\n` (manche ARM-Adapter). Der Kanal mit Antwort wird genommen, sonst klare Fehlermeldung statt Endlos-Warten.
3. Trennt der Adapter dabei (manche starten bei `ATZ` komplett neu), verbindet die App einmal neu und sucht weiter.
4. Danach Initialisierung ohne Neustart: `ATI` und `ATD` statt `ATZ` (nur wenn `ATI` nichts liefert, doch `ATZ`).

Es wird nie ein Wert per Lesezugriff abgefragt (der Carly-Adapter hing daran). Die Konsole zeigt alle Kanäle, jeden
Versuch, rohe Antworten und wann und warum die Verbindung abreißt.

### Adapter dauerhaft im Auto

Nach der ersten Verbindung merkt sich die App den Adapter (`adapter.json` im Datenordner, nur auf diesem Gerät).
Mit „Automatisch verbinden“ (*Adapter & Diagnose → Adapter im Auto*):

- **Auto an:** App verbindet sich, liest Batterie, Tank, Kühlwasser, Fehlercodes und ggf. den Kilometerstand (PID A6),
  übernimmt Tankinhalt und Kilometerstand (nur wenn größer) und gleicht mit dem Konto ab.
- **Während der Fahrt** mit offener App: Live-Werte, alle 5 Minuten ein Zwischenstand.
- **Zündung aus oder Adapter weg:** Parkplatz und letzte Werte (z. B. Tankstand beim Abstellen) werden gespeichert.
- **iPhone im Hintergrund:** Bluetooth-LE-Hintergrundmodus; der Verbindungswunsch liegt bei iOS, iOS weckt die App.
  App nicht wegwischen. Hat iOS die App nach langer Zeit selbst beendet, verbindet sie sich erst beim nächsten Öffnen.
- Im Hintergrund schickt die App nichts ans Auto, solange sie nur verbunden ist (spart Akku in Handy und Auto).

---

## Fehlerhilfe

| Problem | Ursache | Lösung |
| --- | --- | --- |
| App bleibt auf dem iPhone weiß oder schwarz | Xcode-Debugger hält sie beim Laden fest | Mit `scripts/iphone-install.sh` installieren; in Xcode ▶ (startet ohne Debugger). Xcode-Debug-Sitzung mit ■ beenden |
| App startet nach etwa einer Woche nicht mehr | 7-Tage-Signatur abgelaufen | `scripts/iphone-install.sh` erneut ausführen |
| Update-Knopf findet nichts | Kein neueres Release auf GitHub (Pushen allein reicht nicht) | Release anlegen, siehe unten |
| „Der Adapter antwortet nicht auf ELM327-Befehle“ | Andere App hängt am Adapter, Zündung aus, oder Kanalproblem | Andere OBD-Apps schließen, Zündung an, erneut verbinden; Konsole „kopieren“ und auswerten |
| Adapter taucht nicht auf | Klassisches Bluetooth (iPhone) oder Adapter schläft | BLE-Adapter nehmen; Zündung an |
| Skript: „Startprüfung kam nicht dran“ | iPhone war gesperrt | Entsperren, Skript erneut ausführen |
| Xcode/`xcodebuild`: Codesign-Fehler „detritus“ | Projekt liegt im iCloud-Schreibtisch | Skript nutzen (baut unter `~/Library/Caches/AutoApp-iphone`) |
| Konto: „keine Berechtigung auf dem Server“ (42501) | SQL-Einrichtung fehlt oder alt | `docs/supabase-setup.sql` im Supabase-SQL-Editor ausführen |
| Bestätigungslink öffnet `localhost:3000` | Site-URL in Supabase nicht gesetzt | Harmlos, Bestätigung hat trotzdem geklappt; sonst *Authentication → URL Configuration → Site URL* setzen |
| Konto: Projekt nicht erreichbar | Kostenloses Supabase-Projekt nach 7 Tagen ohne Nutzung pausiert | Im Supabase-Dashboard fortsetzen |

Startmeldungen: Die App schreibt `[AutoApp] …` in die Konsole (Xcode oder
`xcrun devicectl device process launch --console --device <ID> <Bundle-ID>`). Letzte Zeile bei einem normalen Start:
`[AutoApp] Erstes Bild gezeichnet`.

---

## Konto & Sync (Supabase)

Mit einem Konto haben alle Geräte denselben Stand, inklusive Rechnungen und ABE-Scans. Ohne Einrichtung läuft die App nur lokal.

1. Auf [supabase.com](https://supabase.com) ein kostenloses Projekt anlegen (Region z. B. *Central EU (Frankfurt)*).
2. **SQL Editor** → Inhalt von `docs/supabase-setup.sql` einfügen → **Run**. Legt Tabelle `app_state` und privaten
   Speicher `belege` an; jedes Konto sieht nur seine eigenen Daten (Row Level Security).
3. **Project Settings → API**: *Project URL* und *publishable* Key kopieren.
4. `supabase.properties.example` nach `supabase.properties` kopieren und beides eintragen (wird nicht eingecheckt).
5. App neu bauen, in den Einstellungen unter **Konto & Abgleich** Konto erstellen, E-Mail bestätigen, anmelden.

Abgleich: beim Start, nach Änderungen (8 s Ruhe), per Knopf und nach jedem Lesen vom Adapter. Pro Eintrag gewinnt die
neuere Änderung, Gelöschtes bleibt gelöscht. Hell/Dunkel und der gemerkte Adapter bleiben pro Gerät.

---

## Neue Version veröffentlichen

1. Versionsnummer überall erhöhen:
   - `shared/src/commonMain/kotlin/de/autoapp/obd/update/AppInfo.kt` → `VERSION`
   - `shared/build.gradle.kts` → `packageVersion`
   - `androidApp/build.gradle.kts` → `versionName`, `versionCode` (+1)
   - `iosApp/iosApp.xcodeproj/project.pbxproj` → `MARKETING_VERSION`, `CURRENT_PROJECT_VERSION` (+1)
2. Testen (`./gradlew :shared:desktopTest`), committen, pushen.
3. Tag pushen: `git tag vX.Y.Z && git push origin vX.Y.Z`. Der Workflow `.github/workflows/release.yml` legt das
   Release an (falls es fehlt), testet und hängt `AutoApp-android.apk`, `AutoApp-windows.msi` und `AutoApp-mac.dmg` an.
   Danach bietet der Update-Knopf sie zum Download an. Für Konto & Abgleich in den Dateien unter
   *Settings → Secrets → Actions* `SUPABASE_URL` und `SUPABASE_KEY` (publishable) hinterlegen.
   Die APK ist mit einem Debug-Schlüssel signiert; eine selbst gebaute Version vorher deinstallieren.
   Startet der Workflow nach dem Tag-Push nicht, von Hand: `gh workflow run release.yml -f tag=vX.Y.Z`.
   Wer Änderungen an `.github/workflows/` pusht, braucht im GitHub-Zugang das Recht `workflow`
   (`gh auth refresh -h github.com -s workflow`).
4. iPhone: `scripts/iphone-install.sh`.

---

## Entwicklung

### Voraussetzungen

- **JDK 17** (`export JAVA_HOME="$HOME/.jdks/jdk-17.0.21.1+2/Contents/Home"`; das iPhone-Skript sucht es selbst)
- **Xcode** mit iOS-Simulator; mindestens iOS 16.0
- **Android SDK** (optional): `androidApp` wird nur eingebunden, wenn `ANDROID_HOME` oder `sdk.dir` gesetzt ist
- Versionen: Kotlin 2.4, Compose Multiplatform 1.10.3 (letzte mit `iosX64` für Intel-Macs), Ktor 3, Kable 0.46

### Starten und testen

```bash
./gradlew :shared:run                 # Desktop
./gradlew :androidApp:installDebug    # Android (Gerät/Emulator, SDK nötig)
./gradlew :shared:packageMsi          # Windows-Installer (nur auf Windows)
./gradlew :shared:desktopTest         # Tests
```

### Projektaufbau

- `shared/` – gesamter Code; Targets `desktop` (JVM), `iosX64`, `iosArm64`, `iosSimulatorArm64` (Framework `Shared`), Android
- `androidApp/` – Android-Hülle (`MainActivity`, Berechtigungen)
- `iosApp/` – Xcode-Projekt (SwiftUI-Hülle um `MainViewController()`), Schema ohne Debugger, `Config/` für Signatur
- `scripts/iphone-install.sh` – Installation aufs iPhone mit Startprüfung
- `docs/supabase-setup.sql` – Datenbank-Einrichtung

Wichtige Dateien in `shared/src/commonMain/kotlin/de/autoapp/obd/`:

| Datei | Inhalt |
| --- | --- |
| `Elm327.kt` | ELM327-Protokoll, `ReadOnlyGuard` |
| `ObdPids.kt` | PIDs und Parser |
| `ObdController.kt` | Suche, Verbinden, automatisches Verbinden, Auslesen, Abstellen erkennen |
| `AutoConnect.kt` | gemerkter Adapter, Hintergrund-Funktionen (plattformabhängig) |
| `CommonTransports.kt` | WLAN und Demo |
| `App.kt` | Reiter, Seitenwechsel, Übernahme der Adapter-Werte und Parkplatz |
| `data/` | Datenmodell (`AppData`, `Documents`, `Vehicle`), Speicher, Anhänge |
| `sync/` | Supabase-Anbindung und Zusammenführen |
| `update/` | Version, Update-Prüfung, Ablauf der iPhone-Signatur |
| `ui/` | Bildschirme, Komponenten, Animationen (`Motion.kt`), Kalender, Karten |

Plattform-Code: `mobileMain/BleTransport.kt` (Bluetooth LE für iOS und Android),
`iosMain` (Kamera/Scanner, Ortung, Apple Karten, Hintergrund), `desktopMain` (COM-Port, Fenster), `androidMain`.

| Transport | Wo | Code |
| --- | --- | --- |
| Bluetooth LE (Kable) | iOS, Android | `mobileMain` |
| COM-Port (jSerialComm) | Windows, Mac | `desktopMain` |
| WLAN (TCP) | alle | `commonMain` |
| Demo | alle | `commonMain` |

---

## Nächste Schritte

1. **Echten Adapter testen:** Carly bleibt stumm, auch nach allen Versuchen (30.11.2026). Nächster Schritt: einen
   kompatiblen Adapter nehmen (vLinker MC+, OBDLink CX oder Vgate iCar Pro BLE) und damit verbinden und VW-Werte testen.
2. **VW-spezifische Werte testen:** Knöpfe in der Konsole („VW-Werte testen“) stellen die Adresse ein, fragen ab,
   setzen zurück und zeigen ✓/✗ mit Grund. Ergebnisse am Golf noch offen. Die Befehle von Hand:
   - Kilometerstand: `ATSH7E0`, dann `22295A`
   - Tankfüllstand: `ATSH7E0`, dann `222206` (Kombiinstrument: `ATSH714`, dann `222206`)
   - Reichweite: `ATSH714`, dann `222294`
   - Filter für UDS-Antworten: Motor `ATCRA7E8`, Kombiinstrument `ATCRA77E`
   - Verbrauch: nur Luftmasse (`0110`), daraus lässt sich der Verbrauch schätzen
3. **Release-Dateien:** Workflow steht, Release 1.2.0 ist auf GitHub, aber ohne Dateien (30.11.2026): Android scheitert
   schon beim Testen, Windows und Mac beim Bauen. Wird erst angegangen, wenn OBD mit einem echten Adapter läuft.
   Bis dahin meldet der Update-Knopf die neue Version, bietet aber nichts zum Herunterladen an.
4. **Android: klassische Bluetooth-Adapter (SPP)** – viele günstige ELM327 sind kein BLE. Geht nur unter Android, nicht auf dem iPhone.
5. **TestFlight** (braucht bezahltes Apple-Entwicklerkonto): Updates ohne Kabel, keine 7-Tage-Grenze.

### Für später

- **Mitteilungen:** seltene, einfache Meldung auf dem Handy, wenn neue Daten in der App sind (höchstens eine pro Fahrt bzw. Tag).
- **Bild oben:** standardmäßig ein Logo im gezeichneten Stil von `golf_3.png`. Dazu ein hinterlegter KI-Prompt, mit dem man
  ein eigenes Auto im selben Stil erzeugt und einsetzt; das Golf-Bild dient als Beispiel.
