#!/usr/bin/env bash
# Erzeugt den festen Signierschlüssel für Release-APKs und zeigt die vier GitHub-Secrets.
# Einmal ausführen, Schlüsseldatei sicher aufbewahren (Passwortmanager/Backup): geht sie
# verloren, kann die App nicht mehr aktualisiert werden. NIE ins Repository committen.
#
# Aufruf: scripts/make-keystore.sh [Ausgabedatei, Standard: westerwald-release.jks]
set -euo pipefail

out="${1:-westerwald-release.jks}"
alias_name="westerwald"
[ -e "$out" ] && { echo "$out existiert schon, nichts überschrieben." >&2; exit 1; }

pw=$(openssl rand -hex 20)
keytool -genkeypair -keystore "$out" -storetype PKCS12 -alias "$alias_name" \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Westerwald Netz" -storepass "$pw" -keypass "$pw"

base64 -w0 "$out" > "$out.base64"

cat <<MSG

Schlüssel erzeugt: $out

Trage diese Secrets unter GitHub → Repository → Settings → Secrets and variables → Actions ein:

  SIGNING_KEYSTORE_BASE64  = kompletter Inhalt der Datei $out.base64
  SIGNING_STORE_PASSWORD   = $pw
  SIGNING_KEY_ALIAS        = $alias_name
  SIGNING_KEY_PASSWORD     = $pw

Diese Ausgabe enthält das Passwort: danach Terminal leeren und nirgends teilen.
MSG
