package io.github.mazieb.westerwald.game

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** Woraus sich die Kosten einer zusätzlichen Megawattstunde zusammensetzen, in Euro. */
@Serializable
data class CostParts(
    val fuel: Double = 0.0,
    val co2: Double = 0.0,
    /** Betrieb und Verschleiß, beim Fernstrom Erzeugung und Handel. */
    val other: Double = 0.0,
) {
    val eur: Int get() = (fuel + co2 + other).toInt()

    operator fun times(f: Double) = CostParts(fuel * f, co2 * f, other * f)
}

/** Angebot einer Quelle in einem Monat. [type] ist null beim Überlandnetz, [plantId] auch bei der Dach-PV. */
@Serializable
data class MarketOffer(
    val type: PlantType?,
    val plantId: Int?,
    /** Was die Quelle in diesem Monat hätte liefern können, bei Wind und Sonne je nach Wetter. */
    val availableKw: Int,
    val usedKw: Int,
    val cost: CostParts,
    /** Abschreibung, Zinsen und Wartung dieser Anlage je gelieferter MWh. */
    val fixedEur: Double = 0.0,
) {
    val freeKw: Int get() = max(0, availableKw - usedKw)
}

/** Eine Stufe der Merit-Order: alle Anlagen eines Typs mit denselben Grenzkosten. */
data class MeritStep(
    val label: String, val source: Source, val availableKw: Int, val usedKw: Int, val cost: CostParts,
    /** Die teuerste Quelle, die noch gebraucht wird. */
    val setsPrice: Boolean,
    /** Billiger als der Preis und trotzdem nicht voll genutzt: Leitungen oder Trafos sind im Weg. */
    val blocked: Boolean,
    /** Betrieb plus Abschreibung, Zinsen und Wartung, in Euro je MWh. */
    val fullEur: Double,
)

/** Kosten je gelieferter Megawattstunde. Negative Werte senken den Preis. */
data class PricePart(val label: String, val eurPerMwh: Double)

/** Zerlegt einen Monat: Welche Quelle setzt den Preis, und was kostet eine Megawattstunde am Ende? */
class MeritOrder private constructor(val steps: List<MeritStep>, val demandKw: Int, report: MonthReport) {
    /** Preis der letzten Megawattstunde, in Euro. */
    val priceEur: Int = steps.firstOrNull { it.setsPrice }?.cost?.eur ?: 0
    private val used = steps.sumOf { it.usedKw }

    /** Was die gelieferten Megawattstunden im Schnitt kosten. Darunter liegt der Preis nie. */
    val averageEur: Double = if (used == 0) 0.0 else steps.sumOf { it.usedKw.toDouble() * it.cost.eur } / used

    /** So viel billiger ist der Monat, weil nicht jede Quelle so teuer ist wie die letzte. */
    val advantageMio: Double = mwh(used.toDouble()) * max(0.0, priceEur - averageEur) / 1e6
    val co2CostMio: Double = report.co2CostMio
    val parts: List<PricePart> = parts(report)
    val totalEur: Double = parts.sumOf { it.eurPerMwh }

    companion object {
        fun of(report: MonthReport): MeritOrder? {
            if (report.offers.isEmpty()) return null
            // Jede Anlage steht für sich, denn jede hat andere Kosten.
            fun roof(o: MarketOffer) = o.type != null && o.plantId == null
            val twice = report.offers.filter { it.plantId != null }.groupingBy { it.type }.eachCount()
            val groups = report.offers.groupBy { Triple(it.type, roof(it), it.plantId) }
            // Dach-PV wird immer abgenommen und setzt deshalb keinen Preis.
            val price = report.offers.filter { it.usedKw > 0 && !roof(it) }.maxOfOrNull { it.cost.eur } ?: 0
            var marked = false
            val steps = groups.map { (key, list) ->
                val (type, roof, plant) = key
                val eur = list.first().cost.eur
                val u = list.sumOf { it.usedKw }
                val a = list.sumOf { it.availableKw }
                val sets = !marked && u > 0 && eur == price && !roof
                if (sets) marked = true
                MeritStep(
                    if (roof) "Dach-PV der Haushalte" else type?.let { it.label + if ((twice[it] ?: 0) > 1) " Nr. ${report.offers.filter { o -> o.type == it && o.plantId != null }.indexOfFirst { o -> o.plantId == plant } + 1}" else "" } ?: Source.GRID.label,
                    type?.let { Generation.sourceOf(it) } ?: Source.GRID, a, u, list.first().cost, sets,
                    blocked = eur < price && a - u > max(5, a / 100), fullEur = eur + list.first().fixedEur,
                )
            }.sortedWith(compareBy({ it.cost.eur }, { it.source.ordinal }))
            return MeritOrder(steps, report.demandKw, report)
        }

        private fun parts(r: MonthReport): List<PricePart> {
            val energy = mwh(r.servedKw.toDouble())
            if (energy <= 0) return emptyList()
            fun part(label: String, mio: Double) = PricePart(label, mio * 1e6 / energy)
            return listOf(
                part("Strom ohne CO₂", r.fuelCostMio - r.co2CostMio - r.roofMio),
                part("Vergütung für Dach-PV", r.roofMio),
                part("CO₂-Preis", r.co2CostMio),
                part("Netzentgelt für die Lastspitze", r.gridFeeMio + r.feedInFeeMio),
                part("Unterhalt von Netz und Anlagen", r.upkeepMio),
                part("Personal", r.staffMio),
                part("Förderprogramme", r.policyCostMio),
                part("Kreditraten, Dividende, Rückzahlung", r.debtMio + r.dividendMio + r.clawbackMio),
                part("Klimaprämie, Steuern, Systemdienste", -(r.premiumMio + r.taxMio + r.servicesMio)),
            ).filter { kotlin.math.abs(it.eurPerMwh) >= 0.05 }
        }
    }
}

internal fun mwh(kw: Double) = kw / 1000.0 * Rules.HOURS_PER_MONTH * Rules.LOAD_FACTOR

/** Kosten einer einzelnen Anlage: Was sie gekostet hat, wird auf ihre Lebensdauer und ihren Strom verteilt. */
data class PlantCosts(
    /** Abschreibung und Zinsen für den Bau, Mio. Euro pro Monat. */
    val capitalMio: Double,
    val upkeepMio: Double,
    val running: CostParts,
    /** Erzeugung im Monatsmittel. Neue Anlagen: erwarteter Ertrag am Standort. */
    val mwhPerMonth: Double,
    /** Noch kein ganzes Bild aus dem Betrieb, deshalb geschätzt. */
    val expected: Boolean,
) {
    private fun per(mio: Double) = if (mwhPerMonth <= 0) 0.0 else mio * 1e6 / mwhPerMonth
    val capitalEur: Double get() = per(capitalMio)
    val upkeepEur: Double get() = per(upkeepMio)
    val fixedEur: Double get() = capitalEur + upkeepEur
    val fullEur: Double get() = running.eur + fixedEur

    companion object {
        /** Baukosten der Anlage, bei Altanlagen geschätzt mit den Grundpreisen. */
        fun paidMio(state: GameState, p: Plant): Double = p.paidMio
            ?: (p.capacityKw / 1000.0 * (p.type.buildCostPerMw + p.type.landCostPerMw + if (Ground.isFar(state, p.stationId)) GameEngine.FAR_CONNECTION_PER_MW else 0.0))

        /** Gleitendes Jahresmittel der Leistung. In den ersten Monaten zählt der erwartete Ertrag mit. */
        internal fun nextMean(p: Plant, kw: Int): Double = p.meanKw?.let { it + (kw - it) / 12 } ?: kw.toDouble()

        fun of(state: GameState, p: Plant): PlantCosts {
            val expected = p.ageMonths < 12 && p.paidMio != null || p.meanKw == null
            val kw = if (expected) p.capacityKw * FullCost.yearlyYield(state, p.type, Ground.siteYield(state, p)) else p.meanKw!!
            return PlantCosts(
                Savings.rateMio(state, p.type, paidMio(state, p)), Deals.upkeepMio(p) * Economy.upkeepFactor(state),
                Economy.marginalParts(state, p), mwh(max(1.0, kw)), expected,
            )
        }
    }
}

/** Was eine Megawattstunde einschließlich Bau und Unterhalt kostet, über die ganze Lebensdauer mit heutigen Preisen. */
object FullCost {
    /** Nutzbarer Anteil der Nennleistung im Jahresmittel. */
    fun yearlyYield(state: GameState, type: PlantType, siteYield: Double): Double =
        (0 until 12).map { (type.availability(it) * GameEngine.techYield(state, type) * siteYield).coerceAtMost(0.95) }.average()

    fun perMwh(state: GameState, type: PlantType, capacityKw: Int, buildMio: Double, siteYield: Double = 1.0): Double? {
        val energy = mwh(capacityKw * yearlyYield(state, type, siteYield))
        if (energy <= 0) return null
        val fixed = Savings.rateMio(state, type, buildMio) + capacityKw / 1000.0 * type.upkeepPerMwMonth * Economy.upkeepFactor(state)
        return fixed * 1e6 / energy + Economy.marginalParts(state, type).eur
    }
}

/** Eine Maßnahme, die Kosten und CO₂ senkt. Ohne [plantId] ist es ein Neubau, sonst das Abschalten dieser Anlage. */
data class SavingStep(
    val type: PlantType, val capacityKw: Int, val stationId: String, val plantId: Int?,
    val buildMio: Double,
    /** Vorteil pro Monat im Jahresmittel. Baukosten sind als Rate über die Lebensdauer schon abgezogen. */
    val savedMio: Double,
    val co2Tons: Double,
    /** Der Teil des Vorteils vor Abzug der Baukosten, der aus dem CO₂-Preis kommt. */
    val co2Mio: Double,
    /** Beste Gegend für ein Kraftwerk in der Ferne. */
    val region: Region? = null,
)

/** Alle Maßnahmen zusammen. Jede ist so gerechnet, als wären die davor schon umgesetzt, die Summe stimmt also. */
data class SavingsPlan(val steps: List<SavingStep>, /** Fehlt für die erste Maßnahme noch Geld, steht hier wie viel. */ val missingMio: Double, val heatTrafficTons: Double, val powerTons: Double) {
    val savedMio: Double get() = steps.sumOf { it.savedMio }
    val co2Tons: Double get() = steps.sumOf { it.co2Tons }
    val co2Mio: Double get() = steps.sumOf { it.co2Mio }
    val buildMio: Double get() = steps.sumOf { it.buildMio }
}

/**
 * Sucht Maßnahmen, die Geld und CO₂ sparen. Rechnet das Netz wie im Spielzug für vier Monate des Jahres durch,
 * einmal mit und einmal ohne die Maßnahme. Preise bleiben auf heutigem Stand, Krisen und Defekte zählen nicht.
 */
object Savings {
    private const val STEPS = 4
    private const val RESERVE_MIO = 0.5
    /** Kleinere Vorteile lohnen die Mühe nicht. */
    private const val MIN_MIO = 0.002
    private val SEASONS = listOf(0, 3, 6, 9)

    private class Year(val mio: Double, val co2Mio: Double, val tons: Double, val served: List<Int>)

    /** Baukosten als gleichbleibende Rate über die Lebensdauer. */
    fun rateMio(state: GameState, type: PlantType, buildMio: Double): Double =
        GameEngine.annuity(buildMio, Economy.loanRate(state, false), type.lifetimeMonths)

    private fun calm(state: GameState): GameState {
        val running = state.projects.map { it.order }
        val gone = running.mapNotNull { (it as? BuildOrder.Decommission)?.plantId }.toSet()
        val replaced = running.filterIsInstance<BuildOrder.Repower>().associateBy { it.plantId }
        val coming = running.filterIsInstance<BuildOrder.BuildPlant>().mapIndexed { i, o -> plant(state, 2_000_000 + i, o.type, o.stationId, o.capacityKw, o.region).copy(deal = o.deal, priceEur = o.priceEur) }
        return state.copy(
            plants = state.plants.filter { it.id !in gone }.map { p ->
                val new = replaced[p.id]
                p.copy(outageMonthsLeft = 0, type = new?.type ?: p.type, capacityKw = new?.capacityKw ?: p.capacityKw, ageMonths = if (new != null) 0 else p.ageMonths)
            } + coming,
            lines = state.lines.map { it.copy(outageMonthsLeft = 0) },
            stations = state.stations.map { it.copy(outageMonthsLeft = 0) },
            market = state.market.copy(events = emptyMap()),
        )
    }

    private fun plant(state: GameState, id: Int, type: PlantType, stationId: String, kw: Int, region: Region? = null): Plant {
        val st = state.station(stationId)
        return Plant(id, type, stationId, kw, st?.x ?: 0.0, st?.y ?: 0.0, region = region)
    }

    private fun year(s: GameState): Year {
        val runs = SEASONS.map { moy ->
            val m = s.copy(month = s.month - s.monthOfYear + moy, renewFactor = 1.0)
            val d = GameEngine.dispatch(m)
            d to GameEngine.books(m, d)
        }
        val fee = runs.maxOf { it.first.importKw + it.first.farKw } * Economy.gridFeeEur(s) / 12 / 1e6
        fun mean(f: (Books) -> Double) = runs.map { f(it.second) }.average()
        return Year(
            mean { it.revenueMio - it.roofMio - it.importCostMio - it.localFuelMio - it.upkeepPlantsMio - it.feedInFeeMio + it.servicesMio + it.premiumMio } - fee,
            mean { it.co2CostMio - it.premiumMio }, mean { it.climate.co2Tons },
            runs.map { it.first.servedKw },
        )
    }

    /** Auch bei Dunkelflaute im Januar darf ohne die Anlage nichts fehlen. */
    private fun lull(s: GameState) = GameEngine.dispatch(s.copy(month = s.month - s.monthOfYear, renewFactor = 0.25)).servedKw

    fun plan(state: GameState): SavingsPlan {
        var s = calm(state)
        var now = year(s)
        val heat = Society.heatTrafficTons(s)
        val power = now.tons - heat
        val demand = GameEngine.dispatch(s.copy(month = s.month - s.monthOfYear)).demandKw
        val steps = mutableListOf<SavingStep>()
        var money = max(0.0, state.budgetMio - RESERVE_MIO)
        var missing = 0.0

        fun worth(list: List<Pair<SavingStep, GameState>>) = list.filter { it.first.savedMio >= MIN_MIO && it.first.co2Tons >= -0.5 }

        fun builds(limit: Double): List<Pair<SavingStep, GameState>> {
            val out = mutableListOf<Pair<SavingStep, GameState>>()
            // Laufende Baustellen stecken in s schon als fertige Anlagen.
            val ground = s.copy(projects = emptyList())
            for (st in s.stations.filter { it.kind != StationKind.SECONDARY }) for (type in PlantType.entries) {
                val region = if (st.kind == StationKind.INFEED) Region.bestFor(type).firstOrNull { Ground.range(ground, type, st.id, region = it) != null } ?: continue else null
                val range = Ground.range(ground, type, st.id, region = region) ?: continue
                if (type.isStorage || !GameEngine.unlocked(state, type) || steps.any { it.type == type && it.stationId == st.id && it.plantId == null }) continue
                // Fern lohnt der Blick nur auf das, was es hier nicht oder nur schlechter gibt.
                if (st.kind == StationKind.INFEED && type != PlantType.OFFSHORE && Ground.range(ground, type, s.stations.first { it.kind == StationKind.SUBSTATION }.id) != null) continue
                val sizes = listOf(0.0, 0.1, 0.25, 0.5).map { (((demand * it - range.min) / range.step).roundToInt() * range.step + range.min).coerceIn(range.min, range.max) }.distinct()
                for (kw in sizes) {
                    val cost = GameEngine.orderCost(state, BuildOrder.BuildPlant(type, st.id, kw, region = region)) ?: continue
                    if (cost > limit) continue
                    val next = s.copy(plants = s.plants + plant(s, 3_000_000 + steps.size, type, st.id, kw, region))
                    val y = year(next)
                    out += SavingStep(type, kw, st.id, null, cost, y.mio - now.mio - rateMio(state, type, cost), now.tons - y.tons, now.co2Mio - y.co2Mio, region) to next
                }
            }
            return worth(out)
        }

        fun shutdowns(limit: Double): List<Pair<SavingStep, GameState>> {
            val out = mutableListOf<Pair<SavingStep, GameState>>()
            val before = lull(s)
            for (p in s.plants) {
                if (p.type != PlantType.COAL && p.type != PlantType.GAS || p.id >= 2_000_000 || GameEngine.plantBusy(state, p.id)) continue
                val cost = GameEngine.orderCost(state, BuildOrder.Decommission(p.id)) ?: continue
                if (cost > limit) continue
                val next = s.copy(plants = s.plants.filter { it.id != p.id })
                val y = year(next)
                if (y.served.indices.any { y.served[it] < now.served[it] } || lull(next) < before) continue
                out += SavingStep(p.type, p.capacityKw, p.stationId, p.id, cost, y.mio - now.mio - GameEngine.annuity(cost, Economy.loanRate(state, false), 120), now.tons - y.tons, now.co2Mio - y.co2Mio) to next
            }
            return worth(out)
        }

        while (steps.size < STEPS) {
            // Erst aufräumen: Abschalten kostet wenig und lohnt sich sofort.
            var best = shutdowns(money).maxByOrNull { it.first.savedMio } ?: builds(money).maxByOrNull { it.first.savedMio }
            if (best == null && steps.isEmpty()) {
                // Nichts Bezahlbares: das günstigste lohnende Ziel zum Ansparen zeigen.
                best = builds(Double.MAX_VALUE).minByOrNull { it.first.buildMio }
                best?.let { missing = max(0.0, it.first.buildMio - money) }
            }
            if (best == null) break
            steps += best.first
            s = best.second
            now = year(s)
            money -= best.first.buildMio
            if (missing > 0) break
        }
        return SavingsPlan(steps, missing, heat, power)
    }
}
