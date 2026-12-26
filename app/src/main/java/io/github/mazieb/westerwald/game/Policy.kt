package io.github.mazieb.westerwald.game

/**
 * Entwicklungen, die das Netz verändern und die die Gemeinde politisch beeinflussen kann.
 * [monthlyRate] ist der Zuwachs pro Monat bei „Laufen lassen“, bezogen auf die Spitzenlast
 * der Station (bei [COMMERCE] auf die Umland-Last, bei [SAVING] auf die gesamte Last).
 */
enum class Trend(val label: String, val effect: String, val monthlyRate: Double, val cap: Double) {
    PV(
        "Photovoltaik auf Dächern",
        "Erzeugt im Sommer Strom vor Ort und entlastet Trafos. Im Winter hilft sie kaum, und bei Mittagssonne fließt Strom zurück ins Netz.",
        0.008, 1.0,
    ),
    WALLBOX(
        "Wallboxen und E-Autos",
        "Mehr Verbrauch, vor allem abends. Ohne größere Trafos werden Ortsnetze eng.",
        0.011, 1.5,
    ),
    HEAT_PUMP(
        "Wärmepumpen",
        "Mehr Verbrauch, fast nur im Winter. Das ist genau dann, wenn die Solaranlagen nichts liefern.",
        0.009, 1.5,
    ),
    HOUSING(
        "Neue Wohngebiete",
        "Je mehr Bauland, desto öfter entstehen Neubaugebiete (auf der Karte sichtbar). Mehr Einwohner und Einnahmen, aber mehr Last und Bauwut.",
        0.0, 0.0,
    ),
    COMMERCE(
        "Gewerbe und Industrie",
        "Je mehr Flächen, desto öfter siedeln sich Betriebe an: Arbeitsplätze und Steuern, aber viel Last am Umspannwerk.",
        0.0, 0.0,
    ),
    HOME_STORAGE(
        "Heimspeicher und Großspeicher",
        "Netzdienliche Heimspeicher kappen Lastspitzen am Abend und im Winter. Dazu werden Großbatterien und Saisonspeicher beim Bauen günstiger (Stufe 2: −20 %, Stufe 3: −40 %).",
        0.003, 0.5,
    ),
    SAVING(
        "Stromsparen",
        "Senkt die Last überall und damit Engpässe, aber auch deine Einnahmen.",
        0.0025, 0.25,
    ),
}

/** Politische Stufen von 0 bis 3. Stufe 1 ist der Normalverlauf. */
object Policy {
    val levelNames = listOf("Bremsen", "Laufen lassen", "Fördern", "Stark fördern")
    const val DEFAULT_LEVEL = 1
    const val MAX_LEVEL = 3

    fun multiplier(level: Int): Double = level.coerceIn(0, MAX_LEVEL).toDouble()

    /** Kosten für das Programm in Mio. Euro pro Monat. */
    fun costMioPerMonth(trend: Trend, level: Int): Double = when (trend) {
        Trend.PV -> listOf(0.0, 0.0, 0.03, 0.08)
        Trend.WALLBOX -> listOf(0.0, 0.0, 0.02, 0.05)
        Trend.HEAT_PUMP -> listOf(0.0, 0.0, 0.04, 0.10)
        Trend.HOUSING -> listOf(0.0, 0.0, 0.01, 0.03)
        Trend.COMMERCE -> listOf(0.0, 0.0, 0.02, 0.05)
        Trend.HOME_STORAGE -> listOf(0.0, 0.0, 0.03, 0.08)
        Trend.SAVING -> listOf(0.0, 0.0, 0.02, 0.06)
    }[level.coerceIn(0, MAX_LEVEL)]

    /** Wirkung aufs Vertrauen des Bürgermeisters (Punkte auf den Zielwert pro Monat). */
    fun trustPerMonth(trend: Trend, level: Int): Double = when (trend) {
        Trend.PV -> listOf(-3.0, 0.0, 3.0, 6.0)
        Trend.WALLBOX -> listOf(-1.0, 0.0, 2.0, 3.0)
        Trend.HEAT_PUMP -> listOf(0.0, 0.0, 2.0, 1.0)
        Trend.HOUSING -> listOf(-2.0, 0.0, 1.0, 0.0) // Bauland ärgert niemanden direkt; Bauwut kommt über die Wutbürger
        Trend.COMMERCE -> listOf(-2.0, 0.0, 2.0, 1.0) // Arbeitsplätze freuen den Bürgermeister
        Trend.HOME_STORAGE -> listOf(0.0, 0.0, 1.0, 2.0)
        Trend.SAVING -> listOf(0.0, 0.0, 2.0, 3.0)
    }[level.coerceIn(0, MAX_LEVEL)]
}

data class ForecastPoint(
    val month: Int,
    /** Spitzenlast aller Verbraucher inklusive Umland. */
    val demandKw: Int,
    /** Erzeugung der Dach-PV in diesem Monat. */
    val pvKw: Int,
    /** Was Kraftwerke und Speicher hinter dem Umspannwerk liefern können. */
    val localKw: Int,
    /** Was über die Umspannwerke kommen muss: Last ohne Dach-PV, Kraftwerke und Speicher vor Ort. */
    val netKw: Int,
    /** Dasselbe in einer Dunkelflaute, die es nur von November bis Februar gibt. */
    val lullNetKw: Int,
    /** Gesamte Trafo-Leistung der Umspannwerke. */
    val substationKw: Int,
)

data class StationOverload(val stationId: String, val firstMonth: Int)

/** Vorausschau auf die Last bei der gerade gewählten Politik, ohne Zufall. Laufende Bauvorhaben zählen ab ihrer Fertigstellung. */
object Planner {
    private const val LULL = 0.25

    /** Kälte- und Hitzewellen gehören nicht in eine Vorausschau. */
    private fun calm(state: GameState) = state.copy(market = state.market.copy(events = emptyMap()))

    /** Trafo mit erforschter Technik und den Ausbauten, die in [ahead] Monaten fertig sind. */
    private fun trafoKw(s: GameState, st: Station, ahead: Int): Int = GameEngine.effTrafoKw(s, st.copy(
        transformerKw = st.transformerKw + s.projects.filter { it.monthsLeft <= ahead }
            .sumOf { p -> (p.order as? BuildOrder.UpgradeTransformer)?.takeIf { it.stationId == st.id }?.addKw ?: 0 },
    ))

    /** Mögliche Einspeisung hinter dem Umspannwerk. Gas und Kohle speisen davor ein. Defekte Anlagen gelten als bald repariert. */
    private fun localKw(s: GameState, ahead: Int): Double {
        val sub = StationKind.SUBSTATION
        fun kw(type: PlantType, capacityKw: Int, stationId: String) = if (Placement.voltage(type, sub) != Voltage.MV || Ground.isFar(s, stationId)) 0.0
        else capacityKw * GameEngine.avail(s, type) * Ground.siteYield(s, type, stationId) * (if (type == PlantType.SEASONAL) GameEngine.seasonalCharge(s) else 1.0)
        val gone = s.projects.filter { it.monthsLeft <= ahead }.mapNotNull { (it.order as? BuildOrder.Decommission)?.plantId }.toSet()
        return s.plants.filter { it.id !in gone }.sumOf { kw(it.type, it.capacityKw, it.stationId) } +
            s.projects.filter { it.monthsLeft <= ahead }.sumOf { p -> (p.order as? BuildOrder.BuildPlant)?.let { kw(it.type, it.capacityKw, it.stationId) } ?: 0.0 }
    }

    fun forecast(state: GameState, months: Int = 36): List<ForecastPoint> {
        val out = mutableListOf<ForecastPoint>()
        var s = calm(state)
        repeat(months) { ahead ->
            val secondary = s.stations.filter { it.kind == StationKind.SECONDARY }
            val ext = s.stations.filter { it.kind == StationKind.SUBSTATION }
            val demand = secondary.sumOf { GameEngine.stationLoadKw(s, it.id) } + ext.sumOf { GameEngine.externalLoadKw(s, it) }
            fun pv(x: GameState) = secondary.sumOf { GameEngine.stationPvKw(x, it.id) }
            val local = localKw(s, ahead)
            val net = (demand - pv(s) - local).coerceAtLeast(0.0)
            val lull = if (s.monthOfYear in listOf(10, 11, 0, 1)) s.copy(renewFactor = LULL) else s
            out += ForecastPoint(
                s.month, demand.toInt(), pv(s).toInt(), local.toInt(), net.toInt(),
                (demand - pv(lull) - localKw(lull, ahead)).coerceAtLeast(0.0).toInt(), ext.sumOf { trafoKw(s, it, ahead) },
            )
            s = GameEngine.advanceTrends(s).copy(month = s.month + 1)
        }
        return out
    }

    /** Erster Monat, in dem die Netto-Last die Umspannwerke übersteigt, oder null. */
    fun firstSubstationOverload(points: List<ForecastPoint>): Int? =
        points.firstOrNull { it.netKw > it.substationKw }?.month

    /** Ortsnetzstationen, deren Trafo ohne weiteren Ausbau in den nächsten [months] Monaten zu klein wird. */
    fun stationOverloads(state: GameState, months: Int = 36): List<StationOverload> {
        val result = mutableMapOf<String, Int>()
        var s = calm(state)
        val secondary = state.stations.filter { it.kind == StationKind.SECONDARY }
        repeat(months) { ahead ->
            for (st in secondary) {
                if (st.id in result) continue
                if (GameEngine.stationLoadKw(s, st.id) - GameEngine.stationPvKw(s, st.id) > trafoKw(s, st, ahead)) result[st.id] = s.month
            }
            s = GameEngine.advanceTrends(s).copy(month = s.month + 1)
        }
        return result.map { StationOverload(it.key, it.value) }.sortedBy { it.firstMonth }
    }
}
