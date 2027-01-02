package io.github.mazieb.westerwald.game

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.serialization.Serializable

@Serializable
sealed interface GameEvent {
    @Serializable data class Blackout(val stationId: String, val unservedKw: Int) : GameEvent
    @Serializable data class CongestedLine(val lineId: Int) : GameEvent
    @Serializable data class CongestedTransformer(val stationId: String) : GameEvent
    @Serializable data class PlantFailed(val plantId: Int, val months: Int) : GameEvent
    @Serializable data class LineFailed(val lineId: Int, val months: Int) : GameEvent
    @Serializable data class TransformerFailed(val stationId: String, val months: Int) : GameEvent
    @Serializable data class ProjectFinished(val projectId: Int, val order: BuildOrder) : GameEvent
    @Serializable data class FeeProtest(val stationId: String) : GameEvent
    @Serializable data class PollutionProtest(val stationId: String) : GameEvent
    @Serializable data object MayorWarning : GameEvent
}

/** Ergebnis der Einsatzplanung: Lastfluss und Angebote. */
class Dispatch(
    val demand: Map<String, Int>, val flow: PowerFlow.Result, val activeLines: List<Line>,
    val infeedSupplyId: Map<String, Int>, val trafoEdgeIds: Map<String, Int>, val offers: List<MarketOffer>,
    val demandKw: Int, val servedKw: Int, val importKw: Int, val pvKw: Int,
    /** Strom eigener Fernkraftwerke, der wie der Zukauf über den Anschluss ans Überlandnetz kommt. */
    val farKw: Int,
)

/** Geld, das vom Einsatz der Kraftwerke abhängt, in Mio. Euro. */
class Books(
    val sales: Map<CustomerGroup, Double>, val roofMio: Double, val importCostMio: Double, val localFuelMio: Double, val upkeepPlantsMio: Double,
    val feedInFeeMio: Double, val servicesMio: Double, val climate: Climate, val premiumMio: Double, val co2CostMio: Double,
) {
    val revenueMio: Double get() = sales.values.sum()
}

@Serializable
data class StationReport(
    val stationId: String,
    val demandKw: Int,
    val servedKw: Int,
    val mood: Double,
    val feePenalty: Double,
    val pollutionPenalty: Double,
)

@Serializable
data class MonthReport(
    /** Index des gespielten Monats (0 = Januar des ersten Jahres). */
    val month: Int,
    val demandKw: Int,
    val servedKw: Int,
    /** Leistung, die aus dem Überlandnetz bezogen wurde. */
    val importKw: Int,
    /** Leistung der Kraftwerke im Gebiet. */
    val localKw: Int,
    val revenueMio: Double,
    val fuelCostMio: Double,
    val upkeepMio: Double,
    val stations: List<StationReport>,
    /** Auslastung 0..1 je Leitung (nur Leitungen in Betrieb). */
    val lineUtilization: Map<Int, Double>,
    /** Auslastung 0..1 des Transformators je Station. */
    val transformerUtilization: Map<String, Double>,
    val events: List<GameEvent>,
    /** Leitungen, die in diesem Monat außer Betrieb waren. */
    val brokenLines: Set<Int> = emptySet(),
    /** Erzeugung je Kraftwerk in kW im Monat. */
    val plantProductionKw: Map<Int, Int> = emptyMap(),
    /** Erzeugung der Dach-PV in kW. */
    val pvKw: Int = 0,
    /** Angebote aller Quellen, Grundlage der Merit-Order. */
    val offers: List<MarketOffer> = emptyList(),
    /** CO₂-Preis, der in Fernstrom und Brennstoff steckt. */
    val co2CostMio: Double = 0.0,
    /** Einnahmen je Kundengruppe aus Grundgebühr und Strompreis. */
    val sales: Map<CustomerGroup, Double> = emptyMap(),
    /** Vergütung für Dach-PV der Haushalte. */
    val roofMio: Double = 0.0,
    /** Löhne der Trupps, wenn der Monat Tag für Tag gespielt wurde. */
    val staffMio: Double = 0.0,
    val importCostMio: Double = 0.0,
    val localFuelMio: Double = 0.0,
    val upkeepPlantsMio: Double = 0.0,
    val upkeepLinesMio: Double = 0.0,
    val upkeepStationsMio: Double = 0.0,
    val policyCostMio: Double = 0.0,
    val taxMio: Double = 0.0,
    val premiumMio: Double = 0.0,
    val dividendMio: Double = 0.0,
    /** Raten für Kredite und Bürgerbeteiligungen. */
    val debtMio: Double = 0.0,
    /** Entgelt an das vorgelagerte Netz für die Lastspitze. */
    val gridFeeMio: Double = 0.0,
    /** Einspeiseentgelt für Kraftwerke und Speicher (nach der Netzentgeltreform). */
    val feedInFeeMio: Double = 0.0,
    /** Einnahmen aus Systemdiensten der Batterien. */
    val servicesMio: Double = 0.0,
    /** Überschuss, den die Regulierungsbehörde am Jahresende einzieht. */
    val clawbackMio: Double = 0.0,
    /** Meldungen dieses Monats. */
    val news: List<NewsItem> = emptyList(),
    val metrics: Metrics = Metrics(),
) {
    val netMio: Double get() = revenueMio - fuelCostMio - upkeepMio - staffMio - policyCostMio + taxMio + premiumMio - dividendMio - debtMio -
        gridFeeMio - feedInFeeMio + servicesMio - clawbackMio
    /** Laufende Ausgaben ohne Bauaufträge. */
    val expensesMio: Double get() = fuelCostMio + upkeepMio + staffMio + policyCostMio + dividendMio + debtMio + gridFeeMio + feedInFeeMio + clawbackMio
    val unservedKw: Int get() = demandKw - servedKw

    /** Nur die Summen für den Kostenverlauf. So bleibt die Liste auch nach Jahrzehnten klein. */
    fun totalsOnly() = copy(
        stations = emptyList(), lineUtilization = emptyMap(), transformerUtilization = emptyMap(),
        events = emptyList(), brokenLines = emptySet(), plantProductionKw = emptyMap(), offers = emptyList(), news = emptyList(), metrics = Metrics(),
    )
}

data class MonthResult(val state: GameState, val report: MonthReport)

sealed interface PlaceResult {
    data class Placed(val state: GameState) : PlaceResult
    data class Rejected(val reason: RejectReason) : PlaceResult
}

enum class RejectReason {
    GAME_OVER, UNKNOWN_STATION, SAME_STATION, NOT_ALLOWED, INVALID_CAPACITY, NOT_ENOUGH_MONEY,
    /** Fläche oder Vorkommen in der Region sind vergeben. */
    NO_SPACE,
}

object GameEngine {
    /** Transformatoren werden im Netzmodell als Kanten mit diesen IDs geführt. */
    private const val TRAFO_ID_BASE = 1_000_000

    /** Anteil der installierten Heimspeicher-Leistung, der die Lastspitze senkt. */
    const val STORAGE_PEAK_SHAVING = 0.35

    /** Tatsächliche Kapazität einer Leitung inklusive Technik. */
    fun effLineKw(state: GameState, l: Line): Int = (l.capacityKw *
        (if (state.has(Tech.LINE_MONITORING)) 1.10 else 1.0) *
        (if (state.has(Tech.HT_CONDUCTORS)) 1.25 else 1.0) *
        (if (state.has(Tech.SUPERCONDUCTOR)) 1.30 else 1.0) *
        (if (state.has(Tech.GRID_BOOSTER)) 1.10 else 1.0)).roundToInt()

    /** Tatsächliche Trafo-Leistung inklusive Technik (regelbare Ortsnetztrafos). */
    fun effTrafoKw(state: GameState, st: Station): Int =
        if (st.kind == StationKind.INFEED) st.transformerKw else (st.transformerKw *
            (if (st.kind == StationKind.SECONDARY && state.has(Tech.REGULATED_TRAFO)) 1.15 else 1.0) *
            (if (state.has(Tech.SUPERCONDUCTOR)) 1.15 else 1.0) *
            (if (state.has(Tech.GRID_BOOSTER)) 1.10 else 1.0)).roundToInt()

    /** Anteil der Heimspeicher-Leistung, der die Spitze kappt. */
    fun storageShaving(state: GameState) = if (state.has(Tech.VPP)) 0.55 else STORAGE_PEAK_SHAVING

    /** Nutzbarer Anteil der Nennleistung im laufenden Monat, inklusive Dunkelflaute. */
    fun avail(state: GameState, type: PlantType): Double =
        (type.availability(state.monthOfYear) * techYield(state, type) * weather(state, type)).coerceAtMost(0.95)

    /** Wie [avail], aber mit dem Ertrag am Standort: Gute Windflächen sind knapp, in der Ferne weht mehr Wind. */
    fun avail(state: GameState, p: Plant): Double =
        (p.type.availability(state.monthOfYear) * techYield(state, p.type) * Ground.siteYield(state, p) * weather(state, p.type)).coerceAtMost(0.95)

    /** Mehrertrag durch erforschte Technik. */
    fun techYield(state: GameState, type: PlantType): Double = when (type) {
        PlantType.WIND -> (if (state.has(Tech.BIG_WIND)) 1.15 else 1.0) * (if (state.has(Tech.HIGH_WIND)) 1.20 else 1.0)
        PlantType.OFFSHORE -> if (state.has(Tech.BIG_WIND)) 1.10 else 1.0
        PlantType.SOLAR -> if (state.has(Tech.TANDEM_PV)) 1.25 else 1.0
        PlantType.BATTERY -> (if (state.has(Tech.VPP)) 1.5 else 1.0) * (if (state.has(Tech.IRON_AIR)) 1.25 else 1.0)
        else -> 1.0
    }

    /** Anteil einer Dunkelflaute, den Speicher mit langem Vorrat überbrücken: höchstens die Hälfte. */
    fun flauteBridge(state: GameState): Double {
        if (state.has(Tech.IRON_AIR)) return 0.5
        if (state.renewFactor >= 1.0) return 0.0
        val storedKwh = state.plants.filter { it.outageMonthsLeft == 0 && it.type.storageHours in 5..100 }
            .sumOf { it.capacityKw.toDouble() * it.type.storageHours }
        val lullKw = state.plants.filter { it.type.isVariable }
            .sumOf { it.capacityKw * it.type.availability(state.monthOfYear) * Rules.LOAD_FACTOR }
        return if (lullKw <= 0) 0.0 else (storedKwh / (lullKw * FLAUTE_HOURS)).coerceAtMost(0.5)
    }

    /** Eine Dunkelflaute dauert im Spiel vier Tage. */
    const val FLAUTE_HOURS = 96

    private fun weather(state: GameState, type: PlantType): Double {
        val heat = state.market.on(MarketEvent.HEATWAVE)
        return when (type) {
            // Speicher für mehrere Tage überbrücken die halbe Dunkelflaute.
            PlantType.WIND, PlantType.SOLAR -> state.renewFactor + (1 - state.renewFactor) * flauteBridge(state)
            // Auf See ist die Flaute seltener ganz still.
            PlantType.OFFSHORE -> 0.3 + 0.7 * (state.renewFactor + (1 - state.renewFactor) * flauteBridge(state))
            PlantType.HYDRO -> if (heat) 0.5 else 1.0
            PlantType.COAL, PlantType.GAS, PlantType.SMR -> if (heat) 0.85 else 1.0
            else -> 1.0
        }
    }

    /** Erzeugungskosten je MWh nach aktuellen Marktpreisen. */
    fun marginalCost(state: GameState, type: PlantType): Int = Economy.marginalCost(state, type)

    /** Darf dieser Kraftwerkstyp schon gebaut werden? */
    fun unlocked(state: GameState, type: PlantType): Boolean = type.unlockedBy?.let { state.has(it) } ?: true

    /** Die Last wächst jeden Monat um den gleichen Betrag, bezogen auf den Start. */
    fun growth(rate: Double, month: Int): Double = 1.0 + rate * month

    /** Anteil der Kosten, der finanziert wird, oder -1, wenn diese Finanzierung hier nicht möglich ist. */
    fun financingShare(f: Financing, type: PlantType, costMio: Double): Double = when (f) {
        Financing.CASH -> 0.0
        Financing.LOAN -> if (costMio >= LOAN_MIN_COST_MIO) 0.8 else -1.0
        Financing.CITIZENS -> if (type.isGreen && costMio >= CITIZENS_MIN_COST_MIO) 0.4 else -1.0
    }

    /** Monatsrate bei gleichbleibender Annuität. */
    fun annuity(principalMio: Double, yearlyRate: Double, months: Int): Double {
        val r = yearlyRate / 12.0
        return if (r == 0.0) principalMio / months else principalMio * r / (1 - Math.pow(1 + r, -months.toDouble()))
    }

    internal fun riskFactor(state: GameState) =
        (if (state.has(Tech.FORECAST_AI)) 0.6 else 1.0) * (if (state.has(Tech.SELF_HEALING)) 0.6 else 1.0)

    internal fun outageMonths(state: GameState) = if (state.has(Tech.SELF_HEALING)) 3 else Rules.OUTAGE_MONTHS

    /** Verstärken einer Leitung ist günstiger als eine neue Trasse. */
    const val LINE_UPGRADE_COST_FACTOR = 0.7

    /** Anschluss eines Fernkraftwerks ans Überlandnetz, Mio. Euro pro MW. */
    const val FAR_CONNECTION_PER_MW = 0.10

    const val NEXT_TERM_MONTHS = 48

    /** Nach der Wiederwahl: neue Amtszeit mit etwas Startgeld, weniger Vertrauensvorschuss und neuer Weltlage. */
    fun nextTerm(state: GameState, scenario: Scenario = state.scenario): GameState {
        if (state.outcome != Outcome.REELECTED) return state
        val round = state.round + 1
        val news = NewsItem(state.month, NewsIcon.STAR, NewsTone.GOOD, "Runde $round beginnt",
            "Wiedergewählt! Neue Amtszeit: ${NEXT_TERM_MONTHS} Monate. Du bekommst 3 Mio. € Startgeld, aber das Klimaziel wird strenger. Weltlage: ${scenario.label}. ${scenario.text}", big = true)
        return state.copy(
            outcome = Outcome.RUNNING,
            round = round,
            scenario = scenario,
            termMonths = state.month + NEXT_TERM_MONTHS,
            budgetMio = state.budgetMio + 3.0,
            mayorTrust = min(state.mayorTrust, 65.0),
            news = (state.news + news).takeLast(Society.NEWS_LIMIT),
        )
    }

    fun start(level: LevelConfig, scenario: Scenario = Scenario.STEADY): GameState {
        val ids = level.lines.map { it.id } + level.plants.map { it.id }
        val loads = HashMap<String, MutableMap<BuildingType, Double>>()
        val residents = HashMap<String, Double>()
        for (b in level.map.buildings) {
            val sid = b.stationId ?: continue
            if (b.type == BuildingType.OTHER) continue
            val m = loads.getOrPut(sid) { HashMap() }
            m[b.type] = (m[b.type] ?: 0.0) + b.peakKw
            residents[sid] = (residents[sid] ?: 0.0) + b.residents
        }
        val secondary = level.stations.filter { it.kind == StationKind.SECONDARY }
        val jobsBase = level.map.buildings.sumOf {
            when (it.type) {
                BuildingType.COMMERCIAL -> it.peakKw / 3.0
                BuildingType.INDUSTRIAL -> it.peakKw / 5.0
                BuildingType.FARM -> 2.0
                else -> 0.0
            }
        }.roundToInt()
        val s0 = GameState(
            levelName = level.name,
            month = 0,
            budgetMio = level.startBudgetMio,
            feePerMwh = level.startFeePerMwh.coerceIn(Rules.MIN_FEE, Rules.MAX_FEE),
            stations = level.stations,
            lines = level.lines,
            plants = level.plants.map { it.copy(ageMonths = (it.type.lifetimeMonths * (0.7 + 0.08 * (it.id % 4))).toInt()) },
            projects = emptyList(),
            baseLoadKw = loads,
            residents = residents,
            mood = secondary.associate { it.id to Rules.START_MOOD },
            mayorTrust = Rules.START_MAYOR_TRUST,
            nextId = (ids.maxOrNull() ?: 0) + 1,
            termMonths = level.termMonths,
            externalGrowthPerMonth = level.externalGrowthPerMonth,
            sites = level.sites,
            jobsBase = jobsBase,
            scenario = scenario,
            anger = AngerCause.entries.associateWith { 0 },
        )
        val baseline = Society.baseline(s0)
        return s0.copy(
            co2BaselineTons = baseline,
            metrics = Metrics(
                jobs = jobsBase, residents = residents.values.sum().roundToInt(),
                co2Tons = baseline,
            ),
        )
    }

    fun setFee(state: GameState, feePerMwh: Int): GameState =
        Contracts.scale(state, feePerMwh)

    fun setContract(state: GameState, group: CustomerGroup, contract: Contract): GameState = Contracts.set(state, group, contract)

    // ---- Kosten und Bauzeiten ------------------------------------------------------------

    private fun lineCostMio(v: Voltage, lengthM: Double, kw: Int): Double {
        val km = lengthM / 1000.0
        val mw = kw / 1000.0
        return when (v) {
            Voltage.HV -> km * (0.9 + 0.01 * mw)
            Voltage.MV -> km * (0.25 + 0.03 * mw)
            Voltage.LV -> km * 0.1
        }
    }

    private fun lineMonths(v: Voltage, lengthM: Double): Int {
        val km = lengthM / 1000.0
        return when (v) {
            Voltage.HV -> 12 + monthsCeil(2 * km)
            Voltage.MV -> 2 + monthsCeil(4 * km)
            Voltage.LV -> 2
        }
    }

    private fun upgradeCostPerMw(kind: StationKind) = when (kind) {
        StationKind.INFEED -> 0.15
        StationKind.SUBSTATION -> 0.2
        StationKind.SECONDARY -> 0.12
    }

    private fun upgradeMonths(kind: StationKind) = when (kind) {
        StationKind.INFEED -> 12
        StationKind.SUBSTATION -> 9
        StationKind.SECONDARY -> 3
    }

    private fun demolitionCost(p: Plant) = p.type.demolitionCostPerMw * p.capacityKw / 1000.0

    /**
     * Preis eines Kraftwerks nach Posten. Auf der grünen Wiese kommt das Grundstück dazu. Auf altem Grund
     * entfallen Netzanschluss, Zufahrt und (soweit die Fläche reicht) das Grundstück, dafür muss die alte Anlage weg.
     */
    fun plantCost(state: GameState, order: BuildOrder): PlantCost? = when (order) {
        is BuildOrder.BuildPlant -> state.station(order.stationId)?.let { st ->
            val subsidy = if (order.type.isStorage) 1.0 - storageSubsidy(state) else 1.0
            val rooftop = Placement.isRooftop(order.type, st.kind)
            val tech = when {
                order.type == PlantType.SOLAR && state.has(Tech.AGRI_PV) -> 0.7
                order.type == PlantType.SEASONAL && state.has(Tech.HYDROGEN) -> 0.7
                order.type == PlantType.BATTERY && state.has(Tech.SODIUM_BATTERY) -> 0.75
                order.type == PlantType.PUMPED && state.has(Tech.MINE_PUMPED) -> 0.65
                order.type == PlantType.GEOTHERMAL && state.has(Tech.DEEP_GEO) -> 0.65
                else -> 1.0
            } * Economy.plantCostFactor(state, order.type) * Deals.costFactor(order.deal) *
                ((if (order.region != null) order.region.fits[order.type] else if (st.kind == StationKind.SUBSTATION) Home.fits[order.type] else null)?.cost ?: 1.0)
            val mw = order.capacityKw / 1000.0
            PlantCost(
                buildMio = order.type.buildCostPerMw * mw * (if (rooftop) 1.2 else 1.0) * subsidy * tech,
                landMio = if (rooftop) 0.0 else (order.type.landCostPerMw + if (st.kind == StationKind.INFEED) FAR_CONNECTION_PER_MW else 0.0) * mw * subsidy * Deals.costFactor(order.deal),
                demolitionMio = 0.0,
            )
        }
        is BuildOrder.Repower -> state.plants.firstOrNull { it.id == order.plantId }?.let { old ->
            plantCost(state, BuildOrder.BuildPlant(order.type, old.stationId, order.capacityKw, region = old.region, deal = old.deal))?.let { green ->
                PlantCost(
                    buildMio = green.buildMio * if (order.type == old.type) REPOWER_SAME_FACTOR else REPOWER_OTHER_FACTOR,
                    landMio = max(0.0, green.landMio - old.type.landCostPerMw * old.capacityKw / 1000.0),
                    demolitionMio = demolitionCost(old),
                )
            }
        }
        else -> null
    }

    /** Kosten eines Bauauftrags in Mio. Euro oder null, wenn der Auftrag ungültig ist. */
    fun orderCost(state: GameState, order: BuildOrder): Double? = when (order) {
        is BuildOrder.BuildPlant, is BuildOrder.Repower -> plantCost(state, order)?.totalMio
        is BuildOrder.BuildLine -> {
            val a = state.station(order.from)
            val b = state.station(order.to)
            val v = if (a == null || b == null) null else Placement.lineVoltage(a.kind, b.kind)
            if (a == null || b == null || v == null) null else lineCostMio(v, distanceM(a, b), order.capacityKw) * Economy.gridCostFactor(state)
        }
        is BuildOrder.UpgradeTransformer -> {
            val st = state.station(order.stationId)
            if (st == null) null else order.addKw / 1000.0 * upgradeCostPerMw(st.kind) *
                Economy.trafoCostFactor(state) * if (state.has(Tech.REGULATED_TRAFO)) 0.8 else 1.0
        }
        is BuildOrder.UpgradeLine -> state.lines.firstOrNull { it.id == order.lineId }?.let {
            lineCostMio(it.voltage, it.lengthM, order.addKw) * LINE_UPGRADE_COST_FACTOR * Economy.gridCostFactor(state)
        }
        is BuildOrder.Decommission -> state.plants.firstOrNull { it.id == order.plantId }?.let { max(0.02, if (it.deal == Deal.SUPPLIER) Deals.cancelMio(it) else demolitionCost(it)) }
        is BuildOrder.Extend -> state.plants.firstOrNull { it.id == order.plantId }?.takeIf { it.remainingMonths <= EXTEND_MAX_REMAINING }
            ?.let { if (it.deal == Deal.SUPPLIER) 0.0 else it.type.buildCostPerMw * it.capacityKw / 1000.0 * EXTEND_COST_FACTOR * Economy.plantCostFactor(state, it.type) }
        is BuildOrder.RepairPlant -> state.plants.firstOrNull { it.id == order.plantId && it.needsRepair }
            ?.let { repairCost(it.type.buildCostPerMw * it.capacityKw / 1000.0 * Economy.plantCostFactor(state, it.type)) }
        is BuildOrder.RepairLine -> state.lines.firstOrNull { it.id == order.lineId && it.outageMonthsLeft > 0 }
            ?.let { repairCost(lineCostMio(it.voltage, it.lengthM, it.capacityKw) * Economy.gridCostFactor(state)) }
        is BuildOrder.RepairStation -> state.station(order.stationId)?.takeIf { it.outageMonthsLeft > 0 }
            ?.takeIf { it.kind != StationKind.INFEED }?.let { repairCost(it.transformerKw / 1000.0 * upgradeCostPerMw(it.kind) * 5 * Economy.trafoCostFactor(state)) }
    }

    /** Förderung der Baukosten für Großspeicher je nach Politikstufe. */
    fun storageSubsidy(state: GameState): Double = when (state.policy[Trend.HOME_STORAGE] ?: Policy.DEFAULT_LEVEL) {
        2 -> 0.2
        3 -> 0.4
        else -> 0.0
    }

    /** Saisonspeicher laden nur mit Überschuss: Anteil, zu dem sie bei dieser Erzeugung gefüllt sind (0..1). */
    fun seasonalCharge(state: GameState): Double {
        val seasonal = state.plants.filter { it.type == PlantType.SEASONAL }.sumOf { it.capacityKw }
        if (seasonal == 0) return 0.0
        val renewable = state.plants.filter { it.type.isVariable }.sumOf { it.capacityKw } +
            state.trendKw[Trend.PV].orEmpty().values.sum()
        return min(1.0, renewable / ((if (state.has(Tech.HYDROGEN)) 1.0 else 2.0) * seasonal))
    }

    private fun repairCost(fullCostMio: Double) =
        max(Rules.REPAIR_COST_MIN_MIO, fullCostMio * Rules.REPAIR_COST_FRACTION)

    /** Läuft für diese Anlage schon ein Umbau oder Rückbau? */
    fun plantBusy(state: GameState, plantId: Int) = state.projects.any {
        (it.order as? BuildOrder.Repower)?.plantId == plantId || (it.order as? BuildOrder.Decommission)?.plantId == plantId ||
            (it.order as? BuildOrder.Extend)?.plantId == plantId
    }

    /** Läuft für dieses Ziel schon eine Reparatur? */
    fun isBeingRepaired(state: GameState, order: BuildOrder): Boolean = state.projects.any { it.order == order }

    /** Bauzeit in Monaten für den gegebenen Auftrag. */
    fun buildMonths(state: GameState, order: BuildOrder): Int? {
        val base = when (order) {
            is BuildOrder.BuildPlant -> {
                val st = state.station(order.stationId) ?: return null
                if (Placement.isRooftop(order.type, st.kind)) 3 else Deals.months(order.type.buildMonths, order.deal)
            }
            is BuildOrder.BuildLine -> {
                val a = state.station(order.from) ?: return null
                val b = state.station(order.to) ?: return null
                val v = Placement.lineVoltage(a.kind, b.kind) ?: return null
                lineMonths(v, distanceM(a, b))
            }
            is BuildOrder.UpgradeTransformer -> upgradeMonths((state.station(order.stationId) ?: return null).kind)
            is BuildOrder.UpgradeLine -> {
                val l = state.lines.firstOrNull { it.id == order.lineId } ?: return null
                max(1, lineMonths(l.voltage, l.lengthM) / 2)
            }
            is BuildOrder.Repower -> {
                val p = state.plants.firstOrNull { it.id == order.plantId } ?: return null
                val b = buildMonths(state, BuildOrder.BuildPlant(order.type, p.stationId, order.capacityKw)) ?: return null
                max(2, b * 2 / 3)
            }
            is BuildOrder.Decommission -> 1
            is BuildOrder.Extend -> if (state.plants.any { it.id == order.plantId && it.deal == Deal.SUPPLIER }) 1 else 3
            is BuildOrder.RepairPlant, is BuildOrder.RepairLine, is BuildOrder.RepairStation -> return Rules.REPAIR_MONTHS
        }
        // Umbau rechnet schon mit der angepassten Bauzeit des Neubaus.
        val time = if (order is BuildOrder.Repower || order is BuildOrder.Decommission || order is BuildOrder.Extend) 1.0
        else Economy.buildTimeFactor(state, order is BuildOrder.UpgradeTransformer)
        return max(1, ceil(base * time - 1e-9).toInt())
    }

    /** Reparaturen gehen auch auf Pump, sonst führt ein Schaden direkt in die Pleite. */
    fun canPayRepair(state: GameState, costMio: Double): Boolean =
        costMio <= state.budgetMio - Economy.bankruptcyLimitMio(state) / 2

    fun place(state: GameState, wanted: BuildOrder): PlaceResult {
        // Der Preis des Anbieters gilt ab der Unterschrift.
        val order = if (wanted is BuildOrder.BuildPlant && wanted.deal == Deal.SUPPLIER) wanted.copy(priceEur = Deals.priceEur(state, wanted.type, wanted.region, wanted.capacityKw)) else wanted
        if (state.outcome != Outcome.RUNNING) return PlaceResult.Rejected(RejectReason.GAME_OVER)
        when (order) {
            is BuildOrder.BuildPlant -> {
                val st = state.station(order.stationId) ?: return PlaceResult.Rejected(RejectReason.UNKNOWN_STATION)
                val range = Placement.plantRange(order.type, st.kind)?.let { Deals.range(it, order.deal) } ?: return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                val far = st.kind == StationKind.INFEED
                if (!unlocked(state, order.type) || !far && (order.region != null || order.deal != Deal.OWN || !Home.allows(order.type))) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                if (order.region != null && order.region.limitKw(state, order.type) == 0 || !Deals.offers(order.deal, order.type)) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                if (order.capacityKw !in range.min..range.max) return PlaceResult.Rejected(RejectReason.INVALID_CAPACITY)
                if (order.capacityKw > Ground.freeKw(state, order.type, st.id, region = order.region)) return PlaceResult.Rejected(RejectReason.NO_SPACE)
            }
            is BuildOrder.BuildLine -> {
                val a = state.station(order.from)
                val b = state.station(order.to)
                if (a == null || b == null) return PlaceResult.Rejected(RejectReason.UNKNOWN_STATION)
                if (a.id == b.id) return PlaceResult.Rejected(RejectReason.SAME_STATION)
                val v = Placement.lineVoltage(a.kind, b.kind) ?: return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                val range = Placement.lineRange(v)
                if (order.capacityKw !in range.min..range.max) return PlaceResult.Rejected(RejectReason.INVALID_CAPACITY)
            }
            is BuildOrder.UpgradeLine -> {
                val l = state.lines.firstOrNull { it.id == order.lineId } ?: return PlaceResult.Rejected(RejectReason.UNKNOWN_STATION)
                if (order.addKw < 1 || order.addKw > Placement.lineRange(l.voltage).max) return PlaceResult.Rejected(RejectReason.INVALID_CAPACITY)
            }
            is BuildOrder.UpgradeTransformer -> {
                val st = state.station(order.stationId) ?: return PlaceResult.Rejected(RejectReason.UNKNOWN_STATION)
                val range = Placement.upgradeRange(st.kind)
                if (order.addKw !in range.min..range.max) return PlaceResult.Rejected(RejectReason.INVALID_CAPACITY)
            }
            is BuildOrder.Repower -> {
                val p = state.plants.firstOrNull { it.id == order.plantId } ?: return PlaceResult.Rejected(RejectReason.UNKNOWN_STATION)
                val st = state.station(p.stationId) ?: return PlaceResult.Rejected(RejectReason.UNKNOWN_STATION)
                val range = Placement.plantRange(order.type, st.kind)?.let { Deals.range(it, p.deal) } ?: return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                if (p.deal == Deal.SUPPLIER) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                if (order.capacityKw !in range.min..range.max) return PlaceResult.Rejected(RejectReason.INVALID_CAPACITY)
                if (plantBusy(state, p.id) || !unlocked(state, order.type)) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                if (order.capacityKw > Ground.freeKw(state, order.type, st.id, p)) return PlaceResult.Rejected(RejectReason.NO_SPACE)
            }
            is BuildOrder.Extend -> {
                val p = state.plants.firstOrNull { it.id == order.plantId } ?: return PlaceResult.Rejected(RejectReason.UNKNOWN_STATION)
                if (p.remainingMonths > EXTEND_MAX_REMAINING || plantBusy(state, p.id)) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
            }
            is BuildOrder.Decommission -> {
                if (state.plants.none { it.id == order.plantId }) return PlaceResult.Rejected(RejectReason.UNKNOWN_STATION)
                if (plantBusy(state, order.plantId)) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
            }
            is BuildOrder.RepairPlant, is BuildOrder.RepairLine, is BuildOrder.RepairStation ->
                if (isBeingRepaired(state, order)) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
        }
        val cost = orderCost(state, order) ?: return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
        val (fin, finType) = when (order) {
            is BuildOrder.BuildPlant -> order.financing to order.type
            is BuildOrder.Repower -> order.financing to order.type
            else -> Financing.CASH to null
        }
        val share = if (finType != null) financingShare(fin, finType, cost) else 0.0
        if (share < 0) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
        val financed = cost * share
        val upfront = cost - financed
        val isRepair = order is BuildOrder.RepairPlant || order is BuildOrder.RepairLine || order is BuildOrder.RepairStation
        if (if (isRepair) !canPayRepair(state, upfront) else upfront > state.budgetMio) return PlaceResult.Rejected(RejectReason.NOT_ENOUGH_MONEY)
        val months = buildMonths(state, order) ?: return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
        val project = Project(state.nextId, order, months, cost)
        val debt = if (financed > 0 && finType != null) {
            val citizens = fin == Financing.CITIZENS
            val rate = Economy.loanRate(state, citizens)
            val n = if (citizens) CITIZENS_MONTHS else LOAN_MONTHS
            val pay = annuity(financed, rate, n)
            Debt(state.nextId + 1, "${finType.label} (${fin.label})", financed, pay, n, citizens, rate)
        } else null
        return PlaceResult.Placed(
            state.copy(
                budgetMio = state.budgetMio - upfront,
                spentOnBuildingMio = state.spentOnBuildingMio + cost,
                projects = state.projects + project,
                debts = if (debt != null) state.debts + debt else state.debts,
                nextId = state.nextId + if (debt != null) 2 else 1,
            ),
        )
    }

    // ---- Netzmodell ------------------------------------------------------------------------

    internal fun bus(stationId: String, v: Voltage) = "$stationId:${v.name}"

    /** Das Überlandnetz jenseits der Einspeisung. */
    private fun outside(stationId: String) = "$stationId:OUT"

    private fun trendKw(state: GameState, trend: Trend, stationId: String): Double =
        state.trendKw[trend]?.get(stationId) ?: 0.0

    /** Spitzenlast einer Ortsnetzstation im laufenden Monat in kW (Grundlast, Wallboxen, Wärmepumpen, Neubau, Sparen). */
    fun stationLoadKw(state: GameState, stationId: String): Double = stationParts(state, stationId).sum()

    /** Dieselbe Last, aufgeteilt nach [CustomerGroup]. Dach, Auto und Heizung gehören zu den Haushalten. */
    internal fun stationParts(state: GameState, stationId: String): DoubleArray {
        val parts = DoubleArray(CustomerGroup.entries.size)
        fun add(g: CustomerGroup, kw: Double) { parts[g.ordinal] += kw * Contracts.flex(state, g) }
        val season = 1 + Rules.DEMAND_SEASON_AMPLITUDE * Rules.seasonFactor(state.monthOfYear)
        for ((type, kw) in state.baseLoadKw[stationId].orEmpty()) add(CustomerGroup.of(type), kw * growth(type.growthPerMonth, state.month) * season * coldSnap(state))
        // Wärmepumpen laufen im Winter voll und im Sommer kaum.
        val heat = trendKw(state, Trend.HEAT_PUMP, stationId) * (0.5 + 0.5 * Rules.seasonFactor(state.monthOfYear)) *
            (if (state.has(Tech.DISTRICT_HEAT)) 0.7 else 1.0) * coldSnap(state)
        // Netzdienliche Heimspeicher kappen einen Teil der Spitze
        val storage = trendKw(state, Trend.HOME_STORAGE, stationId) * storageShaving(state)
        val wallbox = trendKw(state, Trend.WALLBOX, stationId) * if (state.has(Tech.V2G)) 0.6 else 1.0
        add(CustomerGroup.PRIVATE, heat - storage + wallbox + trendKw(state, Trend.HOUSING, stationId))
        for (s in state.settlements) if (s.stationId == stationId) add(CustomerGroup.of(s.kind), s.loadKw)
        val used = (1 - state.savingFraction) * (if (state.has(Tech.SMART_METER)) 0.97 else 1.0) *
            (if (state.has(Tech.DYNAMIC_TARIFF)) 0.95 else 1.0)
        for (i in parts.indices) parts[i] *= used
        return parts
    }

    private fun coldSnap(state: GameState) = if (state.market.on(MarketEvent.COLD_SNAP)) 1.10 else 1.0

    /** Erzeugung der Dach-PV an einer Ortsnetzstation im laufenden Monat in kW. */
    fun stationPvKw(state: GameState, stationId: String): Double =
        trendKw(state, Trend.PV, stationId) * avail(state, PlantType.SOLAR)

    fun externalLoadKw(state: GameState, st: Station): Double = externalParts(state, st).sum()

    /** Umland und Ansiedlungen direkt am Umspannwerk, aufgeteilt nach [CustomerGroup]. */
    internal fun externalParts(state: GameState, st: Station): DoubleArray {
        val season = 1 + Rules.DEMAND_SEASON_AMPLITUDE * Rules.seasonFactor(state.monthOfYear)
        val organic = st.externalLoadKw * growth(state.externalGrowthPerMonth, state.month)
        val parts = DoubleArray(CustomerGroup.entries.size) { organic * Contracts.EXTERNAL_MIX[it] }
        for (s in state.settlements) if (s.stationId == st.id) parts[CustomerGroup.of(s.kind).ordinal] += s.loadKw
        val used = season * coldSnap(state) * (1 - state.savingFraction) * (if (state.has(Tech.DEMAND_RESPONSE)) 0.92 else 1.0)
        for (g in CustomerGroup.entries) parts[g.ordinal] *= used * Contracts.flex(state, g)
        return parts
    }

    fun setPolicy(state: GameState, trend: Trend, level: Int): GameState =
        state.copy(policy = state.policy + (trend to level.coerceIn(0, Policy.MAX_LEVEL)))

    /** Ein Monat Entwicklung bei der gewählten Politik: mehr PV, Wallboxen, Wärmepumpen, Neubau, Gewerbe, Sparen. */
    fun advanceTrends(state: GameState): GameState {
        fun mult(t: Trend) = Policy.multiplier(state.policy[t] ?: Policy.DEFAULT_LEVEL)
        val secondary = state.stations.filter { it.kind == StationKind.SECONDARY }
        // Wohn- und Gewerbegebiete wachsen nicht stetig, sondern als einzelne Ansiedlungen (siehe Society).
        val perStation = listOf(Trend.PV, Trend.WALLBOX, Trend.HEAT_PUMP, Trend.HOME_STORAGE)
        val trends = HashMap<Trend, Map<String, Double>>()
        for (t in perStation) {
            val old = state.trendKw[t].orEmpty()
            trends[t] = secondary.associate { st ->
                val peak0 = state.baseLoadKw[st.id].orEmpty().values.sum()
                st.id to ((old[st.id] ?: 0.0) + peak0 * t.monthlyRate * mult(t) * (if (t == Trend.PV && state.has(Tech.AGRI_PV)) 1.3 else 1.0) *
                    (if (t == Trend.PV && state.has(Tech.ENERGY_SHARING)) 1.2 else 1.0)).coerceAtMost(peak0 * t.cap)
            }
        }
        val saving = (state.savingFraction + Trend.SAVING.monthlyRate * mult(Trend.SAVING) * Contracts.savingIncentive(state)).coerceAtMost(Trend.SAVING.cap)
        return state.copy(trendKw = trends, savingFraction = saving)
    }

    private fun policyCostMio(state: GameState) =
        Trend.entries.sumOf { Policy.costMioPerMonth(it, state.policy[it] ?: Policy.DEFAULT_LEVEL) }

    private fun policyTrust(state: GameState) =
        Trend.entries.sumOf { Policy.trustPerMonth(it, state.policy[it] ?: Policy.DEFAULT_LEVEL) }

    private fun energyMwh(kw: Double) = kw / 1000.0 * Rules.HOURS_PER_MONTH * Rules.LOAD_FACTOR

    // ---- Forschung und Automatik --------------------------------------------------------------

    /** Repariert alles Defekte auf einmal, soweit das Geld reicht (nicht den Fernnetz-Anschluss). */
    fun repairAll(state: GameState): GameState {
        var s = state
        val orders = state.stations.filter { it.outageMonthsLeft > 0 && it.kind != StationKind.INFEED }.map { BuildOrder.RepairStation(it.id) } +
            state.lines.filter { it.outageMonthsLeft > 0 }.map { BuildOrder.RepairLine(it.id) } +
            state.plants.filter { it.needsRepair }.map { BuildOrder.RepairPlant(it.id) }
        for (o in orders) (place(s, o) as? PlaceResult.Placed)?.let { s = it.state }
        return s
    }

    fun answerZone(state: GameState, accept: Boolean): GameState {
        if (!state.zoneOffer) return state
        if (!accept) return Zone.decline(state)
        val (s, news) = Zone.accept(state)
        return if (news == null) s else s.copy(news = (s.news + news).takeLast(Society.NEWS_LIMIT))
    }

    fun research(state: GameState, tech: Tech): PlaceResult {
        if (state.outcome != Outcome.RUNNING) return PlaceResult.Rejected(RejectReason.GAME_OVER)
        if (state.has(tech) || tech in state.research) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
        if (tech.requires.any { !state.has(it) } || state.month < tech.fromMonth || state.research.size >= Tech.MAX_PARALLEL) {
            return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
        }
        if (tech.costMio > state.budgetMio) return PlaceResult.Rejected(RejectReason.NOT_ENOUGH_MONEY)
        return PlaceResult.Placed(state.copy(budgetMio = state.budgetMio - tech.costMio, research = state.research + (tech to tech.months)))
    }

    fun setAutomation(state: GameState, repair: Boolean = state.autoRepair, reserveMio: Double = state.reserveMio): GameState =
        if (state.has(Tech.SMART_METER)) state.copy(autoRepair = repair, reserveMio = reserveMio) else state

    const val REPOWER_SAME_FACTOR = 0.8
    const val REPOWER_OTHER_FACTOR = 0.9
    const val LOAN_MIN_COST_MIO = 2.0
    const val CITIZENS_MIN_COST_MIO = 1.0
    const val LOAN_MONTHS = 96
    const val LOAN_RATE = 0.06
    const val CITIZENS_MONTHS = 84
    const val CITIZENS_RATE = 0.035
    const val EXTEND_COST_FACTOR = 0.25
    const val EXTEND_MONTHS = 36
    const val EXTEND_MAX_REMAINING = 36
    const val PLANT_RETIRE_GRACE = 24

    /** Legt fest, was am Lebensende dieser Anlage von selbst passiert. */
    fun setRule(state: GameState, plantId: Int, rule: PlantRule): GameState =
        state.copy(plants = state.plants.map { if (it.id == plantId) it.copy(rule = rule) else it })

    /** Der Auftrag, den die Regel dieser Anlage auslöst, oder null ohne Regel. */
    fun ruleOrder(state: GameState, p: Plant): BuildOrder? = when (p.rule.kind) {
        LifeRule.ASK -> null
        LifeRule.EXTEND -> BuildOrder.Extend(p.id)
        LifeRule.DEMOLISH -> BuildOrder.Decommission(p.id)
        LifeRule.REBUILD -> if (p.deal == Deal.SUPPLIER) null else {
            // Ist für den gewünschten Ersatz kein Platz mehr, wird das Alte erneuert.
            val wish = p.rule.type ?: p.type
            val type = if (Ground.range(state, wish, p.stationId, p) != null) wish else p.type
            Ground.range(state, type, p.stationId, p)?.let { r ->
                val o = BuildOrder.Repower(p.id, type, (p.rule.capacityKw ?: p.capacityKw).coerceIn(r.min, r.max), p.rule.financing)
                // Passt die Finanzierung nicht mehr (z. B. zu kleiner Betrag), wird bar bezahlt.
                if (financingShare(o.financing, type, orderCost(state, o) ?: 0.0) < 0) o.copy(financing = Financing.CASH) else o
            }
        }
    }

    /** So viele Monate vor dem Lebensende startet die Regel, damit die Arbeiten rechtzeitig fertig sind. */
    fun ruleLeadMonths(state: GameState, p: Plant): Int =
        ruleOrder(state, p)?.let { buildMonths(state, it) } ?: 0

    /** Führt die Regeln aller Anlagen aus, die jetzt fällig sind. Fehlt Geld, wird es jeden Monat neu versucht. */
    fun applyRules(state: GameState): Pair<GameState, List<NewsItem>> {
        var s = state
        val news = mutableListOf<NewsItem>()
        for (p in state.plants) {
            if (plantBusy(s, p.id)) continue
            val order = ruleOrder(s, p) ?: continue
            val late = ruleLeadMonths(s, p) - p.remainingMonths
            if (late < 0) continue
            when (val r = place(s, order)) {
                is PlaceResult.Placed -> {
                    s = r.state
                    news += NewsItem(state.month, NewsIcon.WRENCH, NewsTone.INFO, "Regel: ${p.rule.kind.label} gestartet",
                        "${p.type.label} (${p.capacityKw / 1000.0} MW) erreicht das Lebensende.")
                }
                is PlaceResult.Rejected -> if (r.reason == RejectReason.NOT_ENOUGH_MONEY && late % 6 == 0) {
                    news += NewsItem(state.month, NewsIcon.CASH, NewsTone.WARN, "Regel wartet auf Geld",
                        "${p.rule.kind.label} für ${p.type.label} (${p.capacityKw / 1000.0} MW) ist fällig, aber das Konto reicht nicht.")
                }
            }
        }
        return s to news
    }

    /** Repariert Defektes von selbst. Im Monatsspiel macht das der Wartungsvertrag mit Geldreserve, im Tagesspiel ([always]) die Trupps. */
    fun autopilot(state: GameState, always: Boolean = false): Pair<GameState, NewsItem?> {
        if (!always && (!state.has(Tech.SMART_METER) || !state.autoRepair)) return state to null
        var s = state
        val done = mutableListOf<String>()
        fun attempt(order: BuildOrder, label: String) {
            if (s.projects.any { it.order == order }) return
            val cost = orderCost(s, order) ?: return
            if (!always && s.budgetMio - cost < s.reserveMio) return
            (place(s, order) as? PlaceResult.Placed)?.let { s = it.state; done += label }
        }
        for (st in state.stations.filter { it.outageMonthsLeft > 0 && it.kind != StationKind.INFEED }) attempt(BuildOrder.RepairStation(st.id), "Trafo ${st.name} repariert")
        for (l in state.lines.filter { it.outageMonthsLeft > 0 }) attempt(BuildOrder.RepairLine(l.id), "Leitung repariert")
        for (p in state.plants.filter { it.needsRepair }) attempt(BuildOrder.RepairPlant(p.id), "${p.type.label} repariert")
        val news = if (done.isEmpty()) null else NewsItem(
            state.month, NewsIcon.WRENCH, NewsTone.INFO, "Wartungsvertrag: ${done.size} Reparaturen",
            done.take(4).joinToString(", ") + if (done.size > 4) " und ${done.size - 4} weitere." else ".",
        )
        return s to news
    }

    /**
     * Einsatz aller Quellen in einem Monat. Ändert nichts und würfelt nicht.
     * [ran]: Mittlere Leistung der Anlagen, wenn der Monat Tag für Tag gespielt wurde. Dann steht der Fahrplan schon fest.
     */
    fun dispatch(state: GameState, ran: Map<Int, Int> = emptyMap()): Dispatch {
        val importPrice = Economy.importPrice(state)

        // 1. Bedarf an allen Sammelschienen
        val demand = LinkedHashMap<String, Int>()
        for (st in state.stations) {
            when (st.kind) {
                StationKind.INFEED -> { demand[bus(st.id, Voltage.HV)] = 0; demand[outside(st.id)] = 0 }
                StationKind.SUBSTATION -> {
                    demand[bus(st.id, Voltage.HV)] = 0
                    demand[bus(st.id, Voltage.MV)] = ceil(externalLoadKw(state, st)).toInt()
                }
                StationKind.SECONDARY -> {
                    demand[bus(st.id, Voltage.MV)] = 0
                    demand[bus(st.id, Voltage.LV)] = ceil(stationLoadKw(state, st.id)).toInt()
                }
            }
        }

        // 2. Einspeiser: Überlandnetz und Kraftwerke
        val infeeds = state.stations.filter { it.kind == StationKind.INFEED }
        val infeedSupplyId = infeeds.withIndex().associate { (i, st) -> st.id to -(i + 1) }
        val supplies = mutableListOf<PowerFlow.Supply>()
        for (st in infeeds) {
            val kw = if (st.outageMonthsLeft == 0) st.transformerKw else 0
            supplies += PowerFlow.Supply(infeedSupplyId.getValue(st.id), outside(st.id), kw, importPrice)
        }
        val stationById = state.stations.associateBy { it.id }
        for (p in state.plants.filter { it.outageMonthsLeft == 0 }) {
            val st = stationById.getValue(p.stationId)
            val charge = if (p.type == PlantType.SEASONAL) seasonalCharge(state) else 1.0
            val fixed = ran[p.id]
            val kw = fixed ?: (p.capacityKw * avail(state, p) * charge * (if (p.remainingMonths < 0) 0.75 else 1.0)).roundToInt()
            if (kw > 0) {
                val at = if (st.kind == StationKind.INFEED) outside(st.id) else bus(st.id, Placement.voltage(p.type, st.kind))
                supplies += PowerFlow.Supply(p.id, at, kw, if (fixed != null || p.deal == Deal.SUPPLIER) 0 else marginalCost(state, p.type))
            }
        }

        // Dach-PV der Haushalte speist in die Niederspannung ein
        val pvSupplyIds = HashMap<String, Int>()
        state.stations.filter { it.kind == StationKind.SECONDARY }.forEachIndexed { i, st ->
            val kw = stationPvKw(state, st.id).roundToInt()
            if (kw > 0) {
                pvSupplyIds[st.id] = -(1000 + i)
                supplies += PowerFlow.Supply(-(1000 + i), bus(st.id, Voltage.LV), kw, 0)
            }
        }

        // 3. Leitungen und Transformatoren in Betrieb
        val edges = mutableListOf<PowerFlow.LineCap>()
        val activeLines = state.lines.filter { it.outageMonthsLeft == 0 }
        for (l in activeLines) edges += PowerFlow.LineCap(l.id, bus(l.from, l.voltage), bus(l.to, l.voltage), effLineKw(state, l))
        val trafoEdgeIds = HashMap<String, Int>()
        state.stations.forEachIndexed { i, st ->
            val (upper, lower) = when (st.kind) {
                StationKind.SUBSTATION -> bus(st.id, Voltage.HV) to bus(st.id, Voltage.MV)
                StationKind.SECONDARY -> bus(st.id, Voltage.MV) to bus(st.id, Voltage.LV)
                // Zukauf und Fernkraftwerke teilen sich den Anschluss ans Überlandnetz.
                StationKind.INFEED -> outside(st.id) to bus(st.id, Voltage.HV)
            }
            val id = TRAFO_ID_BASE + i
            trafoEdgeIds[st.id] = id
            if (st.outageMonthsLeft == 0) edges += PowerFlow.LineCap(id, upper, lower, effTrafoKw(state, st))
        }

        val flow = PowerFlow.solve(demand, supplies, edges)

        fun produced(id: Int) = flow.producedKw[id] ?: 0
        val importParts = Economy.importParts(state)
        val byId = state.plants.associateBy { it.id }
        val gridIds = infeedSupplyId.values.toSet()
        val roofIds = pvSupplyIds.values.toSet()
        val offers = supplies.filter { it.id in gridIds }.map { MarketOffer(null, null, it.kw, produced(it.id), importParts) } +
            supplies.filter { it.id in byId }.map { MarketOffer(byId.getValue(it.id).type, it.id, it.kw, produced(it.id), Economy.marginalParts(state, byId.getValue(it.id))) } +
            (if (roofIds.isEmpty()) emptyList()
            else listOf(MarketOffer(PlantType.SOLAR, null, supplies.filter { it.id in roofIds }.sumOf { it.kw }, roofIds.sumOf { produced(it) }, CostParts(other = Economy.ROOF_EUR))))
        return Dispatch(
            demand, flow, activeLines, infeedSupplyId, trafoEdgeIds, offers,
            demand.values.sum(), flow.servedKw.values.sum(), gridIds.sumOf { produced(it) }, roofIds.sumOf { produced(it) },
            state.plants.filter { Ground.isFar(state, it.stationId) }.sumOf { produced(it.id) },
        )
    }

    fun upkeepLinesMio(state: GameState): Double =
        state.lines.sumOf { it.capacityKw / 1000.0 * it.lengthM / 1000.0 * (if (it.voltage == Voltage.HV) 0.0002 else 0.0003) } * Economy.upkeepFactor(state)
    fun upkeepStationsMio(state: GameState): Double = state.stations.sumOf { it.transformerKw / 1000.0 * 0.0004 } * Economy.upkeepFactor(state)
    fun upkeepPlantsMio(state: GameState): Double = state.plants.sumOf { Deals.upkeepMio(it) } * Economy.upkeepFactor(state)
    /** Unterhalt für Netz und Anlagen im Monat, Personal eingerechnet. */
    fun upkeepMio(state: GameState): Double = upkeepLinesMio(state) + upkeepStationsMio(state) + upkeepPlantsMio(state)

    /** Einnahmen und Kosten, die vom Einsatz der Kraftwerke abhängen. */
    fun books(state: GameState, d: Dispatch): Books {
        val produced = state.plants.associate { it.id to (d.flow.producedKw[it.id] ?: 0) }
        val climate = Society.climate(state, produced, d.importKw, d.pvKw, d.servedKw, d.demandKw)
        return Books(
            sales = Contracts.bills(state).associate { it.group to Contracts.revenueMio(it, if (d.demandKw == 0) 0.0 else d.servedKw.toDouble() / d.demandKw) },
            roofMio = energyMwh(d.pvKw.toDouble()) * Economy.ROOF_EUR / 1e6,
            importCostMio = energyMwh(d.importKw.toDouble()) * Economy.importPrice(state) / 1e6,
            localFuelMio = state.plants.sumOf { energyMwh(produced.getValue(it.id).toDouble()) * Economy.marginalCost(state, it) } / 1e6,
            upkeepPlantsMio = upkeepPlantsMio(state),
            feedInFeeMio = Economy.feedInFeeMio(state),
            servicesMio = Economy.servicesMio(state),
            climate = climate,
            premiumMio = Society.premiumMio(state, climate),
            co2CostMio = d.offers.sumOf { energyMwh(it.usedKw.toDouble()) * it.cost.co2 } / 1e6,
        )
    }

    fun endMonth(initial: GameState, random: Random = Random.Default): MonthResult {
        if (initial.outcome != Outcome.RUNNING) return MonthResult(initial, emptyReport(initial))
        val (ruled, ruleNews) = applyRules(initial)
        val (state0, autoNews) = autopilot(ruled)
        // Wurde jeder Tag einzeln gespielt, stehen Wetter, Störungen und Stromkosten schon fest.
        val ops = state0.ops
        val daily = ops.complete
        val dunkel = if (daily) Workdays.month(state0, state0.month).any { it.flaute } else state0.monthOfYear in listOf(10, 11, 0, 1) && random.nextDouble() < 0.12
        val state1 = state0.copy(renewFactor = if (dunkel && !daily) 0.25 else 1.0)
        val (market, marketNews) = Economy.step(state1, random)
        val state = state1.copy(market = market)
        val monthOfYear = state.monthOfYear
        val events = mutableListOf<GameEvent>()

        // 1. bis 3. Wer liefert wohin?
        val d = dispatch(state, if (daily) state.plants.filter { it.id in ops.runKw && it.outageMonthsLeft == 0 }.associate { it.id to (ops.runKw.getValue(it.id) / Workdays.DAYS).roundToInt() } else emptyMap())
        val risk = if (daily) 0.0 else riskFactor(state)
        val demand = d.demand
        val flow = d.flow
        val activeLines = d.activeLines
        val stationById = state.stations.associateBy { it.id }

        // 4. Geld
        val demandTotal = d.demandKw
        val servedTotal = d.servedKw
        val importKw = d.importKw
        val pvProducedKw = d.pvKw
        val localKw = state.plants.sumOf { flow.producedKw[it.id] ?: 0 }
        val b = books(state, d)
        val revenue = b.revenueMio
        val importCost = if (daily) ops.tradeMio else b.importCostMio
        val localFuel = if (daily) ops.fuelMio else b.localFuelMio
        val staff = if (daily) ops.staffMio else 0.0
        val upkeepShare = if (daily) 1 - Workdays.LABOUR else 1.0
        val fuel = importCost + localFuel + b.roofMio
        val upkeepPlants = b.upkeepPlantsMio * upkeepShare
        val upkeepLines = upkeepLinesMio(state) * upkeepShare
        val upkeepStations = upkeepStationsMio(state) * upkeepShare
        val upkeep = upkeepPlants + upkeepLines + upkeepStations
        val gridFee = Economy.gridFeeMio(state, importKw + d.farKw)
        val feedInFee = b.feedInFeeMio
        val services = b.servicesMio
        val policyCost = policyCostMio(state)
        val climate = b.climate
        val taxMio = Society.taxMio(state)
        val premiumMio = b.premiumMio
        val dividendMio = Society.dividendMio(state, revenue)
        val debtMio = state.debts.sumOf { it.monthlyMio }
        // Handel, Brennstoff und Löhne sind im Tagesspiel schon bezahlt.
        val prepaid = if (daily) importCost + localFuel else 0.0
        val budgetBefore = state.budgetMio + revenue - fuel - upkeep - policyCost + taxMio + premiumMio - dividendMio - debtMio -
            gridFee - feedInFee + services + prepaid
        val year = state.regYear.copy(
            revenueMio = state.regYear.revenueMio + revenue, netMio = state.regYear.netMio + budgetBefore - state.budgetMio - prepaid - staff,
        )
        val yearEnds = state.monthOfYear == 11
        val clawback = if (yearEnds) Economy.clawbackMio(year, budgetBefore, state.spentOnBuildingMio) else 0.0
        val budgetAfter = budgetBefore - clawback

        // 5. Stimmung der Ortsnetzgebiete
        val feePenalty = Contracts.penalty(Contracts.bills(state))
        val secondary = state.stations.filter { it.kind == StationKind.SECONDARY }
        val satParts = mutableListOf<Pair<Double, Satisfaction>>()
        val reports = secondary.map { st ->
            val lv = bus(st.id, Voltage.LV)
            val dem = demand.getValue(lv)
            val served = flow.servedKw.getValue(lv)
            val servedFraction = if (dem <= 0) 1.0 else served.toDouble() / dem
            var pollution = 0.0
            for (p in state.plants) {
                val prod = flow.producedKw[p.id] ?: 0
                if (prod <= 0 || p.type.pollutionPerMw == 0.0 || Ground.isFar(state, p.stationId)) continue
                val d = kotlin.math.hypot(p.x - st.x, p.y - st.y)
                pollution += p.type.pollutionPerMw * prod / 1000.0 * max(0.0, 1.0 - d / p.type.pollutionRadiusM)
            }
            val pollutionPenalty = min(Rules.POLLUTION_PENALTY_MAX, pollution)
            val blackoutPenalty = min(Rules.BLACKOUT_PENALTY_MAX, (1.0 - servedFraction) * Rules.BLACKOUT_PENALTY_PER_FRACTION)
            val sat = Society.satisfaction(state, st.id, feePenalty, blackoutPenalty, pollutionPenalty, climate)
            satParts += (state.residents[st.id] ?: 1.0).coerceAtLeast(1.0) to sat
            val target = sat.total
            val old = state.mood[st.id] ?: Rules.START_MOOD
            val mood = old + (target - old) * Rules.MOOD_RATE
            if (dem - served > 0 && servedFraction < 0.98) events += GameEvent.Blackout(st.id, dem - served)
            if (feePenalty >= 20.0 && mood < 50.0) events += GameEvent.FeeProtest(st.id)
            if (pollutionPenalty >= 12.0) events += GameEvent.PollutionProtest(st.id)
            StationReport(st.id, dem, served, mood, feePenalty, pollutionPenalty)
        }
        val newMood = reports.associate { it.stationId to it.mood }
        val satWeight = satParts.sumOf { it.first }.coerceAtLeast(1.0)
        fun avg(f: (Satisfaction) -> Double) = (satParts.sumOf { it.first * f(it.second) } / satWeight).coerceIn(0.0, 100.0)
        val satisfaction = Satisfaction(avg { it.fee }, avg { it.security }, avg { it.climate }, avg { it.image })

        // 5b. Wutbürger
        val unservedFraction = if (demandTotal <= 0) 0.0 else (demandTotal - servedTotal).toDouble() / demandTotal
        val targets = Society.angerTargets(state, feePenalty, reports.maxOfOrNull { it.pollutionPenalty } ?: 0.0, unservedFraction)
        val anger = Society.moveAnger(state.anger, targets)
        val news = mutableListOf<NewsItem>()
        news += Society.angerNews(state.month, state.anger, anger)
        news += ruleNews
        autoNews?.let { news += it }
        if (dunkel) news += NewsItem(state.month, NewsIcon.WRENCH, NewsTone.WARN, "Dunkelflaute",
            "Kaum Wind und Sonne ${if (daily) "für ein paar Tage" else "in diesem Monat: Wind und Solar liefern nur ein Viertel"}. Der Rest kommt aus regelbaren Kraftwerken, Speichern oder dem Fernnetz.")
        news += marketNews
        if (clawback > 0.0) news += NewsItem(state.month, NewsIcon.CASH, NewsTone.WARN, "Regulierungsbehörde zieht Überschuss ein",
            "Netze sind ein Monopol, deshalb ist der Gewinn begrenzt. %.1f Mio. € gehen an die Kunden zurück. Wer investiert oder die Preise senkt, behält mehr davon.".format(java.util.Locale.GERMANY, clawback))

        // 6. Bürgermeister
        val weights = reports.associate { it.stationId to (state.residents[it.stationId] ?: 1.0).coerceAtLeast(1.0) }
        val totalWeight = weights.values.sum()
        val avgMood = if (totalWeight == 0.0) 0.0 else reports.sumOf { it.mood * weights.getValue(it.stationId) } / totalWeight
        // Auch das Umland (Gewerbe, Nachbarorte hinter dem Umspannwerk) zählt: Lücken dort kosten Vertrauen.
        val extBuses = state.stations.filter { it.kind == StationKind.SUBSTATION }.map { bus(it.id, Voltage.MV) }
        val extDemand = extBuses.sumOf { demand.getValue(it) }
        val extUnservedFraction = if (extDemand <= 0) 0.0 else
            extBuses.sumOf { demand.getValue(it) - (flow.servedKw[it] ?: 0) }.toDouble() / extDemand
        val extPenalty = min(Rules.BLACKOUT_PENALTY_MAX, extUnservedFraction * Rules.BLACKOUT_PENALTY_PER_FRACTION)
        val trustTarget = (avgMood - extPenalty + policyTrust(state) + Society.trustEffect(state, anger) - if (budgetAfter < 0) Rules.DEBT_TRUST_PENALTY else 0.0).coerceIn(0.0, 100.0)
        // Tage, an denen der Anschluss nicht reichte, gehen im Monatsmittel unter und zählen deshalb extra.
        val dayGap = if (!daily || ops.loadMwh <= 0) 0.0 else min(3.0, 60.0 * max(0.0, ops.shortMwh / ops.loadMwh - unservedFraction))
        val trust = (state.mayorTrust - dayGap + (trustTarget - state.mayorTrust) * Rules.MAYOR_RATE).coerceIn(0.0, 100.0)
        if (trust < 40.0) events += GameEvent.MayorWarning

        // 7. Auslastung und Engpässe
        val lineUtil = activeLines.associate { l ->
            l.id to if (l.capacityKw == 0) 0.0 else (flow.lineLoadKw[l.id] ?: 0).toDouble() / effLineKw(state, l)
        }
        lineUtil.filterValues { it >= 0.999 }.keys.forEach { events += GameEvent.CongestedLine(it) }
        val trafoUtil = HashMap<String, Double>()
        for (st in state.stations) {
            if (st.outageMonthsLeft > 0 || st.transformerKw == 0) continue
            val load = flow.lineLoadKw[d.trafoEdgeIds.getValue(st.id)] ?: 0
            trafoUtil[st.id] = load.toDouble() / effTrafoKw(state, st)
        }
        trafoUtil.filterValues { it >= 0.999 }.keys.forEach { events += GameEvent.CongestedTransformer(it) }

        // 8. Ausfälle: laufende Reparaturen zählen herunter, intakte Teile können neu ausfallen
        val plants = state.plants.mapNotNull { p0 ->
            val p = p0.copy(ageMonths = p0.ageMonths + 1, meanKw = PlantCosts.nextMean(p0, flow.producedKw[p0.id] ?: 0))
            val name = p.type.label
            if (p.deal == Deal.SUPPLIER) {
                if (p.rule.kind == LifeRule.ASK && p.remainingMonths in listOf(12, 3)) news += NewsItem(state.month, NewsIcon.CASH, NewsTone.WARN, "Liefervertrag läuft aus",
                    "$name ${p.region?.place ?: ""}: Noch ${p.remainingMonths} Monate. Verlängern kannst du unter Bauen › Kraftwerke.")
                if (p.remainingMonths <= 0 && !plantBusy(state, p.id)) {
                    news += NewsItem(state.month, NewsIcon.CASH, NewsTone.INFO, "Liefervertrag beendet", "$name ${p.region?.place ?: ""} liefert ${p.capacityKw / 1000.0} MW jetzt an andere.")
                    return@mapNotNull null
                }
            } else if (p.rule.kind == LifeRule.ASK) when (p.remainingMonths) {
                24, 6 -> news += NewsItem(state.month, NewsIcon.WRENCH, NewsTone.WARN, "$name wird alt",
                    "Noch ${p.remainingMonths} Monate Lebensdauer. Entscheide oder lege eine Regel fest (Menü Bauen › Kraftwerke), sonst fällt die Anlage aus.")
                0 -> news += NewsItem(state.month, NewsIcon.WRENCH, NewsTone.BAD, "$name am Lebensende",
                    "Die Anlage fällt jetzt häufiger aus und liefert weniger. Erneuern oder umbauen!")
            }
            if (p.ageMonths >= p.lifeMonths + PLANT_RETIRE_GRACE && !plantBusy(state, p.id)) {
                news += NewsItem(state.month, NewsIcon.WRENCH, NewsTone.BAD, "$name stillgelegt",
                    "Nach dem Lebensende ohne Erneuerung wurde die Anlage (${p.capacityKw / 1000.0} MW) abgeschaltet.")
                return@mapNotNull null
            }
            when {
                p.outageMonthsLeft > 0 -> p.copy(outageMonthsLeft = p.outageMonthsLeft - 1)
                random.nextDouble() < Rules.PLANT_FAILURE_RISK * risk * (if (p.remainingMonths < 0) 3.0 else 1.0) -> {
                    val months = outageMonths(state)
                    events += GameEvent.PlantFailed(p.id, months)
                    p.copy(outageMonthsLeft = months)
                }
                else -> p
            }
        }
        val storm = marketNews.any { it.title == MarketEvent.STORM.label }
        val exposed = state.lines.filter { it.voltage == Voltage.MV && it.outageMonthsLeft == 0 }
        val stormHit = if (storm) exposed.shuffled(random).take(max(1, exposed.size / 12)).map { it.id }.toSet() else emptySet()
        val lines = state.lines.map { l ->
            when {
                l.id in stormHit -> {
                    events += GameEvent.LineFailed(l.id, outageMonths(state))
                    l.copy(outageMonthsLeft = outageMonths(state))
                }
                l.outageMonthsLeft > 0 -> l.copy(outageMonthsLeft = l.outageMonthsLeft - 1)
                random.nextDouble() < Rules.LINE_FAILURE_RISK * risk -> {
                    val months = outageMonths(state)
                    events += GameEvent.LineFailed(l.id, months)
                    l.copy(outageMonthsLeft = months)
                }
                else -> l
            }
        }
        var stations = state.stations.map { st ->
            when {
                st.outageMonthsLeft > 0 -> st.copy(outageMonthsLeft = st.outageMonthsLeft - 1)
                st.kind == StationKind.INFEED && state.month >= Society.GRID_FAULT_FROM_MONTH &&
                    random.nextDouble() < Society.GRID_FAULT_CHANCE * (if (state.has(Tech.GRID_FORMING)) 0.5 else 1.0) -> {
                    news += NewsItem(state.month, NewsIcon.BOLT, NewsTone.BAD, "Störung im Überlandnetz",
                        "Der Strom von außen fällt einen Monat aus. Eigene Kraftwerke und Dach-PV halten das Licht an. Je unabhängiger, desto weniger Dunkelheit.")
                    st.copy(outageMonthsLeft = 1)
                }
                st.kind != StationKind.INFEED && random.nextDouble() < Rules.TRANSFORMER_FAILURE_RISK * risk -> {
                    val months = outageMonths(state)
                    events += GameEvent.TransformerFailed(st.id, months)
                    st.copy(outageMonthsLeft = months)
                }
                else -> st
            }
        }

        // 9. Baustellen
        var nextId = state.nextId
        val builtPlants = mutableListOf<Plant>()
        val merged = mutableMapOf<Int, Int>()
        val paid = HashMap<Int, Double>()
        val repowered = HashMap<Int, BuildOrder.Repower>()
        val removedPlants = HashSet<Int>()
        val extended = HashSet<Int>()
        val builtLines = mutableListOf<Line>()
        val ongoing = mutableListOf<Project>()
        val repairedPlants = mutableSetOf<Int>()
        val repairedLines = mutableSetOf<Int>()
        val repairedStations = mutableSetOf<String>()
        val upgradedLines = HashMap<Int, Int>()
        for (project in state.projects) {
            val left = project.monthsLeft - 1
            if (left > 0) {
                ongoing += project.copy(monthsLeft = left)
                continue
            }
            events += GameEvent.ProjectFinished(project.id, project.order)
            Society.projectNews(state.month, project.order)?.let { news += it }
            when (val o = project.order) {
                is BuildOrder.BuildPlant -> {
                    val st = stationById.getValue(o.stationId)
                    // Neue Anlagen stehen etwas versetzt neben der Station, damit sie nicht aufeinander liegen.
                    val n = (state.plants.count { it.stationId == st.id } + builtPlants.count { it.stationId == st.id })
                    val angle = Math.toRadians(40.0 + 50.0 * n)
                    val off = if (st.kind == StationKind.SECONDARY) 18.0 else 60.0
                    // Gleichartiger Zubau vergrößert die bestehende Anlage, außer sie wird gerade umgebaut oder abgerissen.
                    val existing = plants.firstOrNull { it.stationId == st.id && it.type == o.type && it.region == o.region && it.deal == o.deal && o.deal != Deal.SUPPLIER && !plantBusy(state, it.id) }
                    val fresh = builtPlants.indexOfFirst { it.stationId == st.id && it.type == o.type && it.region == o.region && it.deal == o.deal && o.deal != Deal.SUPPLIER }
                    when {
                        existing != null -> { merged[existing.id] = (merged[existing.id] ?: 0) + o.capacityKw; paid[existing.id] = (paid[existing.id] ?: 0.0) + project.costMio }
                        fresh >= 0 -> builtPlants[fresh] = builtPlants[fresh].copy(capacityKw = builtPlants[fresh].capacityKw + o.capacityKw, paidMio = (builtPlants[fresh].paidMio ?: 0.0) + project.costMio)
                        else -> builtPlants += Plant(
                            nextId++, o.type, st.id, o.capacityKw,
                            st.x + off * kotlin.math.cos(angle), st.y + off * kotlin.math.sin(angle), paidMio = project.costMio,
                            region = o.region, deal = o.deal, priceEur = o.priceEur, contractMonths = if (o.deal == Deal.SUPPLIER) Deals.CONTRACT_MONTHS else null,
                        )
                    }
                }
                is BuildOrder.BuildLine -> {
                    val a = stationById.getValue(o.from)
                    val b = stationById.getValue(o.to)
                    val v = Placement.lineVoltage(a.kind, b.kind) ?: Voltage.MV
                    builtLines += Line(
                        nextId++, v, o.from, o.to, o.capacityKw, distanceM(a, b),
                        doubleArrayOf(a.x, a.y, b.x, b.y),
                    )
                }
                is BuildOrder.RepairPlant -> repairedPlants += o.plantId
                is BuildOrder.RepairLine -> repairedLines += o.lineId
                is BuildOrder.RepairStation -> repairedStations += o.stationId
                is BuildOrder.Repower -> { repowered[o.plantId] = o; paid[o.plantId] = project.costMio }
                is BuildOrder.Decommission -> removedPlants += o.plantId
                is BuildOrder.Extend -> { extended += o.plantId; paid[o.plantId] = project.costMio }
                is BuildOrder.UpgradeLine -> upgradedLines[o.lineId] = (upgradedLines[o.lineId] ?: 0) + o.addKw
                is BuildOrder.UpgradeTransformer -> {
                    stations = stations.map {
                        if (it.id == o.stationId) it.copy(transformerKw = it.transformerKw + o.addKw) else it
                    }
                }
            }
        }

        // 10. Monat zählt weiter, Spielende prüfen
        val newMonth = state.month + 1
        val outcome = when {
            budgetAfter < Economy.bankruptcyLimitMio(state) -> Outcome.BANKRUPT
            newMonth >= state.termMonths ->
                if (trust >= Rules.REELECTION_TRUST) Outcome.REELECTED else Outcome.VOTED_OUT
            else -> Outcome.RUNNING
        }

        // 10b. Anreize, Ansiedlungen, Meilensteine
        val reliability = state.reliability * 0.8 + (1.0 - unservedFraction) * 0.2
        val avgMoodNew = newMood.entries.let { e ->
            val w = e.sumOf { (state.residents[it.key] ?: 1.0).coerceAtLeast(1.0) }
            if (w == 0.0) 0.0 else e.sumOf { it.value * (state.residents[it.key] ?: 1.0).coerceAtLeast(1.0) } / w
        }
        val subUtil = state.stations.filter { it.kind == StationKind.SUBSTATION }
            .maxOfOrNull { trafoUtil[it.id] ?: 1.0 } ?: 1.0
        val attr = Society.attractiveness(state, reliability, climate, subUtil, avgMoodNew)
        val (gotMilestones, milestoneNews) = Society.milestones(state, climate)
        news += milestoneNews
        val lessonCtx = Lessons.Context(dunkel, events.any { it is GameEvent.CongestedLine }, demandTotal, anger[AngerCause.BUILDING] ?: 0, clawback > 0.0)
        val newLessons = Lessons.due(state, lessonCtx)
        for (l in newLessons) news += NewsItem(state.month, NewsIcon.STAR, NewsTone.INFO, "Energiewende: ${l.title}", l.text)

        // Bürgerinitiative verzögert ein laufendes Bauprojekt
        var ongoingFinal: List<Project> = ongoing
        if ((anger[AngerCause.BUILDING] ?: 0) >= 3 && ongoing.any { it.order !is BuildOrder.RepairPlant && it.order !is BuildOrder.RepairLine && it.order !is BuildOrder.RepairStation } &&
            random.nextDouble() < 0.25
        ) {
            val victim = ongoing.first { it.order !is BuildOrder.RepairPlant && it.order !is BuildOrder.RepairLine && it.order !is BuildOrder.RepairStation }
            ongoingFinal = ongoing.map { if (it.id == victim.id) it.copy(monthsLeft = it.monthsLeft + 1, totalMonths = it.totalMonths + 1) else it }
            news += NewsItem(state.month, NewsIcon.ANGRY, NewsTone.WARN, "Bürgerinitiative bremst Bauprojekt",
                "Eine Klage der Anwohner verzögert eine Baustelle um einen Monat. Gegenmittel im Menü Politik.")
        }

        val dueTech = state.research.filterValues { it <= 1 }.keys
        val setbacks = dueTech.filter { it.stage == TechStage.RESEARCH && random.nextDouble() < Tech.SETBACK_CHANCE }.toSet()
        for (t in setbacks) news += NewsItem(state.month, NewsIcon.STAR, NewsTone.WARN, "Rückschlag: ${t.label}",
            "Forschung ist nicht planbar. Es dauert ${Tech.SETBACK_MONTHS} Monate länger.")
        val finishedTech = dueTech - setbacks
        for (t in finishedTech) {
            news += NewsItem(state.month, NewsIcon.STAR, NewsTone.GOOD, "Erforscht: ${t.label}", t.effect, big = true)
        }
        val newState0 = advanceTrends(state).copy(
            techs = state.techs + finishedTech,
            research = state.research.filterKeys { it !in finishedTech }.mapValues { (t, left) -> if (t in setbacks) Tech.SETBACK_MONTHS else left - 1 },
            lastLineUtil = lineUtil,
            lastTrafoUtil = trafoUtil,
            lessons = state.lessons + newLessons.map { it.id },
            renewFactor = 1.0,
            importPeaks = (state.importPeaks + (importKw + d.farKw)).takeLast(12),
            regYear = (if (yearEnds) RegulatoryYear(spentAtStartMio = state.spentOnBuildingMio) else year).copy(
                usualRevenueMio = if (state.regYear.usualRevenueMio == 0.0) revenue else 0.92 * state.regYear.usualRevenueMio + 0.08 * revenue,
            ),
            debts = state.debts.mapNotNull { d ->
                val r = d.yearlyRate / 12.0
                if (d.monthsLeft <= 1) null else d.copy(remainingMio = max(0.0, d.remainingMio * (1 + r) - d.monthlyMio), monthsLeft = d.monthsLeft - 1)
            },
            month = newMonth,
            budgetMio = budgetAfter,
            stations = stations.map { if (it.id in repairedStations) it.copy(outageMonthsLeft = 0) else it },
            lines = (lines + builtLines).map {
                val l = if (it.id in repairedLines) it.copy(outageMonthsLeft = 0) else it
                upgradedLines[l.id]?.let { add -> l.copy(capacityKw = l.capacityKw + add) } ?: l
            },
            plants = (plants + builtPlants).filter { it.id !in removedPlants }.map {
                var p = if (it.id in repairedPlants) it.copy(outageMonthsLeft = 0) else it
                repowered[p.id]?.let { o -> p = p.copy(type = o.type, capacityKw = o.capacityKw, ageMonths = 0, outageMonthsLeft = 0, paidMio = paid[p.id], meanKw = null) }
                if (p.id in extended && p.deal == Deal.SUPPLIER) p = p.copy(ageMonths = max(0, p.ageMonths - EXTEND_MONTHS), priceEur = Deals.priceEur(state, p.type, p.region, p.capacityKw))
                else if (p.id in extended) p = p.copy(ageMonths = max(0, p.ageMonths - EXTEND_MONTHS), paidMio = PlantCosts.paidMio(state, p) + (paid[p.id] ?: 0.0))
                // Der Zubau ist neu: das Alter der Anlage sinkt anteilig.
                merged[p.id]?.let { add ->
                    val total = p.capacityKw + add
                    p.copy(capacityKw = total, paidMio = PlantCosts.paidMio(state, p) + (paid[p.id] ?: 0.0), meanKw = p.meanKw?.let { it * total / p.capacityKw }, ageMonths = (p.ageMonths.toDouble() * p.capacityKw / total).roundToInt())
                } ?: p
            },
            projects = ongoingFinal,
            mood = newMood,
            mayorTrust = trust,
            nextId = nextId,
            outcome = outcome,
            anger = anger,
            campaignMonthsLeft = max(0, state.campaignMonthsLeft - 1),
            roundTableCooldown = max(0, state.roundTableCooldown - 1),
            reliability = reliability,
            milestones = gotMilestones,
            news = (state.news + news).takeLast(Society.NEWS_LIMIT),
        )
        val (newState1a, settleNews) = if (outcome == Outcome.RUNNING) Society.settle(newState0, attr, random) else newState0 to emptyList()
        news += settleNews
        val newStarved = reports.associate { r ->
            val old = state.starved[r.stationId] ?: 0
            r.stationId to if (r.demandKw > 0 && r.servedKw < 0.9 * r.demandKw) old + 1 else max(0, old - 1)
        }
        val (newState1, shrinkNews) = if (outcome == Outcome.RUNNING) Society.shrink(newState1a, newStarved) else newState1a to emptyList()
        news += shrinkNews
        val metrics = Metrics(
            co2Tons = climate.co2Tons, co2ReductionPct = climate.reductionPct, intensityG = climate.intensityG,
            autarky = climate.autarky, renewableShare = climate.renewableShare,
            jobs = state.jobsBase + Society.settlementJobs(newState1),
            residents = (state.residents.values.sum() + Society.settlementResidents(newState1)).roundToInt(),
            reliability = reliability, attractiveness = attr,
            taxMio = taxMio, premiumMio = premiumMio, dividendMio = dividendMio,
            satisfaction = satisfaction,
        )
        val (offered, zoneNews) = Zone.offer(newState1.copy(metrics = metrics))
        zoneNews?.let { news += it }
        val newState = Contracts.refresh(if (zoneNews != null) offered.copy(news = (offered.news + zoneNews).takeLast(Society.NEWS_LIMIT)) else offered)
        val byPlant = state.plants.associateBy { it.id }
        val report = MonthReport(
            month = state.month,
            demandKw = demandTotal,
            servedKw = servedTotal,
            importKw = importKw,
            localKw = localKw,
            revenueMio = revenue,
            fuelCostMio = fuel,
            upkeepMio = upkeep,
            stations = reports,
            lineUtilization = lineUtil,
            transformerUtilization = trafoUtil,
            events = events,
            brokenLines = state.lines.filter { it.outageMonthsLeft > 0 }.map { it.id }.toSet(),
            plantProductionKw = state.plants.associate { it.id to (flow.producedKw[it.id] ?: 0) },
            pvKw = pvProducedKw,
            offers = d.offers.map { o -> if (o.plantId == null) o else o.copy(fixedEur = PlantCosts.of(state, byPlant.getValue(o.plantId)).fixedEur) },
            sales = b.sales,
            roofMio = b.roofMio,
            co2CostMio = b.co2CostMio,
            staffMio = staff,
            importCostMio = importCost,
            localFuelMio = localFuel,
            upkeepPlantsMio = upkeepPlants,
            upkeepLinesMio = upkeepLines,
            upkeepStationsMio = upkeepStations,
            policyCostMio = policyCost,
            taxMio = taxMio,
            premiumMio = premiumMio,
            dividendMio = dividendMio,
            debtMio = debtMio,
            gridFeeMio = gridFee,
            feedInFeeMio = feedInFee,
            servicesMio = services,
            clawbackMio = clawback,
            news = news,
            metrics = metrics,
        )
        return MonthResult(newState, report)
    }

    private fun emptyReport(state: GameState) = MonthReport(
        month = state.month, demandKw = 0, servedKw = 0, importKw = 0, localKw = 0,
        revenueMio = 0.0, fuelCostMio = 0.0, upkeepMio = 0.0,
        stations = emptyList(), lineUtilization = emptyMap(), transformerUtilization = emptyMap(), events = emptyList(),
    )
}
