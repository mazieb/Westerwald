# Westerwald Netz

Ein Aufbauspiel über das Stromnetz einer echten Region im Westerwald, für Android. Du planst Leitungen, Trafos, Kraftwerke und Speicher, hältst den Strom bezahlbar und musst am Ende der Amtszeit wiedergewählt werden.

Kostenlos, ohne Werbung, ohne Tracker und ohne Internetzugriff. Gedacht für Jugendliche von 14 bis 18 Jahren.

| Karte | Engpässe | Technik |
|---|---|---|
| ![Karte mit Straßen, Leitungen und Stationen](docs/bilder/karte.png) | ![Menü Netz mit Schaltplan und Engpässen](docs/bilder/engpaesse.png) | ![Technologiebaum](docs/bilder/technik.png) |

## Das Spiel

- **Echte Karte:** Goldhausen mit Straßen und Gebäuden. Je nach Zoomstufe siehst du 110 kV, 20 kV oder die Hausanschlüsse. Lage und Daten der Ortsnetzstationen sind geschätzt.
- **15 Anlagentypen:** von Solar und Wind über Batterien, Pumpspeicher und Flüssigluft bis zu Geothermie, Kernkraft und Fusion.
- **Kartenebenen:** Dach-PV, Wärmepumpen, Elektromobilität, private Speicher und Energiedichte je Hektar.
- **Analyse:** Lastgänge nach Verbrauchern und Erzeugern und Lastverschiebung über Stunden, Tage und Monate, mit Smart Metern auch je Zone.
- **Technologiebaum:** 32 Techniken nach echtem Entwicklungsstand, mit Quellen in [docs/TECHNIK.md](docs/TECHNIK.md).
- **Bewegte Märkte:** Preise für Gas, CO₂, Strom, Löhne und Netzentgelte ändern sich, dazu kommen Krisen und Wetter.
- **Politik:** Förderprogramme, Wutbürger, Bürgerbeteiligung und Nachbarorte, die sich anschließen wollen.
- **Lernen nebenbei:** Dunkelflaute, Mittagsspitze oder Netzentgelte werden erklärt, sobald sie auftreten.

### So spielst du

1. Tippe auf Stationen und Leitungen, zoome mit zwei Fingern. Unten sagen dir fünf Berater, was dringend ist: Tippe auf ein Gesicht und dann auf die Sprechblase. Das „?“ blendet Erklärungen ein.
2. Unter **Netz** siehst du Engpässe, unter **Bauen** Reparaturen, Baustellen und Kraftwerke.
3. Lege unter **Kosten › Verträge** Grundgebühr und Strompreis für Haushalte, Gewerbe und Industrie fest und behalte **Politik** und **Technik** im Blick.
4. Unten spielst du Tag für Tag: Unter **Betrieb** handelst du mit Strom, steuerst Kraftwerke und Speicher und teilst deine Trupps ein. „Vorspulen“ läuft bis zum nächsten Ereignis. Mit mindestens 75 % Vertrauen am Ende der Amtszeit geht es weiter.

Der Spielstand wird gespeichert, sobald du die App verlässt. Über **☰** oben rechts legst du Zwischenstände an, lädst sie oder beginnst ein neues Spiel mit einem anderen Szenario.

## Installieren mit Obtainium

Du brauchst Android 8 oder neuer.

1. [Obtainium](https://obtainium.imranr.dev/) installieren.
2. „App hinzufügen“ wählen und `https://github.com/mazieb/Westerwald` als Quelle eintragen.
3. „Vorabversionen berücksichtigen“ einschalten, solange es nur Vorabversionen gibt.

Meldet Android einen Konflikt, wurde die installierte Version anders signiert. Dann hilft nur Deinstallieren und neu Installieren, der Spielstand geht dabei verloren.

## Entwickeln

Du brauchst Java 17 und das Android SDK 37.1.

| Zweck | Befehl |
|---|---|
| Debug-APK bauen | `./gradlew assembleDebug` |
| Lint und Unit-Tests | `./gradlew lintDebug testDebugUnitTest` |
| Screenshots ohne Emulator | `./gradlew recordRoborazziDebug` |
| Tests auf Gerät oder Emulator | `./gradlew connectedDebugAndroidTest` |
| Balance über 40 Spieljahre simulieren | `BALANCE=1 ./gradlew testDebugUnitTest --tests "*LongRunTest" -i` |

Die CI führt bis auf die Balance-Tabellen alles bei jedem Push aus. Im Emulator prüft sie auch die verkleinerte Release-Fassung samt Spielstand. Die aktuellen Screenshots legt sie auf dem Branch `ci-screenshots` ab. Er wird jedes Mal überschrieben und gehört nicht zum Quellcode.

### Aufbau

| Pfad | Inhalt |
|---|---|
| `app/src/main/java/…/game/` | Spielregeln ohne Oberfläche: `GameEngine`, `PowerFlow`, `Economy`, `Society`, `Tech`, `SaveGame` |
| `app/src/main/java/…/ui/` | Oberfläche mit Jetpack Compose: Karte, Menüs, Dialoge |
| `app/src/main/assets/levels/` | Die Region als JSON |
| `CHANGELOG.md` | Änderungen je Version, daraus entstehen die Release-Texte |
| `tools/` | Erzeugt Level aus Overture Maps und die Deutschlandkarte aus Natural Earth |
| `docs/` | [Konzept](docs/KONZEPT.md) und [Technik, Märkte, Quellen](docs/TECHNIK.md) |
| `fastlane/` | Texte für den App-Store |

Ein Level neu erzeugen (braucht Internet, überschreibt die Datei):

```
pip install -r tools/requirements.txt
python tools/import_overture.py --out app/src/main/assets/levels/goldhausen.json
python tools/tighten_level.py app/src/main/assets/levels/goldhausen.json
python tools/import_terrain.py app/src/main/assets/levels/goldhausen.json app/src/main/assets/levels/goldhausen-terrain.json
```

## Veröffentlichen

Ein Tag wie `v0.7.0` auf `main` genügt, auch über „Create a new release“ auf GitHub. `release.yml` baut das APK, hängt es an das Release, und Obtainium findet das Update. Trage vorher in `CHANGELOG.md` einen Abschnitt für die Version ein: Er wird zum Release-Text. Texte älterer Releases erneuerst du unter Actions › „Release-Texte aktualisieren“.

**Einmalig: fester Signierschlüssel.** Android nimmt Updates nur mit gleicher Signatur an.

1. `scripts/make-keystore.sh` auf einem Rechner mit Java ausführen.
2. Unter Settings → Secrets and variables → Actions die vier angezeigten Secrets anlegen: `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`.
3. Schlüsseldatei und Passwort sicher aufbewahren und nie ins Repository legen. Ohne sie sind keine Updates mehr möglich.

Ohne die Secrets entsteht eine Vorabversion mit Wegwerf-Schlüssel, die sich nicht aktualisieren lässt.

Für F-Droid sind die Texte unter `fastlane/` vorbereitet. Eingereicht ist die App dort noch nicht.

## Lizenz und Daten

- Code: [GPL-3.0-or-later](LICENSE)
- Kartendaten: [Overture Maps Foundation](https://overturemaps.org/), überwiegend © [OpenStreetMap](https://www.openstreetmap.org/copyright)-Mitwirkende, [ODbL](https://opendatacommons.org/licenses/odbl/). Die Leveldateien sind daraus abgeleitet und stehen ebenfalls unter der ODbL.
- Deutschlandkarte: [Natural Earth](https://www.naturalearthdata.com/), gemeinfrei.
- Höhen: [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) auf AWS Open Data, u. a. aus SRTM (NASA/USGS) und EU-DEM (Europäische Union, Copernicus). [Alle Quellen](https://github.com/tilezen/joerd/blob/master/docs/attribution.md)

Preise, Bauzeiten und Wirkungen sind für den Spielfluss vereinfacht und keine Prognosen.
