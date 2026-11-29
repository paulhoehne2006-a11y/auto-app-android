#!/bin/bash
# Baut die App, spielt sie auf das angeschlossene iPhone und prüft, ob sie wirklich startet.
#
#   scripts/iphone-install.sh            # erstes angeschlossenes iPhone
#   DEVICE="Mein iPhone" scripts/iphone-install.sh
#
# Warum nicht einfach Xcode ▶?  Geht auch (das Schema startet ohne Debugger).
# Das Skript prüft zusätzlich, dass die App nach der Installation ihr erstes Bild zeichnet,
# und erneuert dabei die 7-Tage-Signatur (kostenloses Apple-Konto).
# Voraussetzungen: Xcode mit angemeldetem Apple-Konto, iosApp/Config/Local.xcconfig (siehe README).

set -euo pipefail
cd "$(dirname "$0")/.."

say() { printf '\n\033[1m%s\033[0m\n' "$*"; }
fail() { printf '\n\033[31m✗ %s\033[0m\n' "$*" >&2; exit 1; }

# Java 17 für den Kotlin-Teil
if [ -z "${JAVA_HOME:-}" ]; then
    JAVA_HOME=$(ls -d ~/.jdks/jdk-17*/Contents/Home 2>/dev/null | head -1 || true)
    [ -n "$JAVA_HOME" ] || JAVA_HOME=$(/usr/libexec/java_home -v 17 2>/dev/null || true)
    [ -n "$JAVA_HOME" ] || fail "Kein JDK 17 gefunden (siehe README → Voraussetzungen)."
    export JAVA_HOME
fi

# Gebaut wird außerhalb des iCloud-Schreibtischs, sonst scheitert die Signatur ("detritus")
BUILD="$HOME/Library/Caches/AutoApp-iphone"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

say "1/4 iPhone suchen"
xcrun devicectl list devices --json-output "$TMP/devices.json" >/dev/null 2>&1 || true
DEVICE_ID=$(python3 - "$TMP/devices.json" "${DEVICE:-}" <<'EOF'
import json, sys
data = json.load(open(sys.argv[1])) if sys.argv[1] else {}
want = sys.argv[2].lower()
for d in data.get("result", {}).get("devices", []):
    props = d.get("deviceProperties", {})
    hw = d.get("hardwareProperties", {})
    conn = d.get("connectionProperties", {})
    name = props.get("name", "")
    if hw.get("platform") != "iOS" or hw.get("reality") != "physical":
        continue
    if conn.get("tunnelState") == "unavailable" and conn.get("pairingState") != "paired":
        continue
    if want and want not in name.lower():
        continue
    print(d["identifier"] + "\t" + name)
    break
EOF
)
[ -n "$DEVICE_ID" ] || fail "Kein iPhone gefunden. Per Kabel anschließen, entsperren und „Vertrauen“ bestätigen."
DEVICE_NAME=${DEVICE_ID#*$'\t'}
DEVICE_ID=${DEVICE_ID%%$'\t'*}
echo "→ $DEVICE_NAME"

say "2/4 App bauen (dauert beim ersten Mal ein paar Minuten)"
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
    -destination 'generic/platform=iOS' -allowProvisioningUpdates \
    SYMROOT="$BUILD/sym" OBJROOT="$BUILD/obj" build > "$TMP/build.log" 2>&1 \
    || { grep -E "error:" "$TMP/build.log" | head -20; fail "Bauen fehlgeschlagen (Details oben)."; }
APP="$BUILD/sym/Debug-iphoneos/AutoApp.app"
[ -d "$APP" ] || fail "App nicht gefunden: $APP"
BUNDLE=$(/usr/libexec/PlistBuddy -c "Print :CFBundleIdentifier" "$APP/Info.plist")
VERSION=$(/usr/libexec/PlistBuddy -c "Print :CFBundleShortVersionString" "$APP/Info.plist")
echo "→ Version $VERSION gebaut"

say "3/4 Auf das iPhone spielen"
xcrun devicectl device install app --device "$DEVICE_ID" "$APP" > "$TMP/install.log" 2>&1 \
    || { tail -5 "$TMP/install.log"; fail "Installation fehlgeschlagen."; }
echo "→ installiert"

say "4/4 Startprüfung"
LOCKED=$(xcrun devicectl device info lockState --device "$DEVICE_ID" 2>/dev/null | grep -c "passcodeRequired: true" || true)
if [ "$LOCKED" != "0" ]; then
    echo "iPhone bitte entsperren …"
    for _ in $(seq 1 60); do
        sleep 2
        xcrun devicectl device info lockState --device "$DEVICE_ID" 2>/dev/null | grep -q "passcodeRequired: true" || break
    done
fi
xcrun devicectl device process launch --console --terminate-existing --device "$DEVICE_ID" "$BUNDLE" > "$TMP/console.log" 2>&1 &
CONSOLE_PID=$!
OK=0
for _ in $(seq 1 30); do
    sleep 1
    if grep -q "Erstes Bild gezeichnet" "$TMP/console.log"; then OK=1; break; fi
    kill -0 "$CONSOLE_PID" 2>/dev/null || break
done
kill -INT "$CONSOLE_PID" 2>/dev/null || true
wait "$CONSOLE_PID" 2>/dev/null || true
grep "\[AutoApp\]" "$TMP/console.log" | sed 's/^/  /' || true

if [ "$OK" = "1" ]; then
    # Die Prüfung hat die App beendet: normal wieder öffnen
    xcrun devicectl device process launch --device "$DEVICE_ID" "$BUNDLE" >/dev/null 2>&1 || true
    EXPIRES=$(security cms -D -i "$APP/embedded.mobileprovision" 2>/dev/null \
        | plutil -extract ExpirationDate raw -o - - 2>/dev/null || true)
    printf '\n\033[32m✓ Die App startet auf „%s“.\033[0m\n' "$DEVICE_NAME"
    if [ -n "$EXPIRES" ]; then
        SECS=$(date -j -u -f '%Y-%m-%dT%H:%M:%SZ' "$EXPIRES" +%s 2>/dev/null || true)
        [ -n "$SECS" ] && EXPIRES=$(date -r "$SECS" '+%d.%m.%Y um %H:%M')
        echo "  Signatur gültig bis $EXPIRES – davor dieses Skript erneut ausführen."
    fi
elif ! grep -q "Launched application" "$TMP/console.log"; then
    # Gestartet wurde gar nicht – meist ist das iPhone gesperrt oder der Bildschirm aus
    fail "Installiert, aber die Startprüfung kam nicht dran (iPhone gesperrt?). Entsperren und Skript erneut ausführen oder die App selbst öffnen."
else
    tail -15 "$TMP/console.log" | sed 's/^/  /'
    fail "Die App hat kein erstes Bild gezeichnet. Die Meldungen oben zeigen, bis wohin sie kam."
fi
