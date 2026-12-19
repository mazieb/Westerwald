# Westerwald

Android-App (Kotlin, Jetpack Compose), gedacht für die Veröffentlichung über F-Droid.
Lizenz: GPL-3.0-or-later (siehe `LICENSE`).

## Entwicklung

- Gebaut wird mit Gradle (`./gradlew`), Java 17, Android SDK 35.
- Keine Google-Play-Services, keine Tracker, keine proprietären Abhängigkeiten.

### Tests

| Ebene | Befehl | Wo |
|---|---|---|
| Unit-Tests | `./gradlew testDebugUnitTest` | lokal oder CI |
| Screenshots (ohne Emulator) | `./gradlew recordRoborazziDebug` | lokal oder CI, PNGs unter `app/build/outputs/roborazzi/` |
| Instrumented Tests | `./gradlew connectedDebugAndroidTest` | Emulator/Gerät, in der CI automatisch |

Die CI (`.github/workflows/ci.yml`) führt alles bei jedem Push aus und lädt APK, Screenshots,
Testberichte und Emulator-Logs als Artifacts hoch.

## Installation und Updates mit Obtainium

1. [Obtainium](https://obtainium.imranr.dev/) installieren (selbst über F-Droid oder GitHub erhältlich).
2. In Obtainium „App hinzufügen“ und als Quelle `https://github.com/mazieb/Westerwald-` eintragen
   (Quelle: GitHub, „Vorabversionen berücksichtigen“ einschalten, solange es nur Vorabversionen gibt).
3. Installieren. Neue Versionen erscheinen dann bei jedem Release automatisch als Update.

### Ein Release erzeugen

```
git tag v0.2.0 && git push origin v0.2.0
```

`release.yml` baut daraufhin das signierte APK `westerwald-netz-v0.2.0.apk` und hängt es an das
GitHub-Release. Version und Build-Nummer kommen aus dem Tag.

### Fester Signierschlüssel (einmalig)

Android akzeptiert Updates nur, wenn die Signatur gleich bleibt. Dafür:

1. `scripts/make-keystore.sh` auf einem Rechner mit Java ausführen. Es schreibt die Schlüsseldatei,
   eine `.base64`-Datei und zeigt die Passwörter.
2. Unter GitHub → Settings → Secrets and variables → Actions diese vier Secrets anlegen:
   `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`.
3. Schlüsseldatei sicher sichern. Sie gehört **nicht** ins Repository. Geht sie verloren, kann die App
   nicht mehr aktualisiert werden.

Ohne diese Secrets signiert die Pipeline mit einem Wegwerf-Schlüssel und markiert das Release als
Vorabversion. Das APK lässt sich installieren, Updates verlangen dann Deinstallieren und Neuinstallieren.

Debug-APKs aus der CI sind jedes Mal anders signiert und taugen nicht für Updates.

## F-Droid

- Store-Texte liegen unter `fastlane/metadata/android/`.
- Vor der Einreichung: Icon ersetzen und Beschreibung prüfen. Die Kartendaten (ODbL) brauchen die
  Quellenangabe, die das Spiel anzeigt.
- Einreichung per Merge Request im Repository `fdroiddata` auf GitLab.
