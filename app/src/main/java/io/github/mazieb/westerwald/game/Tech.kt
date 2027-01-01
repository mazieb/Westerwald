package io.github.mazieb.westerwald.game

/** Reifegrad einer Technik nach heutigem Stand (Ende 2026). Quellen: docs/TECHNIK.md. */
enum class TechStage(val label: String) {
    IN_USE("im Einsatz"),
    ROLLOUT("im Anlauf"),
    /** Forschung kann Rückschläge erleiden und dauert dann länger. */
    RESEARCH("in der Forschung"),
}

enum class TechBranch(val label: String) {
    GRID("Netz"), DIGITAL("Digital und Markt"), STORAGE("Speicher"), POWER("Erzeugung"), HEAT("Wärme und Gase"),
}

/**
 * Der Technologiebaum. [tier] ist die Spalte und [lane] die Zeile in der Darstellung.
 * [fromMonth]: vorher ist die Technik nicht marktreif. Ein Spieljahr steht grob für drei echte Jahre.
 */
enum class Tech(
    val label: String, val branch: TechBranch, val stage: TechStage, val tier: Int, val lane: Int,
    val costMio: Double, val months: Int, val fromMonth: Int, private val needs: List<String>,
    val effect: String, val today: String,
) {
    LINE_MONITORING("Leitungs-Sensoren", TechBranch.GRID, TechStage.IN_USE, 0, 0, 0.8, 4, 0, emptyList(),
        "Leitungen tragen 10 % mehr, weil Wetter und Temperatur gemessen werden.",
        "Bei Wind und Kälte kühlen Seile besser und dürfen mehr Strom tragen. Netzbetreiber nutzen das bereits."),
    HT_CONDUCTORS("Hitzefeste Leiterseile", TechBranch.GRID, TechStage.IN_USE, 1, 0, 3.0, 12, 0, listOf("LINE_MONITORING"),
        "Leitungen tragen weitere 25 % mehr, ohne neue Trasse.",
        "Neue Seile auf alten Masten: Der Netzentwicklungsplan rechnet fest damit."),
    SUPERCONDUCTOR("Supraleiter", TechBranch.GRID, TechStage.RESEARCH, 3, 0, 10.0, 24, 96, listOf("HT_CONDUCTORS", "GRID_BOOSTER"),
        "Leitungen +30 %, Trafos +15 %.",
        "In München läuft seit 2024 eine Teststrecke für ein 110-kV-Kabel. Geplant sind 15 km, gebaut sind sie noch nicht."),
    REGULATED_TRAFO("Regelbare Ortsnetztrafos", TechBranch.GRID, TechStage.IN_USE, 1, 1, 2.0, 9, 0, listOf("SMART_METER"),
        "Ortsnetz-Trafos tragen 15 % mehr, Trafo-Ausbau wird 20 % günstiger.",
        "Sie halten die Spannung, wenn mittags viel Solarstrom zurückfließt. Technisch ausgereift, aber noch nicht überall."),
    GRID_BOOSTER("Netzbooster", TechBranch.GRID, TechStage.ROLLOUT, 2, 1, 4.0, 12, 24, listOf("LINE_MONITORING", "VPP"),
        "Leitungen und Trafos dürfen 10 % höher ausgelastet werden.",
        "Eine Großbatterie springt ein, wenn eine Leitung ausfällt. In Kupferzell entsteht eine Anlage mit 250 MW."),
    SELF_HEALING("Selbstheilendes Netz", TechBranch.GRID, TechStage.RESEARCH, 3, 1, 6.0, 18, 84, listOf("FORECAST_AI", "GRID_FORMING"),
        "Defekte fallen 40 % seltener an und beheben sich in 3 statt 6 Monaten.",
        "Schalter und Sensoren finden Fehler selbst und versorgen Häuser über Umwege. Erste Ortsnetze werden dafür digitalisiert."),

    SMART_METER("Smart Meter und Leitsystem", TechBranch.DIGITAL, TechStage.IN_USE, 0, 2, 1.0, 6, 0, emptyList(),
        "Schaltet den Wartungsvertrag und Verträge mit Tag- und Nachtpreis frei, senkt die Lastspitze um 3 %.",
        "Der Rollout hängt: Ende 2025 hatten erst rund 1,1 von 4,7 Millionen Pflichtfällen ein Gerät. Die Bundesnetzagentur geht gegen säumige Betreiber vor."),
    FORECAST_AI("KI-Prognose und Wartung", TechBranch.DIGITAL, TechStage.IN_USE, 1, 2, 3.0, 12, 0, listOf("SMART_METER"),
        "Bauteile fallen 40 % seltener aus.",
        "Sensoren melden Schäden, bevor etwas kaputtgeht. Wind- und Solarprognosen sind heute Standard."),
    ROBOTICS("Drohnen und Vorfertigung", TechBranch.DIGITAL, TechStage.ROLLOUT, 2, 2, 3.5, 12, 36, listOf("FORECAST_AI"),
        "Bauen kostet 10 % weniger und geht 20 % schneller. Hilft gegen Fachkräftemangel.",
        "Es fehlen über 18.000 Bauelektriker. Fertige Trafostationen und Drohnen sparen Arbeitszeit."),
    DYNAMIC_TARIFF("Dynamische Tarife", TechBranch.DIGITAL, TechStage.ROLLOUT, 1, 3, 1.5, 6, 0, listOf("SMART_METER"),
        "Dynamische Verträge möglich. Lastspitze in den Ortsnetzen −5 %, Netzentgelt für die Spitze −10 %.",
        "Wallboxen und Wärmepumpen dürfen kurz gedimmt werden (§ 14a), dafür sinkt das Netzentgelt. Zeitvariable Entgelte gibt es seit 2025."),
    DEMAND_RESPONSE("Lastmanagement Industrie", TechBranch.DIGITAL, TechStage.ROLLOUT, 2, 3, 2.5, 9, 24, listOf("DYNAMIC_TARIFF"),
        "Abschaltbare Verträge für die Industrie möglich. Die Last am Umspannwerk sinkt um 8 %.",
        "Betriebe verschieben Verbrauch in günstige Stunden. Alte Rabatte für gleichmäßigen Verbrauch stehen dem noch im Weg."),
    ENERGY_SHARING("Energy Sharing", TechBranch.DIGITAL, TechStage.ROLLOUT, 2, 4, 1.0, 6, 12, listOf("DYNAMIC_TARIFF"),
        "Dach-PV wächst 20 % schneller, der Bürgermeister vertraut dir etwas mehr.",
        "Seit Juni 2026 dürfen Nachbarn Strom teilen. Weil volle Netzentgelte anfallen, lohnt es sich bisher kaum."),

    VPP("Virtuelles Kraftwerk", TechBranch.STORAGE, TechStage.IN_USE, 1, 5, 2.5, 9, 0, listOf("SMART_METER"),
        "Heimspeicher kappen 55 % statt 35 % ihrer Leistung, Großbatterien liefern 50 % mehr.",
        "Viele kleine Anlagen werden per Software gebündelt und handeln gemeinsam am Strommarkt."),
    V2G("Auto-Akkus speisen zurück", TechBranch.STORAGE, TechStage.ROLLOUT, 2, 5, 3.0, 12, 24, listOf("VPP"),
        "Wallboxen erhöhen die Spitze nur noch zu 60 %.",
        "Seit 2026 gibt es erste Angebote für Privatkunden. Um doppelte Netzentgelte wurde lange gestritten."),
    SODIUM_BATTERY("Natrium-Akkus", TechBranch.STORAGE, TechStage.ROLLOUT, 0, 6, 2.0, 9, 12, emptyList(),
        "Großbatterien werden 25 % günstiger.",
        "Sie brauchen kein Lithium. Die Serienfertigung für Netzspeicher lief 2026 an."),
    GRID_FORMING("Netzbildende Speicher", TechBranch.STORAGE, TechStage.ROLLOUT, 1, 6, 2.5, 9, 12, listOf("SODIUM_BATTERY"),
        "Störungen im Überlandnetz treffen dich halb so oft. Batterien verdienen mit Systemdiensten Geld.",
        "Früher hielten schwere Generatoren den Takt im Netz. Seit 2026 werden Batterien für diese Momentanreserve bezahlt."),
    IRON_AIR("Eisen-Luft-Akku", TechBranch.STORAGE, TechStage.ROLLOUT, 2, 6, 4.0, 15, 48, listOf("GRID_FORMING"),
        "Großbatterien liefern 25 % mehr und halten Dunkelflauten durch: Wind und Solar brechen nur halb so stark ein.",
        "Eisen rostet und entrostet wieder, das reicht für rund 100 Stunden. Erste Anlagen sollen 2027 ans Netz."),
    REDOX_FLOW("Redox-Flow-Speicher", TechBranch.STORAGE, TechStage.ROLLOUT, 0, 7, 1.5, 9, 0, emptyList(),
        "Schaltet den Redox-Flow-Speicher frei: rund 10 Stunden Vorrat und mehr Lebensdauer als eine Großbatterie.",
        "Die Energie steckt in Tanks mit Flüssigkeit. Beim Fraunhofer ICT in Pfinztal speist seit 2025 eine große Testanlage ins Netz ein. Noch ist die Technik teurer als Lithium."),
    LIQUID_AIR("Flüssigluftspeicher", TechBranch.STORAGE, TechStage.ROLLOUT, 1, 7, 2.5, 12, 24, listOf("REDOX_FLOW"),
        "Schaltet den Flüssigluftspeicher frei: rund 12 Stunden Vorrat, braucht keinen Berg.",
        "Strom kühlt Luft, bis sie flüssig ist. Beim Verdampfen treibt sie eine Turbine an. Bei Manchester entsteht eine Anlage mit 50 MW und 300 MWh."),
    CARNOT("Carnot-Batterie", TechBranch.STORAGE, TechStage.RESEARCH, 2, 7, 4.0, 18, 60, listOf("LIQUID_AIR"),
        "Schaltet die Carnot-Batterie frei: günstig und mit rund 24 Stunden Vorrat, verliert aber mehr als die Hälfte des Stroms.",
        "Strom wird als Wärme in Salz gespeichert und später wieder zu Strom. Das DLR betreibt in Stuttgart eine Pilotanlage."),
    MINE_PUMPED("Pumpspeicher unter Tage", TechBranch.STORAGE, TechStage.RESEARCH, 3, 7, 5.0, 18, 72, listOf("ROBOTICS"),
        "Pumpspeicherwerke werden 35 % günstiger, und vor Ort passen 30 statt 10 MW, weil alte Bergwerke als Becken dienen. Im Ruhrgebiet werden große Anlagen möglich.",
        "Grubenwasser und Statik machen Probleme. In Bottrop scheiterte ein Projekt, die TU Chemnitz forscht bis 2027 an kleinen Anlagen."),

    AGRI_PV("Agri-PV und Schwimm-PV", TechBranch.POWER, TechStage.IN_USE, 0, 8, 2.0, 9, 0, emptyList(),
        "Solaranlagen werden 30 % günstiger und brauchen nur halb so viel Fläche. Dach-PV wächst 30 % schneller.",
        "Solarmodule über Feldern und auf Seen nutzen die Fläche doppelt."),
    TANDEM_PV("Tandem-Solar", TechBranch.POWER, TechStage.ROLLOUT, 2, 8, 4.0, 15, 48, listOf("AGRI_PV"),
        "Solaranlagen und Dach-PV liefern 25 % mehr.",
        "Perowskit auf Silizium schafft im Labor rund 35 %, Module etwa 27 %. Offen ist, wie lange sie halten."),
    BIG_WIND("Große Windräder", TechBranch.POWER, TechStage.IN_USE, 0, 9, 2.0, 9, 0, emptyList(),
        "Windparks liefern an Land 15 % und auf See 10 % mehr.",
        "Moderne Anlagen leisten 6 bis 7 MW. Eine ersetzt mehrere alte."),
    HIGH_WIND("Höhenwind", TechBranch.POWER, TechStage.RESEARCH, 2, 9, 5.0, 18, 60, listOf("BIG_WIND"),
        "Windparks liefern weitere 20 % mehr.",
        "In der Lausitz steht seit Herbst 2026 ein 365 m hoher Prototyp. Die Flugdrachen-Firma SkySails musste dagegen aufgeben."),
    SMR("Kleine Kernreaktoren (SMR)", TechBranch.POWER, TechStage.RESEARCH, 3, 10, 8.0, 24, 108, listOf("ROBOTICS"),
        "Schaltet den Kraftwerkstyp SMR für Standorte mit Kühlwasser frei (Lausitz, Oberrhein): verlässlich und CO₂-arm, aber extrem teuer und umstritten.",
        "Kanadas Vorreiter ist verspätet und teurer als geplant. In Deutschland ist der Bau verboten, das Spiel nimmt eine Gesetzesänderung an."),
    FUSION("Kernfusion", TechBranch.POWER, TechStage.RESEARCH, 4, 10, 15.0, 36, 168, listOf("SUPERCONDUCTOR"),
        "Schaltet den Kraftwerkstyp Fusion im Alpenvorland frei.",
        "Noch hat kein Reaktor Strom geliefert. Ein deutsches Start-up will 2031 mehr Energie gewinnen als hineinstecken. Kosten kennt niemand."),

    DISTRICT_HEAT("Großwärmepumpen", TechBranch.HEAT, TechStage.IN_USE, 0, 11, 2.5, 12, 0, emptyList(),
        "Wärmepumpen belasten das Netz 30 % weniger.",
        "Eine große Wärmepumpe am Fluss oder Klärwerk heizt über Rohre ganze Viertel und nutzt Wärmespeicher."),
    DEEP_GEO("Tiefe Geothermie", TechBranch.HEAT, TechStage.ROLLOUT, 1, 11, 4.0, 15, 36, listOf("DISTRICT_HEAT"),
        "Geothermie wird 35 % günstiger. Vor Ort sind 20 statt 6 MW möglich, am Oberrhein und im Alpenvorland doppelt so viel wie bisher.",
        "In Geretsried liefert seit Ende 2025 ein geschlossener Kreislauf Strom, in den USA seit 2026 das erste große gefrackte Feld."),
    HYDROGEN("Elektrolyse", TechBranch.HEAT, TechStage.ROLLOUT, 0, 12, 4.0, 18, 12, emptyList(),
        "Saisonspeicher werden 30 % günstiger und laden schon mit weniger Überschuss.",
        "Strom spaltet Wasser in Wasserstoff. Der Markt wächst langsamer als erhofft."),
    H2_NET("Wasserstoffnetz", TechBranch.HEAT, TechStage.ROLLOUT, 2, 12, 5.0, 18, 60, listOf("HYDROGEN"),
        "Gaskraftwerke stoßen 70 % weniger CO₂ aus, Gaskrisen treffen sie nur halb.",
        "Von 9.040 geplanten Kilometern sind rund 540 in Betrieb. Es fehlen noch Erzeuger und Abnehmer."),
    CARBON_CAPTURE("CO₂-Abscheidung", TechBranch.HEAT, TechStage.ROLLOUT, 3, 12, 5.0, 18, 72, listOf("H2_NET"),
        "Kohle und Gas stoßen 60 % weniger CO₂ aus, ihr Strom kostet 10 € pro MWh mehr.",
        "CO₂ wird aufgefangen und unter der Nordsee gespeichert. Das braucht selbst viel Energie.");

    val requires: List<Tech> by lazy { needs.map { valueOf(it) } }

    companion object {
        /** So viele Forschungsprojekte laufen höchstens gleichzeitig. */
        const val MAX_PARALLEL = 2
        const val SETBACK_CHANCE = 0.35
        const val SETBACK_MONTHS = 6
    }
}
