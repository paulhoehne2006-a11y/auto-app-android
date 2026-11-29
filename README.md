# Auto App – OBD2

Kotlin-Multiplatform-App mit Compose Multiplatform für einen VW Golf 7 (Baujahr 2013, 2.0 TDI, Motor CRBC). Die App liest Werte über einen ELM327-kompatiblen OBD2-Adapter aus.

Hinweis: `CLAUDE_4.md` schlägt Flutter vor. Entschieden wurde für Kotlin Multiplatform mit Compose Multiplatform. Dieses README beschreibt den aktuellen Stand des Projekts.

## Was die App kann

- Adapter suchen und verbinden (Bluetooth LE, COM-Port, WLAN)
- Live-Werte lesen (Mode 01), nur für Werte, die das Auto unterstützt
- Batteriespannung über `ATRV`
- Fehlercodes lesen (Mode 03) und Status der Motorkontrollleuchte (Mode 01, PID 01)
- FIN lesen (Mode 09, `0902`)
- Konsole: beliebige Befehle senden, zum Beispiel `ATSH7E0` und danach `22295A`
- Demo-Modus mit Beispielwerten, ohne Auto

**Nur lesen.** Die Klasse `ReadOnlyGuard` in `shared/src/commonMain/kotlin/de/autoapp/obd/Elm327.kt` prüft jeden Befehl, bevor er an den Adapter geht. Erlaubt sind nur lesende Dienste: Mode 01, 02, 03, 06, 07, 09, 0A sowie UDS 19 und 22. AT-Befehle sind nur für Einstellungen und Header-Wahl freigegeben. Alles andere wird blockiert, auch in der Konsole. Mode 04 (Fehlercodes löschen) ist gesperrt. Fehlercodes werden nie gelöscht.

Dazu kommen die Reiter aus dem Design:

- **Start, Verbrauch, Service, Tanken:** Kilometerstand, Tank, Verbrauch (Voll-zu-Voll), Serviceheft, Erinnerungen und Parkplatz.
- **Rechnungen:** Rechnungen scannen (iPhone: Dokumentenscanner), aus Fotos oder als PDF übernehmen. Sortiert nach Jahr und Kategorie, mit Suche und Jahressummen.
- **ABE:** Anbauteile mit ABE, Gutachten oder Prüfzeichen, Auflagen, Abnahme und Eintragung, Einbau- und Kaufdaten und den Scans der Dokumente. Zeigt, welche Papiere ins Auto gehören.
- **Parkplatz:** Beim Trennen vom Adapter merkt sich das Handy den Standort, dazu ein Knopf „Auto hier geparkt“. Anzeige auf einer OpenStreetMap-Karte mit Route.
- **Einstellungen:** hell oder dunkel, Werte von Hand, Konto & Abgleich zwischen Geräten, Knopf „Nach Updates suchen“ (prüft die GitHub-Releases).

Die Daten liegen auf dem Gerät (`autoapp.json` und der Ordner `belege` im App-Datenordner) und mit Konto zusätzlich in deinem Supabase-Projekt.

## Projektaufbau

Module (`settings.gradle.kts`):

- `shared/`: gesamter Code, mit Protokoll, Controller, Oberfläche und Transporten. Targets: `desktop` (JVM), `iosX64`, `iosArm64`, `iosSimulatorArm64` (Framework `Shared`) und Android (über `shared/android.gradle.kts`).
- `androidApp/`: Android-Hülle mit `MainActivity` und Berechtigungen. Wird nur eingebunden, wenn ein Android-SDK vorhanden ist.
- `iosApp/`: Xcode-Projekt mit SwiftUI-Hülle, die `MainViewController()` aus dem Framework `Shared` einbettet.

Source-Sets in `shared/src`:

- `commonMain`: ELM327-Protokoll und `ReadOnlyGuard` (`Elm327.kt`), PIDs und Parser (`ObdPids.kt`), `ObdController.kt`, Oberfläche (`App.kt`), WLAN-Transport und Demo (`CommonTransports.kt`).
- `commonTest`: Tests für Parser und Guard.
- `mobileMain`: Bluetooth LE über Kable, gemeinsam für iOS und Android (`BleTransport.kt`).
- `iosMain`: Einstieg für iOS (`Platform.ios.kt`).
- `androidMain`: Hinweistext für Android (`Platform.android.kt`).
- `desktopMain`: Fenster-Einstieg (`Main.kt`) und COM-Port über jSerialComm (`Platform.desktop.kt`).

Transporte:

| Transport | Wo verfügbar | Code |
| --- | --- | --- |
| Bluetooth LE (Kable) | iOS, Android | `mobileMain` |
| COM-Port (jSerialComm) | Desktop (Windows, macOS) | `desktopMain` |
| WLAN (TCP) | alle Plattformen | `commonMain` |
| Demo | alle Plattformen | `commonMain` |

## Voraussetzungen

- **JDK 17.** Lokal liegt `~/.jdks/jdk-17.0.21.1+2`. Auf dem Mac `JAVA_HOME` setzen:

```bash
export JAVA_HOME="$HOME/.jdks/jdk-17.0.21.1+2/Contents/Home"
```

- **Xcode** mit installierter iOS-Simulator-Laufzeit. Das Projekt braucht mindestens iOS 16.0.
- **Android SDK** (optional). Das Modul `androidApp` wird nur eingebunden, wenn `ANDROID_HOME` gesetzt ist oder `sdk.dir` in `local.properties` steht.

## Starten

Desktop:

```bash
./gradlew :shared:run
```

iOS: `iosApp/iosApp.xcodeproj` in Xcode öffnen, als Ziel einen iPhone-15-Simulator wählen und starten. Für ein echtes iPhone zuerst `iosApp/Config/Local.xcconfig.example` nach `iosApp/Config/Local.xcconfig` kopieren und dort eigene Bundle-ID und Apple-Team-ID eintragen (die Datei wird nicht eingecheckt). Die Build-Phase in Xcode ruft `./gradlew :shared:embedAndSignAppleFrameworkForXcode` auf. Dafür muss JDK 17 gefunden werden.

### Auf das eigene iPhone

```bash
scripts/iphone-install.sh
```

Baut die App, spielt sie auf das angeschlossene iPhone und prüft, dass sie startet (erstes Bild gezeichnet).
Schlägt etwas fehl, zeigt das Skript, bis wohin die App kam.

- **Xcode ▶ startet ohne Debugger** (geteiltes Schema `iosApp`). Mit angehängtem Debugger blieb die App auf dem
  iPhone beim Laden weiß stehen, bevor ihr eigener Code lief. Debugger bei Bedarf: Product → Scheme → Edit Scheme →
  Run → „Debug executable“.
- **7-Tage-Grenze:** Mit einem kostenlosen Apple-Konto signiert Xcode die App nur für 7 Tage, danach startet sie nicht
  mehr. Die App warnt 3 Tage vorher auf der Startseite; Einstellungen → „Installation gültig bis …“. Einfach das Skript
  erneut ausführen. Ohne Grenze geht es nur mit einem bezahlten Apple-Entwicklerkonto (TestFlight).

Android (mit angeschlossenem Gerät oder laufendem Emulator, SDK vorhanden):

```bash
./gradlew :androidApp:installDebug
```

Windows-Installer (nur auf einem Windows-PC ausführen, MSI wird dort gebaut):

```bash
./gradlew :shared:packageMsi
```

Tests:

```bash
./gradlew :shared:desktopTest
```

## Adapter-Hinweise

- **iPhone:** nur Bluetooth-LE- oder WLAN-Adapter. Klassische Bluetooth-Adapter (SPP) funktionieren unter iOS nicht.
- **iOS-Simulator:** hat kein Bluetooth. Dort den Demo-Modus nutzen.
- **Echtes iPhone:** die App muss mit einem Apple-Konto signiert werden. Mit einem kostenlosen Konto läuft sie 7 Tage, danach muss sie neu aufgespielt werden.
- **Windows:** den klassischen Bluetooth-Adapter zuerst in den Windows-Einstellungen koppeln (PIN meist `1234` oder `0000`). Er erscheint dann als COM-Port und wird bei der Suche in der App angezeigt.
- **WLAN-Adapter:** meist Netzwerk „VLINK“, Adresse `192.168.0.10`, Port `35000`. Die Werte trägt man im Dialog „WLAN-Adapter“ ein.
- **Demo-Modus:** alle Werte sind Beispielwerte und keine echten Daten aus dem Auto.

### Adapter dauerhaft im Auto

Nach der ersten Verbindung merkt sich die App den Adapter (Datei `adapter.json` im Datenordner, nur auf diesem Gerät).
Mit „Automatisch verbinden“ (Adapter & Diagnose → „Adapter im Auto“) passiert dann von selbst:

- **Auto an:** Die App verbindet sich und liest Batteriespannung, Tankfüllstand, Kühlwasser, Fehlercodes und – falls
  das Auto PID A6 meldet – den Kilometerstand. Tankinhalt und Kilometerstand auf der Startseite werden übernommen,
  der Stand wird mit dem Konto abgeglichen. Alles nur lesend.
- **Zündung aus oder Adapter weg:** Die App merkt sich den Parkplatz und die letzten Werte.
- **iPhone:** Funktioniert auch im Hintergrund (Bluetooth-LE-Hintergrundmodus, der Verbindungswunsch liegt bei iOS).
  Die App dafür nicht wegwischen, und beim Standort „Immer erlauben“ wählen. Hat iOS die App nach langer Zeit selbst
  beendet, verbindet sie sich erst beim nächsten Öffnen wieder.
- **Adapter:** Nur Bluetooth LE oder WLAN, am besten mit automatischem Schlafmodus, damit er die Autobatterie nicht leert.

## Konto & Sync (Supabase)

Mit einem Konto haben alle Geräte denselben Stand, inklusive Rechnungen und ABE-Scans. Ohne Einrichtung läuft die App wie bisher nur lokal.

1. Auf [supabase.com](https://supabase.com) kostenlos registrieren und ein Projekt anlegen (Region z. B. *Central EU (Frankfurt)*).
2. Im Projekt: **SQL Editor** → Inhalt von `docs/supabase-setup.sql` einfügen → **Run**. Das legt die Tabelle `app_state` und den privaten Speicher `belege` an. Jedes Konto sieht nur seine eigenen Daten.
3. **Project Settings → API**: *Project URL* und den *publishable* Key (früher *anon*) kopieren.
4. `supabase.properties.example` nach `supabase.properties` kopieren und beides eintragen. Die Datei wird nicht eingecheckt.
5. App neu bauen. In den Einstellungen unter **Konto & Abgleich** ein Konto erstellen und anmelden.

Hinweise:
- Supabase schickt beim Erstellen eine Bestätigungs-E-Mail. Den Link anklicken (auch wenn danach eine Fehlerseite kommt) und dann in der App anmelden. Alternativ unter *Authentication → Sign In / Providers → Email* „Confirm email“ ausschalten.
- Kostenlose Projekte werden nach 7 Tagen ohne Nutzung pausiert; im Dashboard lassen sie sich wieder starten.
- Abgleich: beim Start, nach Änderungen und per Knopf. Pro Eintrag gewinnt die neuere Änderung, Gelöschtes bleibt gelöscht. Hell/Dunkel bleibt pro Gerät.

## Neue Version veröffentlichen

1. `AppInfo.VERSION` in `shared/src/commonMain/kotlin/de/autoapp/obd/update/AppInfo.kt` erhöhen (auch `packageVersion` in `shared/build.gradle.kts`).
2. Auf GitHub ein Release mit Tag `vX.Y.Z` anlegen und die Dateien anhängen: `.apk` (Android), `.msi` (Windows), `.dmg` (macOS).
3. Der Knopf „Nach Updates suchen“ findet die neue Version und bietet den passenden Download an. Auf dem iPhone öffnet er die Release-Seite; installiert wird dort über Xcode oder TestFlight.

## Nächste Schritte

1. **VW-spezifische Werte über die Konsole testen.** Ob das Auto sie liefert, ist unsicher. Befehle laut `CLAUDE_4.md`:
   - Kilometerstand: `ATSH7E0`, dann `22295A`
   - Tankfüllstand: `ATSH7E0`, dann `222206` (alternativ Kombiinstrument: `ATSH714`, dann `222206`)
   - Reichweite: `ATSH714`, dann `222294`
   - Für UDS-Antworten am Motor den Filter `ATCRA7E8` setzen, am Kombiinstrument `ATCRA77E`
   - Verbrauch: fehlt, es gibt nur die Luftmasse (`0110`). Daraus lässt sich der Verbrauch schätzen.
   
   Ergebnisse notieren. Werte, die das Auto nicht liefert, werden von Hand eingetragen.
2. **Release-Workflow:** GitHub Actions, das bei jedem Tag APK, MSI und DMG baut und an das Release hängt.
