package io.github.mazieb.westerwald.game

/** Technologien, die man erforscht. Sie wirken dauerhaft und machen größeren Ausbau und Automatik möglich. */
enum class Tech(val label: String, val effect: String, val costMio: Double, val months: Int, val requires: Tech?) {
    SMART_METER(
        "Smart Meter und Leitsystem",
        "Schaltet die Automatik frei (Reparaturen und vorausschauender Ausbau). Verschiebt außerdem 3 % der Last.",
        1.0, 6, null,
    ),
    HT_CONDUCTORS(
        "Hochtemperatur-Leiterseile",
        "Alle Leitungen tragen 25 % mehr, ohne dass du sie verstärken musst.",
        3.0, 12, null,
    ),
    REGULATED_TRAFO(
        "Regelbare Ortsnetztrafos",
        "Ortsnetz-Trafos tragen 15 % mehr. Trafo-Ausbau wird 20 % günstiger.",
        2.0, 9, SMART_METER,
    ),
    VPP(
        "Virtuelles Kraftwerk",
        "Heimspeicher und Batterien werden gebündelt gesteuert: Heimspeicher kappen 55 % statt 35 %, Großbatterien liefern 50 % mehr.",
        2.5, 9, SMART_METER,
    ),
    V2G(
        "Auto-Akkus speisen zurück (V2G)",
        "Elektroautos geben Strom ans Netz zurück: Wallboxen erhöhen die Spitze nur noch zu 60 %.",
        3.0, 12, VPP,
    ),
    AGRI_PV(
        "Agri-PV und Schwimm-PV",
        "Solaranlagen werden 30 % günstiger und Dach-PV wächst 30 % schneller.",
        2.0, 9, null,
    ),
    HYDROGEN(
        "Elektrolyse und Wasserstoff",
        "Saisonspeicher werden 30 % günstiger und laden schon mit weniger Überschuss.",
        4.0, 18, null,
    ),
    FORECAST_AI(
        "KI-Prognose und Wartung",
        "Bauteile fallen 40 % seltener aus.",
        3.0, 12, SMART_METER,
    ),
}
