# Auto App – OBD2

App für einen VW Golf 7 (Baujahr 2013, 2.0 TDI, Motor CRBC), gebaut mit Kotlin Multiplatform und Compose Multiplatform.
Sie läuft auf iPhone, Android, Windows und Mac und liest Werte über einen ELM327-kompatiblen OBD2-Adapter.
Dazu kommen Tankbuch, Serviceheft, Rechnungen, ABE-Papiere, Parkplatz und ein Abgleich zwischen allen Geräten.

> `CLAUDE_4.md` schlägt Flutter vor. Entschieden wurde für Kotlin Multiplatform. Dieses README beschreibt den aktuellen Stand.

**Aktuelle Version:** 1.3.2 ([Releases](https://github.com/tn082k6/auto-app/releases))

### 📱 Android: [App herunterladen (AutoApp-android.apk)](https://github.com/tn082k6/auto-app/releases/latest/download/AutoApp-android.apk)

Link auf dem Android-Handy antippen → Datei öffnen → „Installieren“. Beim ersten Mal fragt Android, ob der Browser Apps
installieren darf: erlauben. Der Link zeigt immer auf die neueste Version.

---

## Kurzfassung

| Ich will … | So geht's |
| --- | --- |
| die App auf Android bringen | [AutoApp-android.apk](https://github.com/tn082k6/auto-app/releases/latest/download/AutoApp-android.apk) auf dem Handy öffnen und installieren |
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
- **Tanken:** Spritpreise (mit Tankerkönig-Schlüssel)
- **Service** – oben umschaltbar zwischen drei Bereichen:
- **Service:** Serviceheft, Erinnerungen (HU, Reifen …), Fehlercodes vom Auto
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

**Carly-Adapter** (`CarlyFBF474`, Bluetooth LE, Kanal `FFE1`, ELM327 v1.4): **läuft** (30.11.2026). Mit der
Bluetooth-Bibliothek Kable kamen auf dem iPhone nie Antworten an (auch Lesezugriffe hingen), obwohl Car Scanner sofort
„ELM327 v1.4“ bekam. Seitdem nutzt die App auf dem iPhone Apples CoreBluetooth direkt (`IosBleTransport.kt`); Android bleibt
bei Kable. Der Carly kennt `ATAR` nicht („ERROR 1002“), deshalb setzt die App nach VW-Tests mit `ATD` zurück.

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

**Konto verwalten** (Einstellungen → Konto & Abgleich): Name ändern, Passwort ändern, „Passwort vergessen?“ (Code per
E-Mail, dann neues Passwort in der App) und „Konto löschen“ (Belege, Stand und Konto auf dem Server, endgültig; die Daten
auf dem Gerät bleiben). Dafür einmal die neueste `docs/supabase-setup.sql` ausführen (Funktion `delete_own_account`) und
unter *Authentication → Emails → Templates → Reset Password* `{{ .Token }}` in den Text aufnehmen.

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
   Die APK wird mit `androidApp/autoapp.keystore` signiert (nicht im Repo). Damit GitHub denselben Schlüssel nutzt:
   `base64 -i androidApp/autoapp.keystore | pbcopy` und unter *Settings → Secrets → Actions* als
   `ANDROID_KEYSTORE_BASE64` einfügen. Ohne das Secret signiert GitHub mit einem Zufallsschlüssel – dann lässt sich
   eine vorhandene Installation nicht aktualisieren (vorher deinstallieren).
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

1. **Live-Werte mit dem Carly prüfen** (Verbindung steht seit 30.11.2026, Spannung und Mode 01 kommen an).
2. **VW-spezifische Werte testen:** Knöpfe in der Konsole („VW-Werte testen“) stellen die Adresse ein, fragen ab,
   setzen zurück und zeigen ✓/✗ mit Grund. Am Golf (MQB, EA288) liefern alle vier Kennungen `7F 22 31`
   (nicht unterstützt) – die richtigen Kennungen müssen noch gefunden werden. Die Befehle von Hand:
   - Kilometerstand: `ATSH7E0`, dann `22295A`
   - Tankfüllstand: `ATSH7E0`, dann `222206` (Kombiinstrument: `ATSH714`, dann `222206`)
   - Reichweite: `ATSH714`, dann `222294`
   - Filter für UDS-Antworten: Motor `ATCRA7E8`, Kombiinstrument `ATCRA77E`
   - Verbrauch: nur Luftmasse (`0110`), daraus lässt sich der Verbrauch schätzen
3. **Release-Dateien:** Workflow steht, Release 1.2.0 ist auf GitHub, aber ohne Dateien (30.11.2026): Android scheitert
   schon beim Testen, Windows und Mac beim Bauen. Wird erst angegangen, wenn OBD mit einem echten Adapter läuft.
   Bis dahin meldet der Update-Knopf die neue Version, bietet aber nichts zum Herunterladen an.
4. ~~Android: klassische Bluetooth-Adapter (SPP)~~ – seit 1.4.0 drin (siehe unten), mit echtem Adapter noch zu prüfen.
5. **TestFlight** (braucht bezahltes Apple-Entwicklerkonto): Updates ohne Kabel, keine 7-Tage-Grenze.

### Neu in 1.4.0: Android kann jetzt alles (noch auf echten Geräten zu prüfen)

- **Klassisches Bluetooth (SPP)** für günstige ELM327-Adapter: gekoppelte Geräte erscheinen sofort in der Suche, neue während der
  Suche; beim ersten Verbinden fragt Android nach der PIN (meist `1234`). Code: `androidMain/ClassicBluetooth.android.kt`.
- **Im Hintergrund bereit:** Mit „Automatisch verbinden“ hält ein Vordergrund-Dienst (`AutoService`) die App wach – ruhige,
  dauerhafte Mitteilung „Wartet aufs Auto“ / „Fahrt läuft“. Laufende Ortung während der Fahrt (GPS), Adresse für Fahrtenbuch und Parkplatz.
- **Rechnungen scannen** mit dem Dokumentenscanner von Google (Kanten, gerade rücken, mehrere Seiten) und **Texterkennung**
  (Betrag, Datum, Werkstatt automatisch) – beides auf dem Gerät über die Play-Dienste.
- **PDF und Bilder öffnen / Fahrtenbuch teilen** über andere Apps (FileProvider).
- **Widget** für den Homescreen: Reichweite, Tank, Parkplatz bzw. „Unterwegs seit …“.
- **Randlos** mit passender Statusleiste, kein weißes Aufblitzen beim Start, neues App-Icon im DocFlow-Stil, Vorhersage-Zurück-Geste.
- **Spritpreise freischalten:** Ohne eingebauten Schlüssel zeigt „Tanken“ eine Karte zum Einfügen eines kostenlosen Tankerkönig-Schlüssels.
- **Ziehen zum Aktualisieren** auf der Startseite (Fehlercodes neu lesen, Konto abgleichen). Golf-Bild ist jetzt Standard oben.
- **Update-Quelle für Forks:** `-PupdateRepo=besitzer/name` beim Bauen, dann prüft der Update-Knopf dessen Releases.

### Neu in 1.3 (noch im Auto zu prüfen)

- **Mitteilungen** (Einstellungen → Mitteilungen): höchstens eine nach dem Abstellen (Ort, km, Tank, Reichweite, frühestens alle 30 min),
  eine beim erkannten Tanken und einmal bei unter 60 km Reichweite. Lokal auf dem Handy, kein Server.
- **Fahrzeugauswahl** (Einstellungen → Fahrzeug): Automatisch (Marke aus der Fahrgestellnummer), Allgemein (nur OBD-Standard)
  oder VW-Konzern (dazu km-Stand und Tank aus dem Kombi). Code: `VehicleProfiles.kt`.
- **Leistung messen** (Startseite): PS und Drehmoment aus einem Lauf im 3. Gang. Während der Messung liest der Adapter nur Drehzahl
  und Tempo; Übersetzung aus Tempo ÷ Drehzahl, Kraft = Masse × Beschleunigung + Luft- und Rollwiderstand, 15 % Antriebsverlust.
  Code: `Dyno.kt`, getestet mit einem simulierten Golf (340 Nm, 150 PS, Abweichung unter 6 %).
- **Abstellen sofort erkennen, auch mit dem Handy in der Tasche:** Solange das Auto an ist, ortet die App laufend (iOS lässt sie
  dadurch im Hintergrund weiterlaufen) und fragt alle 3 s die Drehzahl ab. Antwortet das Steuergerät dreimal nicht, gilt das Auto
  als abgestellt: Parkplatz = letzte Position aus der Fahrt, Zeit = letzte Antwort des Motors. Vorher kam das erst beim Abreißen
  der Bluetooth-Verbindung, oft Minuten später und an einem anderen Ort. Im Stand nur grobe Ortswechsel (weckt die App beim Losfahren).
- **Leistungsmessung mit Checkliste:** Verbunden/Motor an, Gewicht, Rollen ab 20 km/h, Drehzahl unter 1.800 sind Pflicht; Motor warm
  und 3. Gang (aus Tempo ÷ Drehzahl geschätzt) sind Empfehlungen. Grüne Haken und „Bereit – jetzt Vollgas!“, sobald alles passt.
  Die Messung stoppt von selbst bei 4.000 1/min (wenn vorher beim Rollen unter 2.500), spätestens nach 3 min. Code: `DynoCheck.kt`.
- **Tank aus dem Kombi ist in Litern** (22D4 = 20 bei 180 km Tacho-Reichweite und Ø 10,0 l/100 km), vorher als Prozent halbiert.
  Alte Daten werden beim Start einmal korrigiert (Tank ×2, gelernter Verbrauch neu, erkannte Tankungen ×2).
- **Reichweite wie im Tacho:** Liter ÷ Ø-Verbrauch aus dem Kombi (2234, 0,1 l/100 km), Anzeige „laut Tacho“.
- **Parkplatz nach kurzem Halt:** Nach dem Abstellen läuft die Ortung 30 min grob weiter (App bleibt wach, Neustart an der
  Tankstelle wird erkannt), danach nur grobe Ortswechsel. Kilometerstand jede Minute, dazwischen aus dem Tempo.
- **Fahrtenbuch** (Startseite): jede Fahrt automatisch mit Adresse (Start/Ziel), km, Verbrauch, Höchsttempo; privat/dienstlich;
  Export als CSV. Verbrauch aus Einspritzmenge × Drehzahl (Motor 1139, unbestätigt), sonst Tankstand-Differenz.
- **Rußfilter** (VW-Diesel, Kennungen aus der Golf-7-GTD-Sammlung, unbestätigt): Ruß in g, km seit Reinigung; Reinigung läuft,
  wenn das Abgas vor dem Filter über 550 °C ist → Mitteilung „nicht abstellen“, beim Abstellen während der Reinigung ein Hinweis.
- **Öltemperatur** (Motor 11BE, in der Sammlung im Auto bestätigt): „Öl noch kalt – schonend fahren“ unter 60 °C.
- **Batterie:** 3 min nach dem Abstellen Ruhespannung (unter 12,2 V schwach, unter 11,9 V fast leer), 3 min nach dem Start
  Ladespannung (unter 13,0 V lädt nicht). Höchstens eine Mitteilung am Tag.
- **Fehlercodes in Klartext** mit Dringlichkeit (`DtcText.kt`), unbekannte Codes nach Bereich eingeordnet.
- **Kostenübersicht** (Startseite): Jahr, €/km, nach Art, letzte 12 Monate.
- **Verbindungsprotokoll** `verbindung.log` im App-Ordner (Verbinden, Zündung an/aus, Abstellen, Hintergrund).
- **Widget** (iPhone, Home- und Sperrbildschirm): Reichweite, Tank, wo und seit wann das Auto steht bzw. „unterwegs“.
  Die App schreibt `widget.json` in die App-Gruppe `group.<Bundle-ID>` (geht auch mit dem kostenlosen Konto), das Widget
  (`iosApp/AutoWidget`) liest nur. Während der Fahrt wird nur einmal aktualisiert (iOS begrenzt Neuzeichnungen).
  `Local.xcconfig` setzt dafür jetzt `APP_BUNDLE_ID` statt `PRODUCT_BUNDLE_IDENTIFIER`.
- **120 Hz** automatisch: Android wählt die höchste Bildrate des Displays, iPhone Pro nutzt ProMotion
  (`CADisableMinimumFrameDurationOnPhone`). 60-Hz-Geräte bleiben unverändert.
- **Hinweis bei 100 km Reichweite** (Tankstopp planen, bei Diesel: nie leer fahren), zusätzlich zur Warnung unter 60 km.
- **Kennungssuche für Reichweite und Verbrauch wie im Tacho** (`DriveRecorder.kt`): einmal eine große Suche im Kombi (auch in der
  erweiterten Diagnosesitzung 10 03, nur lesend) und im Motorsteuergerät, Treffer in `kennungen.txt`; danach jede Minute eine Zeile
  in `fahrdaten.csv`. Beide Dateien liegen im App-Ordner und lassen sich per `xcrun devicectl device copy from --domain-type
  appDataContainer --domain-identifier de.tillnoack.autoapp --source "Library/Application Support/AutoApp/fahrdaten.csv"` holen.

### Für später

- **Bild oben:** Auswahl Logo/Golf/Eigenes und KI-Prompt sind drin. Offen: ein gezeichnetes Logo im Stil von `golf_3.png`
  (bisher das App-Logo).

### Ganz zum Schluss: Veröffentlichung im App Store

Erst angehen, wenn alles andere fertig ist (OBD-Werte, Tank/Reichweite, Design, Android).

**1. Konto & Kosten**
- [ ] Dem Apple Developer Program beitreten (99 €/Jahr). Danach läuft die App länger als 7 Tage.
- [ ] Bundle-ID und App-Namen in App Store Connect anlegen.

**2. Rechtliches (Deutschland/EU)**
- [ ] Impressum (Name, Adresse, Kontakt)
- [ ] Datenschutzerklärung nach DSGVO: Konto, Supabase-Server, Standort (Parkplatz), Bluetooth, Fotos/Dokumente
- [ ] Beide online erreichbar machen (eigene Webseite oder GitHub Pages) und in der App verlinken
- [ ] Haftungshinweis: OBD-Werte ohne Gewähr, nur lesen
- [ ] Markennamen (VW, Carly, Golf) im Store-Text nur beschreibend verwenden

**3. Pflichten in der App**
- [ ] Konto direkt in der App löschen können (Pflicht bei Apple, wenn es Konten gibt)
- [ ] Info.plist: verständliche Begründungen für Bluetooth, Standort und Fotos/Kamera
- [ ] Datenschutz-Manifest (`PrivacyInfo.xcprivacy`)
- [ ] Testzugang für Apples Prüfer (Demo-Modus oder Testkonto, mit Erklärung, wie man ohne Auto testet)

**4. Technik**
- [ ] Mit echtem Entwicklerzertifikat signieren statt mit dem 7-Tage-Skript
- [ ] Versionsnummer und Build-Nummer festlegen
- [ ] Auf mehreren iPhones testen (klein, groß, ältere iOS-Version)
- [ ] Mindestens einen zweiten Adapter testen (BLE oder WLAN)
- [ ] Verhalten bei Fehlern prüfen (kein Absturz): Adapter weg, kein Netz, Zündung aus

**5. Store-Eintrag**
- [ ] App-Icon in 1024 × 1024
- [ ] Screenshots (6,7"- und 6,5"-iPhone)
- [ ] Beschreibung, Untertitel, Schlüsselwörter (Deutsch, eventuell Englisch)
- [ ] Kategorie (z. B. Navigation oder Dienstprogramme) und Altersfreigabe
- [ ] Datenschutz-Angaben in App Store Connect ausfüllen
- [ ] Support-Webseite oder Support-E-Mail

**6. Testen & Einreichen**
- [ ] TestFlight: Freunde testen lassen (1–2 Wochen)
- [ ] Zur Prüfung einreichen (dauert meistens 1–3 Tage)
- [ ] Bei Ablehnung: Begründung lesen, nachbessern, neu einreichen

**Optional: Android (Google Play)**
- [ ] Entwicklerkonto (einmalig etwa 25 $)
- [ ] Android-Build reparieren (scheitert im Moment an den Tests)
- [ ] Mit echtem Adapter auf Android testen
- [ ] Pflicht-Testphase: 12 Tester, 14 Tage lang
- [ ] Danach dieselben Punkte wie oben (Datenschutz, Screenshots, Beschreibung)
