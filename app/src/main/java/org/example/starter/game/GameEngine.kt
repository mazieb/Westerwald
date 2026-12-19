package org.example.starter.game

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

sealed interface GameEvent {
    data class Blackout(val townId: String, val unservedMw: Int) : GameEvent
    data class CongestedLine(val lineId: Int) : GameEvent
    data class PlantFailed(val plantId: Int, val months: Int) : GameEvent
    data class LineFailed(val lineId: Int, val months: Int) : GameEvent
    data class ProjectFinished(val projectId: Int, val order: BuildOrder) : GameEvent
    data class FeeProtest(val townId: String) : GameEvent
    data class PollutionProtest(val townId: String) : GameEvent
    data object MayorWarning : GameEvent
}

data class TownReport(
    val townId: String,
    val demandMw: Int,
    val servedMw: Int,
    val mood: Double,
    val feePenalty: Double,
    val pollutionPenalty: Double,
)

data class MonthReport(
    /** Index des gespielten Monats (0 = Januar des ersten Jahres). */
    val month: Int,
    val demandMw: Int,
    val servedMw: Int,
    val revenueMio: Double,
    val fuelCostMio: Double,
    val upkeepMio: Double,
    val towns: List<TownReport>,
    /** Auslastung 0..1 je Leitung (nur Leitungen in Betrieb). */
    val lineUtilization: Map<Int, Double>,
    val events: List<GameEvent>,
) {
    val netMio: Double get() = revenueMio - fuelCostMio - upkeepMio
    val unservedMw: Int get() = demandMw - servedMw
}

data class MonthResult(val state: GameState, val report: MonthReport)

sealed interface PlaceResult {
    data class Placed(val state: GameState) : PlaceResult
    data class Rejected(val reason: RejectReason) : PlaceResult
}

enum class RejectReason { GAME_OVER, UNKNOWN_TOWN, SAME_TOWN, INVALID_CAPACITY, NOT_ENOUGH_MONEY }

object GameEngine {

    fun start(level: LevelConfig): GameState {
        val maxId = (level.lines.map { it.id } + level.plants.map { it.id }).maxOrNull() ?: 0
        return GameState(
            levelName = level.name,
            month = 0,
            budgetMio = level.startBudgetMio,
            feePerMwh = level.startFeePerMwh.coerceIn(Rules.MIN_FEE, Rules.MAX_FEE),
            towns = level.towns,
            lines = level.lines,
            plants = level.plants,
            projects = emptyList(),
            mood = level.towns.associate { it.id to Rules.START_MOOD },
            mayorTrust = Rules.START_MAYOR_TRUST,
            nextId = maxId + 1,
            termMonths = level.termMonths,
            demandGrowthPerMonth = level.demandGrowthPerMonth,
        )
    }

    fun setFee(state: GameState, feePerMwh: Int): GameState =
        state.copy(feePerMwh = feePerMwh.coerceIn(Rules.MIN_FEE, Rules.MAX_FEE))

    /** Kosten eines Bauauftrags in Mio. Euro oder null, wenn der Auftrag ungültig ist. */
    fun orderCost(state: GameState, order: BuildOrder): Double? = when (order) {
        is BuildOrder.BuildPlant -> order.type.buildCostPerMw * order.capacityMw
        is BuildOrder.BuildLine -> {
            val a = state.town(order.from)
            val b = state.town(order.to)
            if (a == null || b == null) null else Rules.LINE_COST_PER_MW_KM * order.capacityMw * distanceKm(a, b)
        }
    }

    /** Bauzeit in Monaten für den gegebenen Auftrag und die Bauqualität. */
    fun buildMonths(state: GameState, order: BuildOrder, quality: Quality): Int? {
        val base = when (order) {
            is BuildOrder.BuildPlant -> order.type.buildMonths
            is BuildOrder.BuildLine -> {
                val a = state.town(order.from)
                val b = state.town(order.to)
                if (a == null || b == null) return null
                Rules.lineBuildMonths(distanceKm(a, b))
            }
        }
        return if (quality == Quality.SHODDY) {
            max(1, ceil(base * Rules.SHODDY_TIME_FACTOR).toInt())
        } else {
            base
        }
    }

    fun place(state: GameState, order: BuildOrder, quality: Quality): PlaceResult {
        if (state.outcome != Outcome.RUNNING) return PlaceResult.Rejected(RejectReason.GAME_OVER)
        when (order) {
            is BuildOrder.BuildPlant -> {
                if (state.town(order.townId) == null) return PlaceResult.Rejected(RejectReason.UNKNOWN_TOWN)
                if (order.capacityMw !in 1..Rules.MAX_PLANT_MW) return PlaceResult.Rejected(RejectReason.INVALID_CAPACITY)
            }
            is BuildOrder.BuildLine -> {
                if (state.town(order.from) == null || state.town(order.to) == null) {
                    return PlaceResult.Rejected(RejectReason.UNKNOWN_TOWN)
                }
                if (order.from == order.to) return PlaceResult.Rejected(RejectReason.SAME_TOWN)
                if (order.capacityMw !in 1..Rules.MAX_LINE_MW) return PlaceResult.Rejected(RejectReason.INVALID_CAPACITY)
            }
        }
        val cost = orderCost(state, order) ?: return PlaceResult.Rejected(RejectReason.UNKNOWN_TOWN)
        if (cost > state.budgetMio) return PlaceResult.Rejected(RejectReason.NOT_ENOUGH_MONEY)
        val months = buildMonths(state, order, quality) ?: return PlaceResult.Rejected(RejectReason.UNKNOWN_TOWN)
        val project = Project(state.nextId, order, quality, months, cost)
        return PlaceResult.Placed(
            state.copy(
                budgetMio = state.budgetMio - cost,
                projects = state.projects + project,
                nextId = state.nextId + 1,
            ),
        )
    }

    /** Monatliche Ausfallwahrscheinlichkeit eines Bauteils. */
    fun failureRisk(isPlant: Boolean, quality: Quality): Double {
        val base = if (isPlant) Rules.PLANT_FAILURE_RISK else Rules.LINE_FAILURE_RISK
        return if (quality == Quality.SHODDY) base * Rules.SHODDY_RISK_FACTOR else base
    }

    fun endMonth(state: GameState, random: Random = Random.Default): MonthResult {
        if (state.outcome != Outcome.RUNNING) {
            return MonthResult(state, emptyReport(state))
        }
        val monthOfYear = state.monthOfYear
        val season = Rules.seasonFactor(monthOfYear)
        val events = mutableListOf<GameEvent>()

        // 1. Bedarf, Angebot und Netz dieses Monats
        val demand = state.towns.associate {
            it.id to ceil(it.baseDemandMw * (1 + Rules.DEMAND_SEASON_AMPLITUDE * season)).toInt()
        }
        val supplies = state.plants
            .filter { it.outageMonthsLeft == 0 }
            .map { p ->
                val mw = (p.capacityMw * p.type.availability(monthOfYear)).roundToInt()
                PowerFlow.Supply(p.id, p.townId, mw, p.type.marginalCostPerMwh)
            }
            .filter { it.mw > 0 }
        val activeLines = state.lines.filter { it.outageMonthsLeft == 0 }
        val flow = PowerFlow.solve(
            demand,
            supplies,
            activeLines.map { PowerFlow.LineCap(it.id, it.from, it.to, it.capacityMw) },
        )

        // 2. Geld
        val demandTotal = demand.values.sum()
        val servedTotal = flow.servedMw.values.sum()
        val hours = Rules.HOURS_PER_MONTH.toDouble()
        val revenue = servedTotal * hours * state.feePerMwh / 1e6
        val fuel = state.plants.sumOf {
            (flow.producedMw[it.id] ?: 0) * hours * it.type.marginalCostPerMwh
        } / 1e6
        val upkeep = state.plants.sumOf { it.capacityMw * it.type.upkeepPerMwMonth } +
            state.lines.sumOf { it.capacityMw * it.lengthKm * Rules.LINE_UPKEEP_PER_MW_KM }
        val budgetAfter = state.budgetMio + revenue - fuel - upkeep

        // 3. Stimmung
        val pollution = pollutionByTown(state, flow)
        val feePenalty = (((state.feePerMwh - Rules.REFERENCE_FEE).toDouble() / Rules.REFERENCE_FEE)
            .coerceIn(0.0, 1.0)) * Rules.FEE_PENALTY_MAX
        val townReports = state.towns.map { t ->
            val dem = demand.getValue(t.id)
            val served = flow.servedMw.getValue(t.id)
            val servedFraction = if (dem <= 0) 1.0 else served.toDouble() / dem
            val pollutionPenalty = min(Rules.POLLUTION_PENALTY_MAX, pollution.getValue(t.id))
            val blackoutPenalty = min(Rules.BLACKOUT_PENALTY_MAX, (1.0 - servedFraction) * Rules.BLACKOUT_PENALTY_PER_FRACTION)
            val target = (100.0 - blackoutPenalty - feePenalty - pollutionPenalty).coerceIn(0.0, 100.0)
            val old = state.mood.getValue(t.id)
            val mood = old + (target - old) * Rules.MOOD_RATE
            if (dem - served > 0 && servedFraction < 0.98) events += GameEvent.Blackout(t.id, dem - served)
            if (feePenalty >= 20.0 && mood < 50.0) events += GameEvent.FeeProtest(t.id)
            if (pollutionPenalty >= 12.0) events += GameEvent.PollutionProtest(t.id)
            TownReport(t.id, dem, served, mood, feePenalty, pollutionPenalty)
        }
        val newMood = townReports.associate { it.townId to it.mood }

        // 4. Bürgermeister
        val totalPop = state.towns.sumOf { it.population }.toDouble()
        val avgMood = if (totalPop == 0.0) 0.0 else townReports.sumOf { r ->
            r.mood * state.towns.first { it.id == r.townId }.population
        } / totalPop
        val trustTarget = avgMood - if (budgetAfter < 0) Rules.DEBT_TRUST_PENALTY else 0.0
        val trust = (state.mayorTrust + (trustTarget - state.mayorTrust) * Rules.MAYOR_RATE).coerceIn(0.0, 100.0)
        if (trust < 40.0) events += GameEvent.MayorWarning

        // 5. Auslastung und Engpässe
        val utilization = activeLines.associate { l ->
            l.id to if (l.capacityMw == 0) 0.0 else (flow.lineLoadMw[l.id] ?: 0).toDouble() / l.capacityMw
        }
        utilization.filterValues { it >= 0.999 }.keys.forEach { events += GameEvent.CongestedLine(it) }

        // 6. Ausfälle: laufende Reparaturen zählen herunter, intakte Teile können neu ausfallen
        val plants = state.plants.map { p ->
            when {
                p.outageMonthsLeft > 0 -> p.copy(outageMonthsLeft = p.outageMonthsLeft - 1)
                random.nextDouble() < failureRisk(true, p.quality) -> {
                    val months = random.nextInt(1, 4)
                    events += GameEvent.PlantFailed(p.id, months)
                    p.copy(outageMonthsLeft = months)
                }
                else -> p
            }
        }
        val lines = state.lines.map { l ->
            when {
                l.outageMonthsLeft > 0 -> l.copy(outageMonthsLeft = l.outageMonthsLeft - 1)
                random.nextDouble() < failureRisk(false, l.quality) -> {
                    val months = random.nextInt(1, 3)
                    events += GameEvent.LineFailed(l.id, months)
                    l.copy(outageMonthsLeft = months)
                }
                else -> l
            }
        }

        // 7. Baustellen
        var nextId = state.nextId
        val builtPlants = mutableListOf<Plant>()
        val builtLines = mutableListOf<Line>()
        val ongoing = mutableListOf<Project>()
        for (project in state.projects) {
            val left = project.monthsLeft - 1
            if (left > 0) {
                ongoing += project.copy(monthsLeft = left)
                continue
            }
            events += GameEvent.ProjectFinished(project.id, project.order)
            when (val o = project.order) {
                is BuildOrder.BuildPlant ->
                    builtPlants += Plant(nextId++, o.type, o.townId, o.capacityMw, project.quality)
                is BuildOrder.BuildLine -> {
                    val a = state.town(o.from)!!
                    val b = state.town(o.to)!!
                    builtLines += Line(nextId++, o.from, o.to, o.capacityMw, distanceKm(a, b), project.quality)
                }
            }
        }

        // 8. Bedarf wächst, Monat zählt weiter, Spielende prüfen
        val growth = 1.0 + state.demandGrowthPerMonth
        val towns = state.towns.map { it.copy(baseDemandMw = it.baseDemandMw * growth) }
        val newMonth = state.month + 1
        val outcome = when {
            budgetAfter < Rules.BANKRUPTCY_LIMIT_MIO -> Outcome.BANKRUPT
            newMonth >= state.termMonths ->
                if (trust >= Rules.REELECTION_TRUST) Outcome.REELECTED else Outcome.VOTED_OUT
            else -> Outcome.RUNNING
        }

        val newState = state.copy(
            month = newMonth,
            budgetMio = budgetAfter,
            towns = towns,
            lines = lines + builtLines,
            plants = plants + builtPlants,
            projects = ongoing,
            mood = newMood,
            mayorTrust = trust,
            nextId = nextId,
            outcome = outcome,
        )
        val report = MonthReport(
            month = state.month,
            demandMw = demandTotal,
            servedMw = servedTotal,
            revenueMio = revenue,
            fuelCostMio = fuel,
            upkeepMio = upkeep,
            towns = townReports,
            lineUtilization = utilization,
            events = events,
        )
        return MonthResult(newState, report)
    }

    /** Dreck-Wert je Ort: eigene Kraftwerke voll, Kraftwerke in über Leitungen verbundenen Nachbarorten anteilig. */
    private fun pollutionByTown(state: GameState, flow: PowerFlow.Result): Map<String, Double> {
        val own = state.towns.associate { it.id to 0.0 }.toMutableMap()
        for (p in state.plants) {
            val produced = flow.producedMw[p.id] ?: 0
            own[p.townId] = own.getValue(p.townId) + p.type.pollutionPer100Mw * produced / 100.0
        }
        val neighbours = state.towns.associate { it.id to mutableSetOf<String>() }
        for (l in state.lines) {
            neighbours[l.from]?.add(l.to)
            neighbours[l.to]?.add(l.from)
        }
        return state.towns.associate { t ->
            t.id to own.getValue(t.id) +
                Rules.NEIGHBOUR_POLLUTION_WEIGHT * neighbours.getValue(t.id).sumOf { own.getValue(it) }
        }
    }

    private fun emptyReport(state: GameState) = MonthReport(
        month = state.month,
        demandMw = 0,
        servedMw = 0,
        revenueMio = 0.0,
        fuelCostMio = 0.0,
        upkeepMio = 0.0,
        towns = emptyList(),
        lineUtilization = emptyMap(),
        events = emptyList(),
    )
}
