package org.example.starter.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

/** Feste Spielregeln und Startwerte. Alles hier ist zum Ausprobieren gedacht und wird noch justiert. */
object Rules {
    const val HOURS_PER_MONTH = 720

    /** Gebühr in Euro pro MWh, bei der Bewohner neutral sind. */
    const val REFERENCE_FEE = 100
    const val MIN_FEE = 0
    const val MAX_FEE = 300

    /** Höchstens so viel Stimmungsabzug durch Gebühren bzw. Dreck. */
    const val FEE_PENALTY_MAX = 40.0
    /** Stimmungsabzug pro Anteil nicht gelieferten Stroms (0.15 unversorgt ergibt 30 Punkte), höchstens: */
    const val BLACKOUT_PENALTY_PER_FRACTION = 200.0
    const val BLACKOUT_PENALTY_MAX = 70.0
    const val POLLUTION_PENALTY_MAX = 40.0

    /** Anteil des Dreck-Werts eines Nachbarorts (über eine Leitung verbunden). */
    const val NEIGHBOUR_POLLUTION_WEIGHT = 0.4

    /** Wie schnell sich Stimmung und Vertrauen dem Zielwert nähern (Anteil pro Monat). */
    const val MOOD_RATE = 0.25
    const val MAYOR_RATE = 0.10
    const val DEBT_TRUST_PENALTY = 15.0

    const val START_MOOD = 70.0
    const val START_MAYOR_TRUST = 70.0
    const val REELECTION_TRUST = 60.0
    const val BANKRUPTCY_LIMIT_MIO = -50.0

    /** Pfusch: Bauzeit wird mit diesem Faktor multipliziert, das Ausfallrisiko mit dem anderen. */
    const val SHODDY_TIME_FACTOR = 0.5
    const val SHODDY_RISK_FACTOR = 6.0

    /** Monatliche Grundwahrscheinlichkeit eines Ausfalls bei solider Bauweise. */
    const val PLANT_FAILURE_RISK = 0.004
    const val LINE_FAILURE_RISK = 0.003

    /** Kosten in Mio. Euro pro MW und km Leitung. */
    const val LINE_COST_PER_MW_KM = 0.02
    const val LINE_UPKEEP_PER_MW_KM = 0.00001

    const val MAX_PLANT_MW = 500
    const val MAX_LINE_MW = 1000

    /** Jahreszeit: +1 im Januar, -1 im Juli. */
    fun seasonFactor(monthOfYear: Int): Double = cos(2 * PI * monthOfYear / 12.0)

    /** Der Bedarf schwankt um diesen Anteil mit den Jahreszeiten (Winter höher). */
    const val DEMAND_SEASON_AMPLITUDE = 0.15

    fun lineBuildMonths(lengthKm: Double): Int = 4 + kotlin.math.ceil(lengthKm / 5.0).toInt()
}

enum class PlantType(
    val label: String,
    /** Baukosten in Mio. Euro pro MW. */
    val buildCostPerMw: Double,
    /** Fixkosten in Mio. Euro pro MW und Monat. */
    val upkeepPerMwMonth: Double,
    /** Brennstoffkosten in Euro pro MWh. */
    val marginalCostPerMwh: Int,
    val buildMonths: Int,
    /** Dreck pro 100 MW, die tatsächlich erzeugt werden. */
    val pollutionPer100Mw: Double,
) {
    COAL("Kohlekraftwerk", 1.5, 0.004, 40, 36, 30.0),
    GAS("Gaskraftwerk", 0.9, 0.003, 90, 18, 10.0),
    WIND("Windpark", 1.6, 0.002, 0, 12, 2.0),
    SOLAR("Solarpark", 0.9, 0.001, 0, 6, 0.0);

    /** Anteil der Nennleistung, der im Durchschnitt des jeweiligen Monats nutzbar ist. */
    fun availability(monthOfYear: Int): Double {
        val season = Rules.seasonFactor(monthOfYear)
        return when (this) {
            COAL, GAS -> 0.90
            WIND -> 0.30 + 0.08 * season
            SOLAR -> 0.12 - 0.08 * season
        }
    }
}

enum class Quality { SOLID, SHODDY }

data class Town(
    val id: String,
    val name: String,
    /** Position auf der Karte in km. */
    val xKm: Double,
    val yKm: Double,
    val population: Int,
    /** Grundbedarf in MW (ohne Jahreszeit). */
    val baseDemandMw: Double,
)

data class Line(
    val id: Int,
    val from: String,
    val to: String,
    val capacityMw: Int,
    val lengthKm: Double,
    val quality: Quality = Quality.SOLID,
    val outageMonthsLeft: Int = 0,
)

data class Plant(
    val id: Int,
    val type: PlantType,
    val townId: String,
    val capacityMw: Int,
    val quality: Quality = Quality.SOLID,
    val outageMonthsLeft: Int = 0,
)

sealed interface BuildOrder {
    data class BuildLine(val from: String, val to: String, val capacityMw: Int) : BuildOrder
    data class BuildPlant(val type: PlantType, val townId: String, val capacityMw: Int) : BuildOrder
}

data class Project(
    val id: Int,
    val order: BuildOrder,
    val quality: Quality,
    val monthsLeft: Int,
    val costMio: Double,
)

enum class Outcome { RUNNING, REELECTED, VOTED_OUT, BANKRUPT }

data class LevelConfig(
    val name: String,
    val towns: List<Town>,
    val lines: List<Line>,
    val plants: List<Plant>,
    val startBudgetMio: Double,
    val startFeePerMwh: Int,
    /** Länge der Amtszeit in Monaten, danach ist Wahl. */
    val termMonths: Int,
    /** Wachstum des Strombedarfs pro Monat (0.003 = 0,3 %). */
    val demandGrowthPerMonth: Double,
)

data class GameState(
    val levelName: String,
    /** Anzahl bereits gespielter Monate. 0 entspricht dem Januar. */
    val month: Int,
    val budgetMio: Double,
    val feePerMwh: Int,
    val towns: List<Town>,
    val lines: List<Line>,
    val plants: List<Plant>,
    val projects: List<Project>,
    val mood: Map<String, Double>,
    val mayorTrust: Double,
    val nextId: Int,
    val termMonths: Int,
    val demandGrowthPerMonth: Double,
    val outcome: Outcome = Outcome.RUNNING,
) {
    val monthOfYear: Int get() = month % 12

    fun town(id: String): Town? = towns.firstOrNull { it.id == id }

    /** Mit der Einwohnerzahl gewichtete Durchschnittsstimmung. */
    val averageMood: Double
        get() {
            val total = towns.sumOf { it.population }.toDouble()
            if (total == 0.0) return 0.0
            return towns.sumOf { (mood[it.id] ?: 0.0) * it.population } / total
        }

    /** Ärger des Bürgermeisters: das Gegenstück zum Vertrauen. */
    val mayorAnger: Double get() = 100.0 - mayorTrust
}

fun distanceKm(a: Town, b: Town): Double = hypot(a.xKm - b.xKm, a.yKm - b.yKm)
