#!/usr/bin/env bash
# Läuft innerhalb des Emulators (siehe .github/workflows/ci.yml).
# Führt die Instrumented Tests aus, startet die App und sichert Screenshot + Logcat.
set -uo pipefail

OUT=emulator-out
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
adb exec-out screencap -p > "$OUT/home.png" || true
adb logcat -d > "$OUT/logcat.txt" || true

# Nur Abstürze/ANRs unserer App melden (Google-Systemapps im Emulator rauschen oft)
if grep -A5 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "io.github.mazieb.westerwald" \
   || grep -q "ANR in io.github.mazieb.westerwald" "$OUT/logcat.txt"; then
  echo "Absturz oder ANR der App im Logcat gefunden" >&2
  status=1
fi

exit "$status"
