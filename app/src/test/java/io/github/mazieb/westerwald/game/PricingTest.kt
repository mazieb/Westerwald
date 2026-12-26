package io.github.mazieb.westerwald.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PricingTest {
    private val level = TestLevels.goldhausen()
    private val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
    private fun fresh() = GameEngine.start(level)
    private fun GameState.with(vararg p: Pair<PlantType, Int>) =
        copy(plants = plants + p.mapIndexed { i, (t, kw) -> Plant(9000 + i, t, uw.id, kw, uw.x, uw.y) })
    private fun played(s0: GameState, months: Int = 1): Pair<GameState, MonthReport> {
        val random = Random(3)
        var r = GameEngine.endMonth(s0, random)
        repeat(months - 1) { r = GameEngine.endMonth(r.state, random) }
        return r.state to r.report
    }

    @Test
    fun offersAddUpToTheMonth() {
        val (_, r) = played(fresh().with(PlantType.WIND to 3000, PlantType.GAS to 4000, PlantType.BATTERY to 1000), 6)
        assertEquals(r.servedKw, r.offers.sumOf { it.usedKw })
        assertEquals(r.importKw, r.offers.filter { it.type == null }.sumOf { it.usedKw })
        assertEquals(r.pvKw, r.offers.filter { it.type != null && it.plantId == null }.sumOf { it.usedKw })
        assertTrue(r.offers.all { it.usedKw <= it.availableKw })
        assertEquals(r.fuelCostMio, r.offers.sumOf { mwh(it.usedKw.toDouble()) * it.cost.eur } / 1e6, 1e-9)
        assertTrue(r.totalsOnly().offers.isEmpty())
    }

    @Test
    fun lastNeededSourceSetsThePrice() {
        val (_, r) = played(fresh().with(PlantType.WIND to 3000, PlantType.COAL to 5000))
        val m = MeritOrder.of(r)!!
        assertEquals(m.steps.map { it.cost.eur }.sorted(), m.steps.map { it.cost.eur })
        assertEquals(1, m.steps.count { it.setsPrice })
        assertEquals(m.steps.filter { it.usedKw > 0 }.maxOf { it.cost.eur }, m.priceEur)
        assertTrue(m.averageEur <= m.priceEur)
        assertTrue(m.advantageMio > 0)
    }

    /** Preis je MWh minus Gebühr ist genau der Verlust je MWh. */
    @Test
    fun pricePartsExplainTheWholeMonth() {
        val (_, r) = played(GameEngine.setPolicy(fresh(), Trend.PV, 2).with(PlantType.GAS to 4000), 14)
        val m = MeritOrder.of(r)!!
        val energy = mwh(r.servedKw.toDouble())
        assertEquals((r.revenueMio - r.netMio) * 1e6 / energy, m.totalEur, 0.4)
    }

    @Test
    fun oldSavesHaveNoOffers() {
        val (_, r) = played(fresh())
        assertNull(MeritOrder.of(r.totalsOnly()))
    }

    @Test
    fun costPartsMatchTheMarginalCost() {
        val s = fresh()
        for (t in PlantType.entries) assertEquals(Economy.marginalCost(s, t), Economy.marginalParts(s, t).eur)
        assertTrue(Economy.marginalParts(s, PlantType.COAL).co2 > Economy.marginalParts(s, PlantType.GAS).co2)
        assertEquals(0.0, Economy.marginalParts(s, PlantType.WIND).co2, 0.0)
        for (t in PlantType.entries) {
            val st = s.stations.last { Placement.plantRange(t, it.kind) != null }
            val kw = Placement.plantRange(t, st.kind)!!.min
            val cost = GameEngine.orderCost(s, BuildOrder.BuildPlant(t, st.id, kw))!!
            assertTrue("$t", FullCost.perMwh(s, t, kw, cost)!! > Economy.marginalCost(s, t))
        }
    }

    @Test
    fun planSavesMoneyAndCo2() {
        val s = played(fresh().copy(budgetMio = 30.0), 3).first
        val t0 = System.nanoTime()
        val plan = Savings.plan(s)
        println("Sparplan ${(System.nanoTime() - t0) / 1_000_000} ms, zusammen ${plan.savedMio} Mio., ${plan.co2Tons} t, Bau ${plan.buildMio}, Heizung+Verkehr ${plan.heatTrafficTons}, Strom ${plan.powerTons}")
        plan.steps.forEach { println("  $it") }
        assertTrue(plan.steps.isNotEmpty())
        assertTrue(plan.steps.all { it.savedMio > 0 && it.co2Tons >= -0.5 })
        assertTrue(plan.buildMio <= s.budgetMio)
        assertEquals(plan.steps.size, plan.steps.map { Triple(it.type, it.stationId, it.plantId) }.distinct().size)
        val advice = Advisor.advise(s, null, max = 1, plan = plan)
        assertTrue(advice.any { it.savings && "Sparplan" in it.text })
    }

    /** Der Vorteil muss sich im echten Spielzug zeigen: jeder Monat des Jahres, einmal mit und einmal ohne den Plan. */
    @Test
    fun savingsShowUpInTheGame() {
        val s = fresh().copy(budgetMio = 30.0)
        val plan = Savings.plan(s)
        val built = plan.steps.filter { it.plantId == null }
        val gone = plan.steps.mapNotNull { it.plantId }
        val with = s.copy(plants = s.plants.filter { it.id !in gone } + built.mapIndexed { i, p -> Plant(9500 + i, p.type, p.stationId, p.capacityKw, uw.x, uw.y) })
        fun run(x: GameState): Pair<Double, Double> {
            val months = (0 until 12).map { GameEngine.endMonth(x.copy(month = it, importPeaks = emptyList()), Random(1)).report }
            return months.map { it.netMio + it.clawbackMio }.average() to months.map { it.metrics.co2Tons }.average()
        }
        val (a, ca) = run(s)
        val (b, cb) = run(with)
        val rates = plan.steps.sumOf { Savings.rateMio(s, it.type, it.buildMio) }
        assertEquals(plan.savedMio, b - a - rates, 0.25 * plan.savedMio + 0.005)
        assertEquals(plan.co2Tons, ca - cb, 0.1 * plan.co2Tons)
    }

    @Test
    fun poorTownGetsAGoalToSaveFor() {
        val plan = Savings.plan(fresh().copy(budgetMio = 0.1))
        assertEquals(1, plan.steps.size)
        assertTrue(plan.missingMio > 0)
    }

    @Test
    fun idleCoalPlantIsSwitchedOff() {
        val s = fresh().with(PlantType.COAL to 5000).let { it.copy(budgetMio = 8.0, market = it.market.copy(co2 = 160.0)) }
        val off = Savings.plan(s).steps.firstOrNull { it.plantId == 9000 }
        assertNotNull(off)
        assertTrue(off!!.savedMio > 0)
    }

    /** Wer baut, bekommt die Anlage nicht noch einmal vorgeschlagen, als stünde sie nicht da. */
    @Test
    fun runningProjectsCount() {
        val s = fresh().copy(budgetMio = 60.0)
        val first = Savings.plan(s).steps.first { it.plantId == null }
        val placed = (GameEngine.place(s, BuildOrder.BuildPlant(first.type, first.stationId, first.capacityKw)) as PlaceResult.Placed).state
        val again = Savings.plan(placed).steps.firstOrNull { it.type == first.type && it.stationId == first.stationId && it.plantId == null }
        assertTrue(again == null || again.savedMio < first.savedMio)
    }
}
