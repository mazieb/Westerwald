#!/usr/bin/env bash
# Läuft innerhalb des Emulators (siehe .github/workflows/ci.yml).
# Führt die Instrumented Tests aus, startet Debug- und Release-App und sichert Screenshot + Logcat.
set -uo pipefail

OUT=emulator-out
API="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
mkdir -p "$OUT"
adb logcat -c || true

status=0
./gradlew connectedDebugAndroidTest --stacktrace || status=$?

# Gradle deinstalliert die App nach den Tests: neu installieren, starten, Screenshot machen
adb logcat -c || true
./gradlew installDebug --stacktrace || status=$?
adb shell am start -W -n io.github.mazieb.westerwald/.MainActivity || status=$?
sleep 5
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true
adb shell am start -n io.github.mazieb.westerwald/.MainActivity >/dev/null 2>&1 || true
sleep 3
adb exec-out screencap -p > "$OUT/home_$API.png" || true

# Die Release-Fassung ist verkleinert (R8) und verhält sich dadurch manchmal anders: einen Monat
# spielen, App beenden und prüfen, ob der Spielstand wieder da ist. Signiert mit einem Wegwerf-Schlüssel.
APP=io.github.mazieb.westerwald
dump() { adb exec-out uiautomator dump /dev/tty 2>/dev/null; }
wait_for() { # Text
  for _ in $(seq 1 15); do dump | grep -q "$1" && return 0; sleep 2; done
  echo "Nicht gefunden: $1" >&2; adb exec-out screencap -p > "$OUT/release_fehler_$API.png"; return 1
}
tap() { # Text
  wait_for "$1" || return 1
  read -r x1 y1 x2 y2 < <(dump | grep -o "text=\"$1\"[^>]*bounds=\"[^\"]*\"" | head -1 | sed 's/.*bounds="//' | tr -c '0-9\n' ' ')
  adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
}
release_check() {
  adb uninstall "$APP" >/dev/null 2>&1
  local ks; ks="$(mktemp -d)/smoke.p12"
  keytool -genkeypair -keystore "$ks" -storetype PKCS12 -alias smoke -keyalg RSA -keysize 2048 \
    -dname "CN=Smoke-Test" -storepass smoketest -keypass smoketest || return 1
  SIGNING_KEYSTORE_PATH="$ks" SIGNING_STORE_PASSWORD=smoketest \
    SIGNING_KEY_ALIAS=smoke SIGNING_KEY_PASSWORD=smoketest ./gradlew installRelease --stacktrace || return 1
  adb shell am start -W -n "$APP/.MainActivity" || return 1
  tap "Los geht's" && tap "Nächster Monat" && wait_for "Feb · Jahr 1" || return 1
  adb shell input keyevent KEYCODE_HOME
  sleep 3
  adb shell am force-stop "$APP"
  adb shell am start -W -n "$APP/.MainActivity" || return 1
  wait_for "Feb · Jahr 1" || return 1
  echo "Release-Fassung: Spielstand nach Neustart vorhanden"
}
release_check || status=1

# Zurück-Geste vom Bildschirmrand: schließt erst das Menü, die App bleibt offen. Beim zweiten Mal verlässt sie die App.
wait_gone() { # Text
  for _ in $(seq 1 15); do dump | grep -q "$1" || return 0; sleep 2; done
  echo "Noch da: $1" >&2; adb exec-out screencap -p > "$OUT/release_fehler_$API.png"; return 1
}
back_swipe() { adb shell input swipe 2 1200 700 1200 250; sleep 2; }
back_check() {
  adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural
  sleep 5
  wait_for "Feb · Jahr 1" && tap "Bauen" && wait_for "Reparaturen" || return 1
  back_swipe
  wait_gone "Reparaturen" && wait_for "Feb · Jahr 1" || return 1
  back_swipe
  wait_gone "Feb · Jahr 1" || return 1
  echo "Zurück-Geste: schließt erst das Menü, dann die App"
}
back_check || status=1

# Tablet hoch und quer (800 x 1280 dp): Kopf und Knopf müssen sichtbar bleiben.
tablet_check() {
  adb shell wm density 320
  for size in 1600x2560 2560x1600; do
    adb shell wm size "$size"
    sleep 5
    adb shell am start -W -n "$APP/.MainActivity" || return 1
    wait_for "Feb · Jahr 1" && wait_for "Nächster Monat" || return 1
    adb exec-out screencap -p > "$OUT/tablet_${size}_$API.png"
  done
  echo "Tablet: hoch und quer benutzbar"
}
tablet_check || status=1
adb shell wm size reset
adb shell wm density reset
adb logcat -d > "$OUT/logcat.txt" || true

# Nur Abstürze/ANRs unserer App melden (Google-Systemapps im Emulator rauschen oft)
if grep -A5 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "io.github.mazieb.westerwald" \
   || grep -q "ANR in io.github.mazieb.westerwald" "$OUT/logcat.txt"; then
  echo "Absturz oder ANR der App im Logcat gefunden" >&2
  status=1
fi

exit "$status"
