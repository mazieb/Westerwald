package io.github.mazieb.westerwald.game

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlinx.serialization.Serializable

/** Feste Spielregeln und Startwerte. Alles hier ist zum Ausprobieren gedacht und wird noch justiert. */
object Rules {
    const val HOURS_PER_MONTH = 720

    /** Mittlere Auslastung gegenüber der Spitzenlast. Damit wird aus Leistung die Energie für Umsatz und Kosten. */
    const val LOAD_FACTOR = 0.6

    const val MIN_FEE = 0
    const val MAX_FEE = 300

    const val FEE_PENALTY_MAX = 40.0
    const val POLLUTION_PENALTY_MAX = 40.0

    /** Stimmungsabzug pro Anteil nicht gelieferten Stroms (0.15 unversorgt ergibt 30 Punkte), höchstens: */
    const val BLACKOUT_PENALTY_PER_FRACTION = 200.0
    const val BLACKOUT_PENALTY_MAX = 70.0

    /** Wie schnell sich Stimmung und Vertrauen dem Zielwert nähern (Anteil pro Monat). */
    const val MOOD_RATE = 0.25
    const val MAYOR_RATE = 0.10
    const val DEBT_TRUST_PENALTY = 15.0

    const val START_MOOD = 70.0
    const val START_MAYOR_TRUST = 70.0
    const val REELECTION_TRUST = 75.0
    const val BANKRUPTCY_LIMIT_MIO = -5.0

    /** Monatliche Grundwahrscheinlichkeit eines Ausfalls. */
    const val PLANT_FAILURE_RISK = 0.004
    const val LINE_FAILURE_RISK = 0.003
    const val TRANSFORMER_FAILURE_RISK = 0.002

    /** Ein Defekt heilt von allein erst nach so vielen Monaten. Eine Reparatur dauert einen Monat. */
    const val OUTAGE_MONTHS = 6
    const val REPAIR_MONTHS = 1

    /** Reparaturkosten als Anteil der Baukosten, mindestens aber: */
    const val REPAIR_COST_FRACTION = 0.1
    const val REPAIR_COST_MIN_MIO = 0.02

    /** Der Bedarf schwankt um diesen Anteil mit den Jahreszeiten (Winter höher). */
    const val DEMAND_SEASON_AMPLITUDE = 0.12

    /** Jahreszeit: +1 im Januar, -1 im Juli. */
    fun seasonFactor(monthOfYear: Int): Double = cos(2 * PI * monthOfYear / 12.0)
}

/** Spannungsebenen. Sie bestimmen, wie die Karte beim Zoomen aufgebaut wird. */
enum class Voltage(val label: String) {
    /** Hochspannung, Überlandnetz. */
    HV("110 kV"),

    /** Mittelspannung, Ortsverteilnetz. */
    MV("20 kV"),

    /** Niederspannung, Hausanschlüsse. */
    LV("0,4 kV"),
}

enum class StationKind(val label: String) {
    /** Übergabe aus dem Überlandnetz. */
    INFEED("Netzeinspeisung"),

    /** Umspannwerk 110/20 kV. */
    SUBSTATION("Umspannwerk"),

    /** Ortsnetzstation 20/0,4 kV. */
    SECONDARY("Ortsnetzstation"),
}

enum class PlantType(
    val label: String,
    val letter: String,
    /** Baukosten in Mio. Euro pro MW. */
    val buildCostPerMw: Double,
    /** Fixkosten in Mio. Euro pro MW und Monat. */
    val upkeepPerMwMonth: Double,
    /** Brennstoff, Betriebsmittel und Verschleiß in Euro pro MWh. */
    val marginalCostPerMwh: Int,
    val buildMonths: Int,
    /** Belästigung der Anwohner pro erzeugtem MW im Nahbereich. */
    val pollutionPerMw: Double,
    /** Bis zu dieser Entfernung (Meter) stört das Kraftwerk, die Wirkung nimmt mit der Entfernung ab. */
    val pollutionRadiusM: Double,
) {
    COAL("Kohlekraftwerk", "K", 1.5, 0.004, 40, 36, 3.0, 2500.0),
    GAS("Gaskraftwerk", "G", 0.9, 0.003, 60, 18, 1.0, 1500.0),
    WIND("Windpark", "W", 1.4, 0.0012, 5, 12, 0.6, 1000.0),
    SOLAR("Solaranlage", "S", 0.7, 0.0008, 3, 6, 0.0, 0.0),
    /** Großbatterie: speist zu Spitzenzeiten ein, lädt bei Überschuss. Stabilisiert das Netz. */
    BATTERY("Großbatterie", "B", 0.6, 0.002, 15, 9, 0.0, 0.0),
    /** Saisonspeicher (Wasserstoff): Sommerstrom für den Winter. Braucht Erzeugungsüberschuss zum Laden. */
    SEASONAL("Saisonspeicher", "H", 1.8, 0.003, 50, 18, 0.0, 0.0),
    /** Pumpspeicher: teuer und langsam gebaut, hält dafür Jahrzehnte. */
    PUMPED("Pumpspeicherwerk", "P", 1.9, 0.002, 18, 42, 0.2, 800.0),
    /** Redox-Flow-Batterie: Energie steckt in Tanks und lässt sich unabhängig von der Leistung vergrößern. */
    FLOW("Redox-Flow-Speicher", "T", 0.9, 0.002, 20, 12, 0.0, 0.0),
    /** Flüssigluftspeicher: Luft wird tiefgekühlt und treibt beim Verdampfen eine Turbine an. */
    LIQUID_AIR("Flüssigluftspeicher", "A", 1.1, 0.003, 26, 18, 0.0, 0.0),
    /** Carnot-Batterie: speichert Strom als Wärme in Salz und macht daraus wieder Strom. */
    CARNOT("Carnot-Batterie", "C", 0.8, 0.003, 34, 15, 0.0, 0.0),
    /** Laufwasserkraft: gleichmäßig, im Winter und Frühjahr stärker, aber nur wo ein Fluss ist. */
    HYDRO("Wasserkraft", "L", 2.2, 0.001, 4, 24, 0.3, 500.0),
    /** Biogas: regelbar und fast klimaneutral, aber Geruch und Brennstoff (Mais, Gülle) kosten. */
    BIOGAS("Biogasanlage", "M", 1.4, 0.004, 55, 15, 1.2, 1200.0),
    /** Geothermie: Grundlast ohne CO₂, aber sehr teuer und langsam zu bauen. */
    GEOTHERMAL("Geothermie", "E", 4.5, 0.003, 8, 36, 0.4, 800.0),
    /** Kleiner Kernreaktor: verlässlich, aber sehr teuer und umstritten. Erst nach Forschung. */
    SMR("Kleiner Kernreaktor", "R", 8.5, 0.012, 12, 48, 1.5, 3000.0),
    /** Fusion: Kosten und Zeitplan sind reine Annahmen. */
    FUSION("Fusionskraftwerk", "F", 10.0, 0.010, 5, 48, 0.0, 0.0),
    /** Anteil an einem Windpark auf See: viel mehr Wind, aber teuer und nur über das Überlandnetz erreichbar. */
    OFFSHORE("Offshore-Windpark", "O", 2.8, 0.0022, 6, 30, 0.0, 0.0);

    /** Diese Technik muss erforscht sein, bevor man bauen darf. */
    val unlockedBy: Tech?
        get() = when (this) {
            SMR -> Tech.SMR
            FUSION -> Tech.FUSION
            FLOW -> Tech.REDOX_FLOW
            LIQUID_AIR -> Tech.LIQUID_AIR
            CARNOT -> Tech.CARNOT
            else -> null
        }

    /** Lebensdauer in Spielmonaten (die Spielzeit ist gerafft). Danach fällt die Anlage öfter aus und liefert weniger. */
    val lifetimeMonths: Int
        get() = when (this) {
            COAL -> 240
            GAS -> 168
            WIND -> 168
            OFFSHORE -> 200
            SOLAR -> 180
            BATTERY -> 108
            SEASONAL -> 144
            PUMPED -> 360
            FLOW -> 180
            LIQUID_AIR -> 240
            CARNOT -> 200
            HYDRO -> 300
            BIOGAS -> 144
            GEOTHERMAL -> 240
            SMR, FUSION -> 360
        }

    /** Grundstück und Erschließung auf der grünen Wiese, Mio. Euro pro MW. */
    val landCostPerMw: Double
        get() = when (this) {
            COAL -> 0.10
            GAS -> 0.05
            WIND -> 0.15
            OFFSHORE -> 0.20
            SOLAR -> 0.15
            BATTERY -> 0.03
            SEASONAL -> 0.05
            PUMPED -> 0.25
            FLOW, LIQUID_AIR, CARNOT -> 0.05
            HYDRO -> 0.25
            BIOGAS -> 0.12
            GEOTHERMAL -> 0.08
            SMR, FUSION -> 0.10
        }

    /** Abriss und Entsorgung am Lebensende, Mio. Euro pro MW. */
    val demolitionCostPerMw: Double
        get() = when (this) {
            COAL -> 0.15
            GAS -> 0.06
            WIND -> 0.08
            OFFSHORE -> 0.25
            SOLAR -> 0.03
            BATTERY -> 0.04
            SEASONAL -> 0.08
            PUMPED -> 0.25
            FLOW, LIQUID_AIR, CARNOT -> 0.05
            HYDRO -> 0.25
            BIOGAS -> 0.08
            GEOTHERMAL -> 0.12
            SMR -> 1.5
            FUSION -> 0.4
        }

    val isWind: Boolean get() = this == WIND || this == OFFSHORE

    /** Hängt am Wetter und lässt sich nicht hochfahren. */
    val isVariable: Boolean get() = isWind || this == SOLAR

    val isStorage: Boolean get() = storageHours > 0

    /** So viele Stunden liefert ein voller Speicher seine Nennleistung. 0 heißt: kein Speicher. */
    val storageHours: Int
        get() = when (this) {
            BATTERY -> 4
            PUMPED -> 8
            FLOW -> 10
            LIQUID_AIR -> 12
            CARNOT -> 24
            SEASONAL -> 1000
            else -> 0
        }

    /** Wie viel vom geladenen Strom wieder herauskommt. */
    val storageEfficiency: Double
        get() = when (this) {
            PUMPED -> 0.78
            FLOW -> 0.70
            LIQUID_AIR -> 0.55
            CARNOT -> 0.45
            SEASONAL -> 0.35
            else -> 0.90
        }

    /** Erneuerbar und damit mit Bürgerbeteiligung finanzierbar (Speicher gelten als grüne Technik). */
    val isGreen: Boolean get() = this != COAL && this != GAS && this != SMR

    /** Erzeugt Strom aus erneuerbaren Quellen. */
    val isRenewable: Boolean get() = isVariable || this == HYDRO || this == BIOGAS || this == GEOTHERMAL

    /** Anteil der Nennleistung, der im Durchschnitt des jeweiligen Monats nutzbar ist. */
    fun availability(monthOfYear: Int): Double {
        val season = Rules.seasonFactor(monthOfYear)
        return when (this) {
            COAL, GAS -> 0.90
            // Jahresertrag, umgerechnet auf den Lastfaktor des Netzes (real rund 25 % Wind, 10 % Sonne).
            WIND -> 0.38 + 0.10 * season
            // Auf See weht der Wind stärker und gleichmäßiger: rund 3.700 statt 2.000 Volllaststunden.
            OFFSHORE -> 0.70 + 0.12 * season
            SOLAR -> 0.17 - 0.10 * season
            BATTERY -> 0.40
            PUMPED -> 0.45
            FLOW -> 0.42
            LIQUID_AIR -> 0.40
            CARNOT -> 0.38
            SEASONAL -> (0.25 + 0.30 * season).coerceAtLeast(0.0)
            HYDRO -> 0.55 + 0.15 * season
            BIOGAS -> 0.85
            GEOTHERMAL -> 0.92
            SMR -> 0.88
            FUSION -> 0.85
        }
    }
}

data class KwRange(val min: Int, val max: Int, val step: Int)

/** Wo welche Anlagen gebaut werden dürfen und mit welchen Größen. */
object Placement {
    /** Zulässige Leistungen, oder null, wenn diese Anlage dort nicht gebaut werden darf. */
    fun plantRange(type: PlantType, kind: StationKind): KwRange? = when (kind) {
        StationKind.SUBSTATION -> when (type) {
            PlantType.COAL -> KwRange(5_000, 100_000, 5_000)
            PlantType.GAS -> KwRange(2_000, 100_000, 1_000)
            PlantType.WIND -> KwRange(1_500, 120_000, 1_500)
            PlantType.SOLAR -> KwRange(500, 60_000, 500)
            PlantType.BATTERY -> KwRange(1_000, 100_000, 1_000)
            PlantType.SEASONAL -> KwRange(2_000, 100_000, 2_000)
            PlantType.PUMPED -> KwRange(5_000, 50_000, 5_000)
            PlantType.FLOW -> KwRange(1_000, 60_000, 1_000)
            PlantType.LIQUID_AIR -> KwRange(3_000, 60_000, 1_000)
            PlantType.CARNOT -> KwRange(2_000, 60_000, 1_000)
            PlantType.HYDRO -> KwRange(500, 20_000, 500)
            PlantType.BIOGAS -> KwRange(500, 15_000, 500)
            PlantType.GEOTHERMAL -> KwRange(2_000, 40_000, 1_000)
            PlantType.SMR -> KwRange(10_000, 100_000, 10_000)
            PlantType.FUSION -> KwRange(20_000, 200_000, 20_000)
            PlantType.OFFSHORE -> null
        }
        // Kraftwerke und Speicher stehen zentral am Umspannwerk. In den Ortsnetzen wächst nur Dach-PV (Politik).
        StationKind.SECONDARY -> null
        // Fernkraftwerke: Was hier keinen Platz hat, steht anderswo und kommt über das Überlandnetz.
        StationKind.INFEED -> when (type) {
            PlantType.OFFSHORE -> KwRange(3_000, 100_000, 1_000)
            PlantType.WIND -> KwRange(3_000, 60_000, 1_500)
            PlantType.SOLAR -> KwRange(2_000, 100_000, 1_000)
            PlantType.HYDRO -> KwRange(1_000, 10_000, 500)
            PlantType.BIOGAS -> KwRange(1_000, 10_000, 500)
            PlantType.COAL, PlantType.GAS, PlantType.GEOTHERMAL, PlantType.PUMPED, PlantType.SMR, PlantType.FUSION, PlantType.SEASONAL ->
                plantRange(type, StationKind.SUBSTATION)
            // Batterien und ähnliche Speicher brauchen kaum Platz und nützen vor Ort mehr.
            else -> null
        }
    }

    /** An welche Sammelschiene die Anlage angeschlossen wird. */
    fun voltage(type: PlantType, kind: StationKind): Voltage = when (kind) {
        StationKind.SECONDARY -> Voltage.LV
        StationKind.SUBSTATION -> if (type == PlantType.COAL || type == PlantType.GAS) Voltage.HV else Voltage.MV
        StationKind.INFEED -> Voltage.HV
    }

    fun isRooftop(type: PlantType, kind: StationKind) = type == PlantType.SOLAR && kind == StationKind.SECONDARY

    /** Spannungsebene einer Leitung zwischen zwei Stationen, oder null, wenn sie sich nicht verbinden lassen. */
    fun lineVoltage(a: StationKind, b: StationKind): Voltage? {
        val kinds = setOf(a, b)
        return when {
            a == StationKind.INFEED && b == StationKind.INFEED -> null
            kinds == setOf(StationKind.INFEED, StationKind.SUBSTATION) -> Voltage.HV
            a == StationKind.SUBSTATION && b == StationKind.SUBSTATION -> Voltage.HV
            StationKind.INFEED in kinds -> null
            else -> Voltage.MV
        }
    }

    fun lineRange(voltage: Voltage): KwRange = when (voltage) {
        Voltage.HV -> KwRange(10_000, 400_000, 10_000)
        Voltage.MV -> KwRange(1_000, 40_000, 1_000)
        Voltage.LV -> KwRange(100, 500, 100)
    }

    fun upgradeRange(kind: StationKind): KwRange = when (kind) {
        StationKind.INFEED -> KwRange(10_000, 200_000, 10_000)
        StationKind.SUBSTATION -> KwRange(5_000, 100_000, 5_000)
        StationKind.SECONDARY -> KwRange(100, 2_000, 100)
    }
}

enum class BuildingType(
    val label: String,
    /** Wachstum der Spitzenlast pro Monat (Wärmepumpen, Elektroautos, Produktion). */
    val growthPerMonth: Double,
) {
    HOUSE("Wohnhaus", 0.004),
    APARTMENTS("Mehrfamilienhaus", 0.003),
    COMMERCIAL("Gewerbe", 0.003),
    INDUSTRIAL("Industrie", 0.002),
    FARM("Landwirtschaft", 0.003),
    OTHER("Nebengebäude", 0.0),
}

data class Building(
    val type: BuildingType,
    val x: Double,
    val y: Double,
    val width: Float,
    val height: Float,
    val angleDeg: Float,
    val peakKw: Double,
    val stationId: String?,
    val residents: Double = 0.0,
)

@Serializable
data class Station(
    val id: String,
    val kind: StationKind,
    val name: String,
    /** Position in Metern relativ zum Ursprung der Karte (x nach Osten, y nach Norden). */
    val x: Double,
    val y: Double,
    /** Trafo-Leistung in kW. Bei der Einspeisung die Anschlussleistung ans Überlandnetz. */
    val transformerKw: Int,
    /** Last benachbarter Orte, die über dieses Umspannwerk versorgt werden (an der 20-kV-Schiene). */
    val externalLoadKw: Int = 0,
    val outageMonthsLeft: Int = 0,
    /** Position oder Aufbau stammt nicht direkt aus Kartendaten, sondern ist geschätzt. */
    val estimated: Boolean = false,
)

@Serializable
data class Line(
    val id: Int,
    val voltage: Voltage,
    val from: String,
    val to: String,
    val capacityKw: Int,
    val lengthM: Double,
    /** Verlauf als x0,y0,x1,y1,... in Metern. */
    val path: DoubleArray,
    val outageMonthsLeft: Int = 0,
) {
    override fun equals(other: Any?): Boolean =
        other is Line && id == other.id && voltage == other.voltage && from == other.from && to == other.to &&
            capacityKw == other.capacityKw && lengthM == other.lengthM && path.contentEquals(other.path) &&
            outageMonthsLeft == other.outageMonthsLeft

    override fun hashCode(): Int = id * 31 + capacityKw
}

@Serializable
data class Plant(
    val id: Int,
    val type: PlantType,
    val stationId: String,
    val capacityKw: Int,
    val x: Double,
    val y: Double,
    val name: String? = null,
    val outageMonthsLeft: Int = 0,
    val estimated: Boolean = false,
    /** Alter in Monaten. */
    val ageMonths: Int = 0,
    /** Was am Lebensende von selbst passiert. Gilt dauerhaft, bis der Spieler sie ändert. */
    val rule: PlantRule = PlantRule(),
    /** Was der Bau gekostet hat, in Mio. Euro. Null bei Anlagen, die schon vorher da waren. */
    val paidMio: Double? = null,
    /** Mittlere Leistung im letzten Jahr, null vor dem ersten Monat. */
    val meanKw: Double? = null,
    /** Gegend eines Kraftwerks in der Ferne. Null vor Ort und bei Anlagen aus älteren Spielständen. */
    val region: Region? = null,
    val deal: Deal = Deal.OWN,
    /** Fester Preis je MWh und Laufzeit, wenn ein Anbieter liefert. */
    val priceEur: Int? = null,
    val contractMonths: Int? = null,
) {
    /** Lebensdauer der Anlage oder Laufzeit des Liefervertrags. */
    val lifeMonths: Int get() = contractMonths ?: type.lifetimeMonths
    /** Verbleibende Monate bis zum Lebensende, negativ danach. */
    val remainingMonths: Int get() = lifeMonths - ageMonths
    /** Defekt, und die Reparatur ist deine Sache. Anbieter reparieren selbst. */
    val needsRepair: Boolean get() = outageMonthsLeft > 0 && deal != Deal.SUPPLIER
}

enum class LifeRule(val label: String) {
    /** Keine Automatik: der Berater meldet sich, der Spieler entscheidet. */
    ASK("Fragen"),
    EXTEND("Revision"),
    REBUILD("Neubau"),
    DEMOLISH("Abbruch"),
}

/** Regel fürs Lebensende. Bei Neubau heißt type/capacityKw == null: wie die bestehende Anlage. */
@Serializable
data class PlantRule(
    val kind: LifeRule = LifeRule.ASK,
    val type: PlantType? = null,
    val capacityKw: Int? = null,
    val financing: Financing = Financing.CASH,
)

/** Woraus sich der Preis eines Kraftwerks zusammensetzt (Mio. Euro). */
data class PlantCost(val buildMio: Double, val landMio: Double, val demolitionMio: Double) {
    val totalMio: Double get() = buildMio + landMio + demolitionMio
}

/** Wie eine Anlage bezahlt wird. */
enum class Financing(val label: String) {
    CASH("Bar"),
    /** Bankkredit für große Anlagen: 20 % sofort, der Rest als Rate über 5 Jahre. */
    LOAN("Kredit"),
    /** Bürgerbeteiligung für grüne Technik: Anwohner zahlen 40 %, bekommen Zinsen und sind der Anlage gewogen. */
    CITIZENS("Bürgerbeteiligung"),
}

/** Eine laufende Rückzahlung (Kredit oder Bürgerbeteiligung). */
@Serializable
data class Debt(
    val id: Int,
    val label: String,
    val remainingMio: Double,
    val monthlyMio: Double,
    val monthsLeft: Int,
    val citizens: Boolean,
    val yearlyRate: Double,
)

@Serializable
sealed interface BuildOrder {
    /** Kraftwerk erneuern (Repowering) oder auf eine andere Technik umbauen. Es läuft bis zur Fertigstellung weiter. */
    @Serializable data class Repower(val plantId: Int, val type: PlantType, val capacityKw: Int, val financing: Financing = Financing.CASH) : BuildOrder
    /** Revision: verlängert die Lebensdauer um 3 Jahre, billiger als ein Neubau. */
    @Serializable data class Extend(val plantId: Int) : BuildOrder
    /** Rückbau: die Anlage wird abgerissen. */
    @Serializable data class Decommission(val plantId: Int) : BuildOrder
    @Serializable data class BuildLine(val from: String, val to: String, val capacityKw: Int) : BuildOrder
    @Serializable data class BuildPlant(
        val type: PlantType, val stationId: String, val capacityKw: Int, val financing: Financing = Financing.CASH,
        val region: Region? = null, val deal: Deal = Deal.OWN,
        /** Preis des Anbieters. Steht ab der Unterschrift fest. */
        val priceEur: Int? = null,
    ) : BuildOrder
    @Serializable data class UpgradeTransformer(val stationId: String, val addKw: Int) : BuildOrder
    /** Bestehende Leitung verstärken: mehr Kapazität ohne neue Trasse. */
    @Serializable data class UpgradeLine(val lineId: Int, val addKw: Int) : BuildOrder
    @Serializable data class RepairPlant(val plantId: Int) : BuildOrder
    @Serializable data class RepairLine(val lineId: Int) : BuildOrder
    @Serializable data class RepairStation(val stationId: String) : BuildOrder
}

@Serializable
data class Project(
    val id: Int,
    val order: BuildOrder,
    val monthsLeft: Int,
    val costMio: Double,
    val totalMonths: Int = monthsLeft,
)

enum class Outcome { RUNNING, REELECTED, VOTED_OUT, BANKRUPT }

enum class LanduseKind { RESIDENTIAL, COMMERCIAL, INDUSTRIAL, FARM, GREEN, OTHER }

data class LanduseArea(val kind: LanduseKind, val xy: DoubleArray)

/** Straßenkategorie: 0 Hauptstraße, 1 Straße, 2 Weg, 3 Bahn. */
data class Street(val category: Int, val name: String?, val xy: DoubleArray)

data class Bounds(val west: Double, val east: Double, val south: Double, val north: Double) {
    val centerX: Double get() = (west + east) / 2
    val centerY: Double get() = (south + north) / 2
    val width: Double get() = east - west
    val height: Double get() = north - south
}

/** Statische Kartendaten. Sie ändern sich im Spiel nicht. */
class MapData(
    val overview: Bounds,
    val core: Bounds,
    val landuse: List<LanduseArea>,
    val streets: List<Street>,
    /** Weitere Hochspannungsleitungen als Hintergrund der Überlandansicht. */
    val hvBackdrop: List<DoubleArray>,
    val buildings: List<Building>,
    val attribution: String,
    /** Relief und Wald für die Landschaftskarte. Ohne sie gibt es nur den Schaltplan. */
    val terrain: io.github.mazieb.westerwald.world.Terrain? = null,
)

data class LevelConfig(
    val name: String,
    val map: MapData,
    val stations: List<Station>,
    val lines: List<Line>,
    val plants: List<Plant>,
    val startBudgetMio: Double,
    val startFeePerMwh: Int,
    /** Länge der Amtszeit in Monaten, danach ist Wahl. */
    val termMonths: Int,
    /** Wachstum der Last im Umland pro Monat. */
    val externalGrowthPerMonth: Double = 0.004,
    /** Freie Flächen für Neuansiedlungen. */
    val sites: List<Site> = emptyList(),
)

@Serializable
data class GameState(
    val levelName: String,
    /** Anzahl bereits gespielter Monate. 0 entspricht dem Januar. */
    val month: Int,
    val budgetMio: Double,
    /** Durchschnitt aller Verträge aus Grundgebühr und Strompreis. */
    val feePerMwh: Int,
    val stations: List<Station>,
    val lines: List<Line>,
    val plants: List<Plant>,
    val projects: List<Project>,
    /** Spitzenlast heute je Ortsnetzstation und Gebäudeart (kW). Das Wachstum wird aus dem Monat berechnet. */
    val baseLoadKw: Map<String, Map<BuildingType, Double>>,
    /** Einwohner je Ortsnetzstation. */
    val residents: Map<String, Double>,
    /** Stimmung (0..100) je Ortsnetzstation. */
    val mood: Map<String, Double>,
    val mayorTrust: Double,
    val nextId: Int,
    val termMonths: Int,
    val externalGrowthPerMonth: Double,
    val outcome: Outcome = Outcome.RUNNING,
    /** Politische Stufe je Entwicklung (0 bremsen … 3 stark fördern). */
    val policy: Map<Trend, Int> = Trend.entries.associateWith { Policy.DEFAULT_LEVEL },
    /** Zugebaute Leistung je Entwicklung und Ortsnetzstation in kW (PV, Wallbox, Wärmepumpe, Wohngebiet). */
    val trendKw: Map<Trend, Map<String, Double>> = emptyMap(),
    /** Anteil der Last, der durch Stromsparen wegfällt (0 bis 0,25). */
    val savingFraction: Double = 0.0,
    /** Bisher ausgegebenes Geld für Bauaufträge in Mio. Euro. */
    val spentOnBuildingMio: Double = 0.0,
    val sites: List<Site> = emptyList(),
    val settlements: List<Settlement> = emptyList(),
    /** Meldungen, die neuesten zuletzt (höchstens 60). */
    val news: List<NewsItem> = emptyList(),
    val anger: Map<AngerCause, Int> = emptyMap(),
    val campaignMonthsLeft: Int = 0,
    val cooperative: Boolean = false,
    val roundTableCooldown: Int = 0,
    /** Gleitender Mittelwert des versorgten Anteils (0..1). */
    val reliability: Double = 1.0,
    val co2BaselineTons: Double = 0.0,
    val jobsBase: Int = 0,
    val metrics: Metrics = Metrics(),
    val milestones: Set<String> = emptySet(),
    val spentOnMeasuresMio: Double = 0.0,
    /** Amtszeit-Runde: nach Wiederwahl beginnt die nächste, mit neuer Weltlage. */
    val round: Int = 1,
    /** Wie oft die verwaltete Zone schon gewachsen ist. */
    val zone: Int = 0,
    val lastZoneMonth: Int = 0,
    val techs: Set<Tech> = emptySet(),
    /** Laufende Forschung: Technik und verbleibende Monate. */
    val research: Map<Tech, Int> = emptyMap(),
    val autoRepair: Boolean = false,
    /** Geld, das die Automatik nicht antastet (Mio. Euro). */
    val reserveMio: Double = 2.0,
    val lastLineUtil: Map<Int, Double> = emptyMap(),
    val lastTrafoUtil: Map<String, Double> = emptyMap(),
    /** Monate in Folge, in denen eine Ortsnetzstation unterversorgt war. */
    val starved: Map<String, Int> = emptyMap(),
    /** Ein Nachbarort bittet um Anschluss (Zonenerweiterung): du entscheidest. */
    val zoneOffer: Boolean = false,
    val debts: List<Debt> = emptyList(),
    /** Im laufenden Monat: Faktor auf Wind und Sonne (Dunkelflaute < 1). */
    val renewFactor: Double = 1.0,
    val scenario: Scenario = Scenario.STEADY,
    val market: Market = Market(),
    /** Höchster Bezug aus dem Überlandnetz je Monat, die letzten 12 Monate (kW). */
    val importPeaks: List<Int> = emptyList(),
    /** Leer, solange der Spieler nichts geändert hat: Dann gelten übliche Verträge zur Durchschnittsgebühr. */
    val contracts: Map<CustomerGroup, Contract> = emptyMap(),
    val regYear: RegulatoryYear = RegulatoryYear(),
    /** Bereits erklärte Lerninhalte zur Energiewende. */
    val lessons: Set<String> = emptySet(),
    /** Tagesgeschäft: Handel, Fahrplan, Speicher und Personal. */
    val ops: Ops = Ops(),
) {
    fun has(t: Tech) = t in techs
    /** Gebühr in Euro pro MWh, bei der Bewohner neutral sind (auf 5 Euro gerundet). */
    val fairFee: Int get() = (market.fairFee / 5).toInt() * 5
    /** CO₂-Senkung in Prozent, die für volle Klimapunkte nötig ist. Das Klimaziel wird strenger. */
    val climateTargetPct: Double get() = (75.0 + month / 6.0).coerceAtMost(95.0)
    val monthOfYear: Int get() = month % 12

    fun station(id: String): Station? = stations.firstOrNull { it.id == id }
}

fun distanceM(a: Station, b: Station): Double = hypot(a.x - b.x, a.y - b.y)

/** Aufrunden auf ganze Monate, mindestens 1. */
internal fun monthsCeil(value: Double): Int = ceil(value).toInt().coerceAtLeast(1)
