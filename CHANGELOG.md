# Änderungen

Die Texte zu jeder Version stehen auch im passenden [GitHub-Release](https://github.com/mazieb/Westerwald/releases). Der Release-Workflow übernimmt sie von hier.

## v0.9.3

**Geändert**
- Der Betrieb läuft jetzt von allein. Du gibst nur noch die Linie vor:
  - **Strom einkaufen:** absichern, gemischt oder Tagesmarkt. Je mehr du vorab kaufst, desto weniger schwanken die Kosten.
  - **Trupps:** Vorsorge, Bereitschaft oder Bauen, dazu eine kleine, normale oder große Mannschaft. Einteilen, ausruhen und einstellen passiert automatisch.
  - **Reparaturen:** sofort oder erst nach deiner Entscheidung.
- Aus vier Seiten unter „Betrieb“ sind zwei geworden. Kraftwerke und Speicher stehen auf „Auto“, du kannst jederzeit eingreifen.
- „Vorspulen“ hält nur noch an, wenn du gebraucht wirst.
- Der Händlerdienst beim Vorspulen kostet nichts mehr, und den Wartungsvertrag unter „Technik“ ersetzt die neue Vorgabe für Reparaturen.

## v0.9.2

**Neu**
- Bauen › Deutschland: eine Karte mit elf Regionen von der Nordsee bis zum Alpenvorland. Jede hat eigene Bedingungen für Ertrag, Preis und Platz. Tippe auf eine Technik, und die Karte zeigt, wo sie passt.
- Dort baust du allein, im Verbund mit anderen Stadtwerken (billiger und in kleinen Anteilen, dauert aber länger) oder über einen Anbieter, der für fünf Jahre Strom zum festen Preis liefert.
- Jede Technik zeigt, wie gut sie zu deinem Standort passt und warum. Was hier schlecht passt, steht getrennt.
- Nilay empfiehlt Forschung, die deinem Netz gerade hilft, mit dem Grund dafür.

**Geändert**
- Neben den Namen der Berater steht ihre Funktion.
- Kleine modulare Reaktoren, Fusion und Offshore-Wind gibt es nur noch in passenden Regionen, nicht mehr im Westerwald.
- Anlagen in der Ferne gehören jetzt zu einer Region.

**Behoben**
- Straßennamen in Meldungen haben den richtigen Artikel, zum Beispiel „am Bodener Weg“ statt „in der Bodener Weg“.

## v0.9.1

**Neu**
- Fünf Berater mit Gesicht: Greta (Netz), Bruno (Bauen und Reparaturen), Klara (Geld), Nilay (Technik und Sparen) und Bürgermeister Otto. Der farbige Ring zeigt, wer etwas Dringendes hat. Antippen lässt die Person sprechen, ein Tipp auf die Sprechblase führt zur Lösung.
- In jedem Menü sagt die zuständige Person in einem Satz, wie es steht.
- Das Fragezeichen blendet überall die ausführlichen Erklärungen ein und wieder aus.

**Geändert**
- Viel weniger Text: Symbole für Menüs, Kraftwerke, Kosten, Bauzeit, Wetter und Trupps. Auf der Karte stehen Symbole statt Buchstaben.
- Meldungen und Erklärkarten zeigen nur die Überschrift, Antippen klappt den Text auf.
- Kurze Begrüßung, bei der sich das Team vorstellt.

## v0.9.0

**Neu**
- Du spielst jetzt Arbeitstage statt Monate, 20 davon ergeben einen Monat. Eine Amtszeit hat rund 960 Tage, Bauten und Forschung wirken also über viel mehr Züge. „Vorspulen“ läuft weiter, bis etwas passiert.
- Betrieb › Handel: Strom für den nächsten Tag kaufen und verkaufen oder einen Block für die nächste Woche sichern. Vorhersage und Preise ändern sich täglich, ungeplante Mengen sind teuer.
- Betrieb › Werke: Kohle, Gas, Biogas, Geothermie und Kernkraft fährst du selbst hoch und herunter. Anfahren kostet.
- Betrieb › Speicher: laden, halten, entladen oder täglich handeln, mit Füllstand und Verlusten.
- Betrieb › Personal: Trupps einstellen, schulen, einteilen und ausruhen lassen. Sie warten das Netz, beheben Störungen und beschleunigen Baustellen.
- Stürme, Dunkelflauten und Störungen treffen einzelne Tage.

**Geändert**
- Löhne stehen einzeln in der Abrechnung, dafür sinkt der Unterhalt.
- Speicher müssen ihren Strom jetzt erst laden und bringen deshalb weniger Geld als bisher.

## v0.8.2

**Neu**
- Platz ist knapp: Flächen, Windkuppen, Bäche, Biomasse und Erdwärme reichen nur für eine begrenzte Zahl von Anlagen. Die besten Windlagen sind zuerst weg, danach sinken die Volllaststunden. Bauen › Platz in der Region zeigt, was noch frei ist.
- Fernkraftwerke: Was hier keinen Platz hat, baust du woanders. Es liefert über das Überlandnetz und fällt mit ihm aus.
- Offshore-Windparks in der Nordsee: viel Ertrag, aber teuer.
- Verträge für Privathaushalte, Gewerbe und Industrie, jeweils mit Grundgebühr und Strompreis (Kosten › Verträge). Jede Gruppe hat ihre eigene Vorstellung von einem fairen Preis.
- Mit passender Technik kommen Tag-und-Nacht-Tarife, dynamische Tarife und abschaltbare Verträge für die Industrie dazu.
- Jede Anlage zeigt ihre eigenen Kosten je MWh: Bau mit Zinsen, Wartung und laufende Kosten.

**Geändert**
- Wind, Solar und Wasserkraft haben jetzt laufende Kosten für Verschleiß, dafür sinkt ihre feste Wartung.
- Dach-PV der Haushalte zählt wie ein Kraftwerk. Du vergütest die Einspeisung mit 60 €/MWh und legst sie auf alle Verträge um.
- Die Merit-Order zeigt jede Anlage einzeln, mit einem Strich für die vollen Kosten.

## v0.8.1

**Neu**
- Kosten › Strompreis zeigt, wie der Preis entsteht: Die billigste Quelle liefert zuerst, die teuerste noch gebrauchte setzt den Preis (Merit-Order). Darunter steht, was eine MWh mit CO₂, Netz, Unterhalt und Krediten am Ende kostet.
- Kosten › Sparen: Der Berater rechnet durch, mit welchen Maßnahmen du Kosten und CO₂ zusammen senkst, einzeln und in der Summe.
- Jede Anlage zeigt ihre Auslastung: was sie liefert, was noch frei ist und was das Wetter zuließ (Bauen › Kraftwerke, Netz › Zustand und auf der Karte).
- Grenzkosten für jeden Kraftwerkstyp, beim Bauen und im Betrieb. Im Bau-Dialog stehen auch die Kosten je MWh mit Bau und Unterhalt.
- Spielmenü (☰ oben rechts): drei Speicherplätze, laden, neu beginnen und dabei eines von vier Szenarien wählen.

**Geändert**
- Die Vorausschau unter Politik ist weg. Zu kleine Trafos meldet weiter der Berater, und Netz › Engpässe zeigt sie.
- „Neues Spiel“ ist von Politik ins Spielmenü umgezogen.

## v0.8.0

**Neu**
- Die Karte ist jetzt eine Landschaft von schräg oben, mit echten Hügeln, Wäldern und Bächen, Jahreszeiten und Tieren. Sie verändert sich mit deinen Entscheidungen: grau und dunstig um Kohle- und Gaskraftwerke, grün und lebendig mit Wind, Dach-PV und Wärmepumpen.
- „Zum Schaltplan“ wechselt zur bisherigen Ansicht.

## v0.7.3

**Neu**
- Netz › Analyse zeigt neben den Verbrauchern jetzt auch die Erzeuger: welche Quelle zu welcher Stunde liefert, wann Speicher laden und wann Strom übrig ist oder fehlt.
- „Passt alles zusammen?“ unter Netz › Analyse prüft für Stunden, Tage und Monate, ob Kraftwerke und Speicher zum Bedarf passen, und schlägt vor, was fehlt.
- „Alle kritischen Engpässe ausbauen“ zeigt danach eine Liste der neuen Bauvorhaben.
- Der Zeitverlauf unter Netz › Engpässe zeigt alle Energieformen, Kraftwerke und Speicher zusammen mit der Trafo-Grenze. Tippe hinein, um die Werte zu einer Stunde zu sehen.

**Verbessert**
- Netz › Engpässe erklärt jeden Stromausfall: wie viel fehlte, welche Orte betroffen waren, woran es lag und was hilft.
- Der Berater fasst einen Ausfall in einer Meldung zusammen, statt jede Station einzeln zu nennen.
- Der Berater meldet gefundene Flaschenhälse. Antippen führt direkt zum Ausbau.
- Leitungen werden beim Verstärken immer verdoppelt.
- Der Schaltplan markiert Orte ohne Strom mit einem roten Ring.

**Behoben**
- Nach einer Störung im Überlandnetz nannte das Spiel die falsche Ursache, und unter Engpässe stand nichts.
- Die Vorausschau meldete ständig zu kleine Umspannwerke. Jetzt zählen eigene Kraftwerke, Speicher, erforschte Technik und laufende Ausbauten mit.
- Bei einem Stromausfall zeigte die Eigenversorgung fälschlich bis zu 100 %.

## v0.7.2

Am Spiel selbst hat sich seit v0.7.0 nichts geändert.

**Verbessert**
- Fester Signierschlüssel: Spätere Updates installiert Obtainium einfach darüber, der Spielstand bleibt erhalten. Für diese Version musst du die alte App noch einmal deinstallieren.

## v0.7.0

**Neu**
- Technologiebaum mit 32 Techniken nach echtem Entwicklungsstand, vom Smart Meter bis zur Kernfusion.
- Preise für Gas, CO₂, Strom und Löhne schwanken, dazu kommen Netzentgelte, Krisen und wechselnde Weltlagen.
- Kartenebenen für Dach-PV, Wärmepumpen, Elektromobilität, private Speicher und Energiedichte.
- Netz › Analyse: Wer verbraucht wann Strom, und wie weit lässt er sich verschieben (Stunden, Tage, Monate)? Einzelne Zonen siehst du mit Smart Metern.
- Neue Speicher: Pumpspeicherwerk, Redox-Flow, Flüssigluft und Carnot-Batterie.
- Der Spielstand wird gespeichert, sobald du die App verlässt.

**Verbessert**
- Die Zurück-Taste schließt erst das Menü und beendet nicht gleich die App.
- Reparaturen gehen auch auf Kredit, der Knopf zeigt Preis und Dauer.
- Für Android 16 angepasst, alle Bibliotheken aktualisiert.

**Behoben**
- Der Leistungsregler zeigt die Einstellung richtig an.
- Speicher geben in den Diagrammen nicht mehr Strom ab, als sie geladen haben.

## v0.6.2

**Neu**
- Für jedes Kraftwerk legst du eine Regel fest, was am Lebensende passiert.
- Neubau auf dem Grund alter Anlagen ist günstiger als auf der grünen Wiese.

**Verbessert**
- Die Leistung lässt sich mit − und + genau einstellen.
- Die Legende ist eingeklappt und verdeckt die Karte nicht mehr.
- Alles Politische steht auf einer Seite.

## v0.6.1

**Verbessert**
- Erneuern wird erst angeboten, wenn ein Kraftwerk am Lebensende ist.
- Der Kopfbereich ist kompakter.

**Behoben**
- Die Statusleiste des Handys verdeckt den Kontostand nicht mehr.

## v0.6.0

**Neu**
- Kraftwerke bar, mit Kredit oder mit Bürgerbeteiligung bezahlen.
- Neue Kraftwerkstypen: Wasserkraft, Biogas und Geothermie.
- Das Spiel erklärt Probleme der Energiewende, sobald sie auftreten.

**Verbessert**
- Weniger Kleinteiliges: Kraftwerke stehen nur noch zentral am Umspannwerk.

## v0.5.3

**Neu**
- Kraftwerke altern. Du entscheidest über Revision, Umbau oder Rückbau.
- Nachbarorte fragen an, ob sie sich anschließen dürfen, statt automatisch dazuzukommen.

**Verbessert**
- Bei schlechter Versorgung ziehen Bewohner und Betriebe weg.

## v0.5.2

**Neu**
- Bei guter Arbeit wächst das Gebiet, das du verwaltest.

**Verbessert**
- Die App braucht deutlich weniger Akku.
- Größere Schrift in den Tabs, der Kontostand steht immer oben.

**Entfernt**
- Pfusch am Bau.

## v0.5.1

**Verbessert**
- Weniger Menüs: Engpässe stehen unter Netz, Planung und Bürger unter Politik.

## v0.5.0

**Neu**
- Forschung schaltet neue Technik frei, Automatik nimmt dir Routine ab.

**Verbessert**
- Größere Ausbauschritte für das späte Spiel.

## v0.4.2

**Neu**
- Engpässe zeigen, zu welcher Tages- und Jahreszeit es eng wird.

## v0.4.1

**Neu**
- Nach der Wiederwahl geht es in die nächste Runde.
- Engpass-Ansicht mit Schaltplan und Lösungen zum Antippen.
- Leitungen lassen sich verstärken.

**Verbessert**
- Die Zufriedenheit ergibt sich aus Gebühr, Netzsicherheit, CO₂ und Image.

## v0.4.0

**Neu**
- Wohngebiete, Gewerbe und Industrie siedeln sich sichtbar auf der Karte an.
- Wutbürger, Gegenmaßnahmen, CO₂-Bilanz und Eigenversorgung.
- Heimspeicher, Großbatterien und Saisonspeicher mit Förderung.

## v0.3.0

**Neu**
- Klares Ziel, ein Berater und Reparaturen für defekte Anlagen.
- Menüs zum Bauen, für Netz, Kosten und Planung.
- Politik beeinflusst Dach-PV, E-Autos, Wärmepumpen und Neubaugebiete.

## v0.2.0

**Neu**
- Erste spielbare Version mit der echten Karte von Goldhausen und drei Spannungsebenen.
- Leitungen, Trafos und Kraftwerke bauen, Gebühren festlegen.
- Installation und Updates über Obtainium.
