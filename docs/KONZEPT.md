# Konzept

Lern- und Strategiespiel über das Stromnetz für Jugendliche von 14 bis 18 Jahren. Android, Open Source, komplett offline, ohne Konten und Tracker.

## Idee

Du planst das Netz einer Gemeinde und arbeitest für den Bürgermeister. Auf der Karte einer echten Region wächst der Strombedarf. Du baust Leitungen, Trafos, Kraftwerke und Speicher, bezahlt wird aus der Gebühr der Bewohner. Billig, sauber und sicher gleichzeitig geht selten: Diese Zielkonflikte sind der Kern des Spiels.

## Leitlinien

| Thema | Entscheidung |
|---|---|
| Ablauf | Rundenbasiert, eine Runde ist ein Monat |
| Ziel | Am Ende der Amtszeit mindestens 75 % Vertrauen des Bürgermeisters, dann folgt die nächste Amtszeit |
| Bedienung | Wenig Kleinkram: Kraftwerke stehen zentral am Umspannwerk, Regeln übernehmen Wiederkehrendes |
| Kontrolle | Kraftwerke entstehen nur, wenn du sie beauftragst oder eine Regel dafür festlegst |
| Karte | Echte Straßen und Gebäude, Details je nach Zoomstufe |
| Lernen | Erklärungen kommen, wenn das Problem im Spiel auftritt |
| Sprache | Deutsch, locker |
| Technik | Kotlin und Jetpack Compose, keine Game-Engine |

## Mechanik

- **Netz:** Jeden Monat wird berechnet, woher der Strom kommt (günstigste Quelle zuerst), wie stark Leitungen und Trafos ausgelastet sind und wo Strom fehlt.
- **Bedarf:** Er wächst durch Wallboxen, Wärmepumpen und neue Ansiedlungen und schwankt mit den Jahreszeiten. Die Politik kann Entwicklungen fördern oder bremsen.
- **Kraftwerke:** Elf Typen einschließlich Speicher. Sie altern, und du entscheidest einmalig oder per Regel über Revision, Neubau oder Abbruch.
- **Geld:** Einnahmen kommen aus der Gebühr. Ausgaben sind Einkauf, Brennstoff, Unterhalt, Netzentgelte, Raten und Programme. Zu hohe Schulden beenden das Spiel.
- **Zufriedenheit:** Sie ergibt sich aus Gebühr, Netzsicherheit, CO₂ und Image. Das Vertrauen des Bürgermeisters folgt ihr.
- **Wutbürger:** Hohe Gebühren, Abgase, Ausfälle und viele Baustellen bringen Leute auf die Palme. Kampagne, Runder Tisch und Genossenschaft helfen.
- **Zone:** Wer gut wirtschaftet, wird von Nachbarorten um Anschluss gebeten.

Technologiebaum, Märkte, Weltlagen, Netzentgelte und die Simulationen zur Abstimmung stehen in [TECHNIK.md](TECHNIK.md).

## Ideen für später

- Weitere Regionen als eigene Level (Import mit `tools/import_overture.py`)
