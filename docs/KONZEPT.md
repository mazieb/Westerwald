# Konzept: Stromnetz-Spiel (Arbeitstitel)

Lern- und Strategiespiel für Jugendliche (14 bis 18 Jahre, Jungen und Mädchen), Android,
Open Source, komplett offline, ohne Konten und Tracker (F-Droid).

## Idee
Der Spieler ist Netzplaner einer Gemeinde und arbeitet für den Bürgermeister. Auf einer
Karte einer echten Region im Westerwald gibt es Orte mit Strombedarf, Leitungen und
Kraftwerke. Engpässe und Stromausfälle müssen beseitigt werden: mit neuen Leitungen und
neuen Kraftwerken. Das Geld dafür kommt aus Gebühren der Bewohner. Das kostet Zustimmung
und gibt Ärger mit dem Bürgermeister.

## Festgelegte Eckpunkte
| Thema | Entscheidung |
|---|---|
| Ablauf | Rundenbasiert, eine Runde ist ein Monat |
| Spielziel | Kampagne mit Wiederwahl, danach freier Modus |
| Karten | Mehrere kleine reale Regionen im Westerwald, jede ein Level (OpenStreetMap, ODbL) |
| Darstellung | Stilisierte 2D-Karte, Leitungen farbig nach Auslastung |
| Lerninhalt | Erzeugungsmix, Lastschwankungen, Netzstabilität, Erklärtexte |
| Sprache | Deutsch, locker und jugendlich |
| Technik | Kotlin, Jetpack Compose (Canvas), keine Game-Engine |

## Spielmechanik

### Netz
- **Orte** sind Knoten mit Strombedarf in MW. Der Bedarf wächst langsam und schwankt
  mit den Jahreszeiten (Winter höher).
- **Leitungen** verbinden Orte und haben eine Kapazität in MW.
- **Kraftwerke** stehen in einem Ort und haben eine Nennleistung. Wie viel sie tatsächlich
  liefern, hängt vom Typ und der Jahreszeit ab (Verfügbarkeit).
- Jeden Monat wird berechnet, woher der Strom kommt (günstigste Kraftwerke zuerst), wie
  stark die Leitungen ausgelastet sind und wo Bedarf unversorgt bleibt.

### Kraftwerkstypen (Startwerte, werden beim Testen justiert)
| Typ | Kosten | Laufende Kosten | Verfügbarkeit | Dreck | Bauzeit |
|---|---|---|---|---|---|
| Kohle | günstig | günstiger Brennstoff | hoch, konstant | hoch | lang |
| Gas | mittel | teurer Brennstoff | hoch, konstant | mittel | mittel |
| Wind | hoch | kein Brennstoff | niedrig, im Winter besser | gering | mittel |
| Solar | mittel | kein Brennstoff | niedrig, im Sommer besser | keins | kurz |

### Geld und Gebühren
- Bauen kostet sofort Geld, laufende Kosten fallen jeden Monat an.
- Einnahmen sind die Gebühr (Euro pro MWh) mal der gelieferten Strommenge.
- Hohe Gebühren sind die einfachste Geldquelle, verärgern aber die Bewohner.

### Stimmung und Bürgermeister
- Jeder Ort hat eine Stimmung (0 bis 100). Sie steigt mit stabiler Versorgung und sinkt
  durch Ausfälle, hohe Gebühren und Dreck von Kraftwerken in der Nähe.
- Das Vertrauen des Bürgermeisters folgt der durchschnittlichen Stimmung. Schulden
  belasten es zusätzlich.
- Am Ende der Amtszeit ist Wahl: Reicht das Vertrauen nicht, ist das Spiel verloren.
  Zu hohe Schulden beenden das Spiel sofort.

### Pfusch
Wer beim Bauen pfuscht, halbiert die Bauzeit, erhöht aber das Ausfallrisiko erheblich.
Ausfälle legen ein Kraftwerk oder eine Leitung für einige Monate lahm.

Technologiebaum, Märkte, Weltlagen, Netzentgelte und die Simulationen zur Abstimmung: siehe [TECHNIK.md](TECHNIK.md).

## Lerninhalte (werden schrittweise ergänzt)
- Warum Wind und Sonne schwanken und was Speicher und Reserven leisten.
- Warum ein Netz nicht nur Erzeugung, sondern auch Leitungen braucht.
- Was Netzstabilität bedeutet und warum Ausfälle teuer sind.
- Zielkonflikte: billig, sauber, sicher.

## Umsetzungsstand
1. Spielkern ohne Oberfläche (Netzberechnung, Wirtschaft, Stimmung) mit Unit-Tests.
2. Karte und Bedienung auf dem Handy.
3. Erstes echtes Level (Westerwald-Region) aus OpenStreetMap-Daten.
4. Kampagne, weitere Level, Lerntexte, freier Modus.

Alle Zahlen im Spielkern sind Startwerte zum Ausprobieren.
