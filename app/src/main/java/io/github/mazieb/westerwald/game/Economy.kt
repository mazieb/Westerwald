package io.github.mazieb.westerwald.game

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import kotlinx.serialization.Serializable

/** Wie sich die Welt außerhalb des Netzgebiets entwickelt. Änderungsraten gelten pro Spieljahr. */
enum class Scenario(
    val label: String, val text: String,
    val gasRate: Double, val co2Rate: Double, val wageRate: Double, val materialRate: Double,
    /** Wie schnell Solar, Wind und Batterien billiger werden. */
    val learning: Double,
    /** Wie schnell der Strom im Überlandnetz sauberer wird. */
    val greening: Double,
    val gridFeeRate: Double, val interest: Double,
    /** Faktor auf Preisschwankungen und Krisen. */
    val turbulence: Double,
) {
    STEADY("Weiter wie bisher", "Preise steigen langsam, Krisen sind selten.",
        0.01, 5.0, 0.025, 0.010, 0.030, 0.03, 0.04, 0.0, 1.0),
    FAST("Zügige Energiewende", "CO₂ wird schnell teurer, Solar und Batterien billiger. Fachkräfte und Netze werden knapp und teuer.",
        -0.01, 9.0, 0.040, 0.010, 0.050, 0.06, 0.07, 0.0, 1.0),
    CRISIS("Krisenjahre", "Brennstoffe schwanken stark, Zinsen sind hoch, eine Krise folgt der nächsten.",
        0.04, 5.0, 0.025, 0.025, 0.020, 0.025, 0.05, 0.02, 1.9),
    STALLED("Ausgebremst", "Die Politik zögert: CO₂ bleibt billig, aber Technik und Netz werden kaum günstiger.",
        0.02, 1.5, 0.015, 0.020, 0.010, 0.010, 0.05, 0.01, 1.2),
}

/** Zufällige Ereignisse mit Dauer in Monaten. [chance] ist die Wahrscheinlichkeit pro Monat. */
enum class MarketEvent(
    val label: String, val text: String, val months: IntRange, val chance: Double, val icon: NewsIcon, val tone: NewsTone = NewsTone.WARN,
    /** Nur in diesen Monaten (0 = Januar) möglich, leer = immer. */
    val season: List<Int> = emptyList(),
    val fromMonth: Int = 6,
) {
    GAS_CRISIS("Gaskrise", "Gas wird knapp. Eigener Gasstrom und Strom aus dem Überlandnetz werden teurer.", 6..14, 0.012, NewsIcon.FLAME),
    BIOMASS_CRISIS("Biomasse knapp", "Eine schlechte Ernte macht Biogas 60 % teurer.", 6..12, 0.007, NewsIcon.LEAF),
    LABOR_SHORTAGE("Fachkräftemangel", "Elektriker und Tiefbauer fehlen. Bauen dauert 30 % länger, Arbeit kostet 20 % mehr.", 10..20, 0.010, NewsIcon.WRENCH),
    TRAFO_SHORTAGE("Trafos knapp", "Die Hersteller sind ausgebucht. Trafos kosten 50 % mehr und kommen später.", 10..20, 0.009, NewsIcon.BOLT),
    RATE_HIKE("Zinsen steigen", "Neue Kredite kosten 3 Prozentpunkte mehr.", 12..24, 0.007, NewsIcon.CASH),
    CO2_JUMP("CO₂-Preis springt", "Weniger Zertifikate in Europa: CO₂ kostet 40 % mehr.", 8..16, 0.008, NewsIcon.LEAF),
    CHEAP_MODULES("Schwemme bei Solar und Batterien", "Überproduktion drückt die Preise: Solar und Batterien kosten 25 % weniger.", 6..12, 0.010, NewsIcon.SUN, NewsTone.GOOD),
    GRANT_CUT("Zuschuss zu Netzentgelten gekürzt", "Der Bund zahlt weniger dazu. Das Entgelt für deine Spitze steigt um 25 %.", 12..24, 0.008, NewsIcon.CASH),
    GRANT("Bund bezuschusst Netzentgelte", "Das Entgelt für deine Spitze sinkt um 25 %.", 12..24, 0.007, NewsIcon.CASH, NewsTone.GOOD),
    HEATWAVE("Hitzewelle und Dürre", "Flüsse führen wenig Wasser. Wasserkraft halbiert sich, Wärmekraftwerke drosseln.", 1..2, 0.10, NewsIcon.SUN, season = listOf(5, 6, 7)),
    COLD_SNAP("Kältewelle", "Die Heizungen laufen auf Hochtouren: 10 % mehr Last.", 1..1, 0.10, NewsIcon.HEAT, season = listOf(11, 0, 1)),
    STORM("Orkan", "Bäume stürzen in Leitungen. Mehrere Leitungen sind ausgefallen.", 1..1, 0.035, NewsIcon.WIND, NewsTone.BAD, season = listOf(9, 10, 11, 0, 1, 2), fromMonth = 9),
}

/** Preise in einem Monat, für den Verlauf im Kostenmenü. */
@Serializable
data class PricePoint(val month: Int, val importEur: Int, val gasEur: Int, val co2Eur: Int, val wage: Double)

/** Zustand der Märkte. Die Werte ohne Einheit sind Faktoren, 1 = Spielbeginn. */
@Serializable
data class Market(
    val gas: Double = 1.0,
    val coal: Double = 1.0,
    val biomass: Double = 1.0,
    val power: Double = 1.0,
    val wage: Double = 1.0,
    val material: Double = 1.0,
    val learning: Double = 1.0,
    /** CO₂-Gehalt des Fernstroms gegenüber heute. */
    val greyness: Double = 1.0,
    val co2: Double = 60.0,
    /** Langfristige Trends, um die die Preise schwanken. */
    val gasTrend: Double = 1.0,
    val materialTrend: Double = 1.0,
    val co2Trend: Double = 60.0,
    /** Entgelt an das vorgelagerte Netz, Euro pro kW Jahreshöchstleistung und Jahr. */
    val gridFee: Double = 45.0,
    /** Gebühr, die Bewohner als fair empfinden, Euro pro MWh. Folgt träge den Kosten. */
    val fairFee: Double = 120.0,
    /** Netzentgeltreform in Kraft: Einspeiser und Speicher zahlen mit, die Spitze wird teurer. */
    val reformed: Boolean = false,
    val events: Map<MarketEvent, Int> = emptyMap(),
    val history: List<PricePoint> = emptyList(),
) {
    fun on(e: MarketEvent) = (events[e] ?: 0) > 0
}

/** Laufendes Geschäftsjahr für die Regulierungsbehörde. */
@Serializable
data class RegulatoryYear(
    val revenueMio: Double = 0.0, val netMio: Double = 0.0, val spentAtStartMio: Double = 0.0,
    /** Geglätteter Monatsumsatz als Maß für die Größe des Betriebs. */
    val usualRevenueMio: Double = 0.0,
)

object Economy {
    const val HISTORY = 48
    /** Einspeisevergütung für Dach-PV der Haushalte, Euro pro MWh. Sie wird über die Strompreise umgelegt. */
    const val ROOF_EUR = 60.0
    const val REFORM_FROM_MONTH = 24
    const val REFORM_CHANCE = 0.05
    /** Einspeiseentgelt nach der Reform: rund 5 Euro pro kW und Jahr. */
    const val FEED_IN_FEE_MIO_PER_MW_MONTH = 0.005 / 12

    // ---- Preise ----------------------------------------------------------------------------

    private fun co2Price(m: Market) = m.co2 * if (m.on(MarketEvent.CO2_JUMP)) 1.4 else 1.0
    private fun gasIndex(m: Market) = m.gas * if (m.on(MarketEvent.GAS_CRISIS)) 2.0 else 1.0

    fun co2Eur(state: GameState): Int = co2Price(state.market).toInt()

    /** Preis für Strom aus dem Überlandnetz, Euro pro MWh. Bei Dunkelflaute steigt er. */
    fun importPrice(state: GameState): Int = importParts(state).eur

    fun importParts(state: GameState): CostParts {
        val m = state.market
        return CostParts(fuel = 13.0 * gasIndex(m) * m.greyness, co2 = 0.36 * m.greyness * co2Price(m), other = 35.0 * m.power) *
            if (state.renewFactor < 1.0) 1.5 else 1.0
    }

    /** Grenzkosten: was eine zusätzliche MWh kostet. Brennstoff, CO₂ und Verschleiß. */
    fun marginalCost(state: GameState, type: PlantType): Int = marginalParts(state, type).eur

    /** Wie oben für eine bestimmte Anlage: Ein Anbieter bekommt seinen festen Preis. */
    fun marginalParts(state: GameState, p: Plant): CostParts = p.priceEur?.let { CostParts(other = it.toDouble()) } ?: marginalParts(state, p.type)

    fun marginalCost(state: GameState, p: Plant): Int = marginalParts(state, p).eur

    fun marginalParts(state: GameState, type: PlantType): CostParts {
        val m = state.market
        val ccs = if (state.has(Tech.CARBON_CAPTURE)) 0.4 else 1.0
        val ccsCost = if (state.has(Tech.CARBON_CAPTURE)) 10.0 else 0.0
        return when (type) {
            PlantType.GAS -> {
                val h2 = state.has(Tech.H2_NET)
                val gas = if (h2) (gasIndex(m) + m.gas) / 2 else gasIndex(m)
                CostParts(34.0 * gas, (if (h2) 0.11 else 0.36) * ccs * co2Price(m), ccsCost)
            }
            PlantType.COAL -> CostParts(14.0 * m.coal, 0.85 * ccs * co2Price(m), ccsCost)
            PlantType.BIOGAS -> CostParts(fuel = 55.0 * m.biomass * if (m.on(MarketEvent.BIOMASS_CRISIS)) 1.6 else 1.0)
            else -> CostParts(other = type.marginalCostPerMwh.toDouble())
        }
    }

    private fun laborFactor(m: Market) = m.wage * if (m.on(MarketEvent.LABOR_SHORTAGE)) 1.2 else 1.0

    fun upkeepFactor(state: GameState): Double = 0.6 * state.market.wage + 0.4 * state.market.material

    /** Kostenfaktor für Kraftwerke und Speicher. */
    fun plantCostFactor(state: GameState, type: PlantType): Double {
        val m = state.market
        val learn = when (type) {
            PlantType.SOLAR, PlantType.BATTERY -> m.learning
            PlantType.WIND, PlantType.OFFSHORE, PlantType.SEASONAL, PlantType.FLOW, PlantType.LIQUID_AIR -> (1.0 + m.learning) / 2
            else -> 1.0
        }
        val glut = if ((type == PlantType.SOLAR || type == PlantType.BATTERY) && m.on(MarketEvent.CHEAP_MODULES)) 0.75 else 1.0
        return (0.35 * laborFactor(m) + 0.65 * m.material * learn * glut) * robotics(state)
    }

    fun gridCostFactor(state: GameState): Double =
        (0.6 * laborFactor(state.market) + 0.4 * state.market.material) * robotics(state)

    fun trafoCostFactor(state: GameState): Double =
        (0.4 * laborFactor(state.market) + 0.6 * state.market.material * if (state.market.on(MarketEvent.TRAFO_SHORTAGE)) 1.8 else 1.0) * robotics(state)

    private fun robotics(state: GameState) = if (state.has(Tech.ROBOTICS)) 0.9 else 1.0

    fun buildTimeFactor(state: GameState, trafo: Boolean): Double =
        (if (state.has(Tech.ROBOTICS)) 0.8 else 1.0) *
            (if (state.market.on(MarketEvent.LABOR_SHORTAGE)) 1.3 else 1.0) *
            (if (trafo && state.market.on(MarketEvent.TRAFO_SHORTAGE)) 1.5 else 1.0)

    fun loanRate(state: GameState, citizens: Boolean): Double =
        (if (citizens) GameEngine.CITIZENS_RATE else GameEngine.LOAN_RATE + state.scenario.interest) +
            if (state.market.on(MarketEvent.RATE_HIKE)) (if (citizens) 0.01 else 0.03) else 0.0

    /** So weit darf das Konto ins Minus, bevor die Gemeinde pleite ist. Wächst mit dem Betrieb. */
    fun bankruptcyLimitMio(state: GameState): Double = min(Rules.BANKRUPTCY_LIMIT_MIO, -3.0 * state.regYear.usualRevenueMio)

    /** Kredit der Sparkasse für alles, was gerade nötig ist: ein halber Jahresumsatz, auf ganze Mio. gerundet. */
    fun bankLoanMio(state: GameState): Double =
        max(2.0, Math.rint(state.regYear.usualRevenueMio * 6))

    /** Die Bank leiht höchstens so viel, dass alle Schulden unter einem Jahresumsatz bleiben. */
    fun bankLoanAllowed(state: GameState): Boolean = state.outcome == Outcome.RUNNING &&
        state.debts.sumOf { it.remainingMio } + bankLoanMio(state) <= max(5.0, state.regYear.usualRevenueMio * 12)

    fun takeBankLoan(state: GameState): GameState {
        if (!bankLoanAllowed(state)) return state
        val amount = bankLoanMio(state)
        val rate = loanRate(state, false)
        val debt = Debt(state.nextId, "Bankkredit", amount, GameEngine.annuity(amount, rate, GameEngine.LOAN_MONTHS), GameEngine.LOAN_MONTHS, false, rate)
        return state.copy(
            budgetMio = state.budgetMio + amount, debts = state.debts + debt, nextId = state.nextId + 1,
        )
    }

    // ---- Regulierung -----------------------------------------------------------------------

    /** Leistungspreis des vorgelagerten Netzes, Euro pro kW und Jahr. */
    fun gridFeeEur(state: GameState): Double {
        val m = state.market
        return m.gridFee * (if (m.reformed) 1.2 else 1.0) *
            (if (m.on(MarketEvent.GRANT_CUT)) 1.25 else 1.0) * (if (m.on(MarketEvent.GRANT)) 0.75 else 1.0) *
            (if (state.has(Tech.DYNAMIC_TARIFF)) 0.9 else 1.0)
    }

    /** Monatliches Entgelt: gezahlt wird für die höchste Spitze der letzten 12 Monate. */
    fun gridFeeMio(state: GameState, importKw: Int): Double =
        max(importKw, state.importPeaks.maxOrNull() ?: 0) * gridFeeEur(state) / 12 / 1e6

    fun feedInFeeMio(state: GameState): Double =
        if (state.market.reformed) state.plants.filter { it.deal != Deal.SUPPLIER }.sumOf { it.capacityKw } / 1000.0 * FEED_IN_FEE_MIO_PER_MW_MONTH else 0.0

    /** So viel darf auf dem Konto liegen, bevor die Behörde Überschüsse einzieht. */
    fun allowedReserveMio(yearRevenue: Double) = max(15.0, 0.6 * yearRevenue)

    /** Die Behörde verlangt, dass Netzbetreiber jedes Jahr etwas sparsamer werden. */
    private fun efficiency(month: Int) = max(0.94, 1.0 - 0.0015 * month / 12.0)

    /** Einmal im Jahr: zu viel verdientes und nicht investiertes Geld geht an die Kunden zurück. */
    fun clawbackMio(year: RegulatoryYear, budgetMio: Double, spentTotalMio: Double): Double {
        val excess = year.netMio - (spentTotalMio - year.spentAtStartMio)
        return max(0.0, min(0.7 * excess, budgetMio - allowedReserveMio(year.revenueMio)))
    }

    /** Batterien verdienen mit Momentanreserve und Regelleistung. */
    fun servicesMio(state: GameState): Double =
        if (!state.has(Tech.GRID_FORMING)) 0.0
        else state.plants.filter { (it.type == PlantType.BATTERY || it.type == PlantType.FLOW) && it.outageMonthsLeft == 0 }.sumOf { it.capacityKw } / 1000.0 * 0.002

    /** Ereignisse, die auch im nächsten Monat noch wirken, mit den verbleibenden Monaten. */
    fun lasting(state: GameState): Map<MarketEvent, Int> = state.market.events.mapValues { it.value - 1 }.filterValues { it > 0 }

    // ---- Zeitschritt -----------------------------------------------------------------------

    /** Schwankung um einen Trend: zieht zurück zum Ziel, mit symmetrischem Zufall. */
    private fun drift(x: Double, target: Double, noise: Double, random: Random): Double =
        (x + 0.12 * (target - x) + noise * (random.nextDouble() - random.nextDouble())).coerceIn(0.4, 3.5)

    fun step(state: GameState, random: Random): Pair<Market, List<NewsItem>> {
        val sc = state.scenario
        val m = state.market
        val news = mutableListOf<NewsItem>()
        val events = m.events.mapValues { it.value - 1 }.filterValues { it > 0 }.toMutableMap()
        for (e in MarketEvent.entries) {
            if (state.month < e.fromMonth || (e.season.isNotEmpty() && state.monthOfYear !in e.season)) continue
            if (random.nextDouble() >= e.chance * sc.turbulence || (m.events[e] ?: 0) > 0) continue
            // Zuschuss und Kürzung schließen sich aus.
            if ((e == MarketEvent.GRANT && MarketEvent.GRANT_CUT in events) || (e == MarketEvent.GRANT_CUT && MarketEvent.GRANT in events)) continue
            val dur = e.months.first + random.nextInt(e.months.last - e.months.first + 1)
            events[e] = dur
            news += NewsItem(state.month, e.icon, e.tone, e.label, e.text + if (dur > 2) " Das dauert etwa $dur Monate." else "")
        }
        val reform = !m.reformed && state.month >= REFORM_FROM_MONTH && random.nextDouble() < REFORM_CHANCE
        if (reform) news += NewsItem(state.month, NewsIcon.CASH, NewsTone.WARN, "Netzentgelte werden reformiert",
            "Die Bundesnetzagentur verteilt die Netzkosten neu: Auch Kraftwerke und Speicher zahlen jetzt, und deine Lastspitze kostet 20 % mehr. Speicher und Lastverschiebung lohnen sich stärker.")
        val t = sc.turbulence
        val gasTrend = (m.gasTrend + sc.gasRate / 12).coerceIn(0.7, 1.8)
        val materialTrend = min(1.5, m.materialTrend + sc.materialRate / 12)
        val co2Trend = min(205.0, m.co2Trend + sc.co2Rate / 12)
        val next0 = m.copy(
            gasTrend = gasTrend, materialTrend = materialTrend, co2Trend = co2Trend,
            gas = drift(m.gas, gasTrend, 0.10 * t, random),
            coal = drift(m.coal, 0.5 + 0.5 * gasTrend, 0.06 * t, random),
            biomass = drift(m.biomass, 0.7 + 0.3 * materialTrend, 0.05 * t, random),
            power = drift(m.power, 1.0, 0.07 * t, random),
            wage = min(1.9, m.wage + sc.wageRate / 12),
            material = drift(m.material, materialTrend, 0.03 * t, random),
            learning = max(0.5, m.learning * (1 - sc.learning / 12)),
            greyness = max(0.25, m.greyness * (1 - sc.greening / 12)),
            co2 = co2Trend * drift(m.co2 / m.co2Trend, 1.0, 0.05 * t, random),
            gridFee = min(90.0, m.gridFee + 45.0 * sc.gridFeeRate / 12),
            reformed = m.reformed || reform,
            events = events,
        )
        val now = state.copy(market = next0)
        val costIndex = 0.35 * next0.wage + 0.45 * importPrice(now) / 70.0 + 0.20 * gridFeeEur(now) / 45.0
        val fair = next0.fairFee + 0.08 * (120.0 * (0.35 + 0.65 * costIndex) * efficiency(state.month) - next0.fairFee)
        val point = PricePoint(state.month, importPrice(now), marginalCost(now, PlantType.GAS), co2Eur(now), next0.wage)
        return next0.copy(fairFee = fair, history = (m.history + point).takeLast(HISTORY)) to news
    }
}
