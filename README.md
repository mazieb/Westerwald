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

## Testen auf dem Handy

1. Das Debug-APK aus den Artifacts des letzten CI-Laufs installieren, oder
2. ein Release erzeugen (`git tag v0.1.0 && git push --tags`, siehe `release.yml`) und das
   APK per [Obtainium](https://obtainium.imranr.dev/) aus dem GitHub-Release beziehen.

Hinweis: Debug-APKs aus der CI sind jedes Mal anders signiert. Updates über Obtainium
funktionieren daher nur mit den Release-APKs, die mit einem festen Schlüssel signiert sind.

## F-Droid

- Store-Texte liegen unter `fastlane/metadata/android/`.
- Vor der Einreichung: `applicationId` in `app/build.gradle.kts` (`org.example.starter`)
  und App-Name festlegen, Icon und Beschreibung ersetzen.
- Einreichung per Merge Request im Repository `fdroiddata` auf GitLab.
