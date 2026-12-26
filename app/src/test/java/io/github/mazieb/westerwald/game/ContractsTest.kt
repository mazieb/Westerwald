package io.github.mazieb.westerwald.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ContractsTest {
    private val fresh = GameEngine.start(TestLevels.goldhausen())
    private val uw = fresh.stations.first { it.kind == StationKind.SUBSTATION }
    private fun month(s: GameState) = GameEngine.endMonth(s, Random(5)).report

    @Test
    fun usualContractsBringTheSameMoneyAsTheAverage() {
        val r = month(fresh)
        assertEquals(mwh(r.servedKw.toDouble()) * fresh.feePerMwh / 1e6, r.revenueMio, 0.002 * r.revenueMio)
        assertEquals(CustomerGroup.entries.toSet(), r.sales.keys)
        val b = Contracts.bills(fresh).associateBy { it.group }
        // Industrie zahlt am wenigsten je MWh, Haushalte am meisten.
        assertTrue(b.getValue(CustomerGroup.PRIVATE).eurPerMwh > b.getValue(CustomerGroup.COMMERCE).eurPerMwh)
        assertTrue(b.getValue(CustomerGroup.COMMERCE).eurPerMwh > b.getValue(CustomerGroup.INDUSTRY).eurPerMwh)
        println("Verträge: " + b.values.joinToString { "${it.group} Grund %.2f € Arbeit %.2f ct, Kunden %.0f, Rechnung %.0f €, fair %.0f, ist %.0f".format(it.contract.baseEur, it.energyCt, it.customers, it.billEur, it.fairEur, it.eurPerMwh) })
    }

    @Test
    fun loadsOfTheGroupsAddUp() {
        val total = Contracts.loads(fresh).values.sum()
        val d = GameEngine.dispatch(fresh)
        assertEquals(d.demandKw.toDouble(), total, 20.0)
    }

    @Test
    fun oneGroupCanPayMoreAndOnlyThatGroupComplains() {
        val old = Contracts.bills(fresh).first { it.group == CustomerGroup.INDUSTRY }.contract
        val s = GameEngine.setContract(fresh, CustomerGroup.INDUSTRY, old.copy(energyCt = old.energyCt * 2))
        assertTrue(s.feePerMwh > fresh.feePerMwh)
        val bills = Contracts.bills(s)
        assertTrue(Contracts.excess(bills.first { it.group == CustomerGroup.INDUSTRY }) > 0.3)
        assertEquals(0.0, Contracts.excess(bills.first { it.group == CustomerGroup.PRIVATE }), 1e-9)
        assertTrue(month(s).revenueMio > month(fresh).revenueMio)
        val a = Society.attractiveness(fresh, 1.0, Climate(0.0, 0.0, 0.0, 0.0, 0.0), 0.5, 60.0)
        val b = Society.attractiveness(s, 1.0, Climate(0.0, 0.0, 0.0, 0.0, 0.0), 0.5, 60.0)
        assertTrue(b.industry < a.industry)
        assertEquals(a.housing, b.housing, 0.01)
    }

    @Test
    fun hugeBaseFeesAreUnfairAndStopSaving() {
        val g = CustomerGroup.PRIVATE
        val c = Contracts.bills(fresh).first { it.group == g }
        val flat = GameEngine.setContract(fresh, g, Contract(c.eurPerMwh * mwh(g.kwPerCustomer), 0.0))
        assertTrue(Contracts.excess(Contracts.bills(flat).first { it.group == g }) > 0.5)
        assertTrue(GameEngine.advanceTrends(flat).savingFraction < GameEngine.advanceTrends(fresh).savingFraction)
    }

    @Test
    fun setFeeKeepsTheSpread() {
        val c = Contracts.bills(fresh).first { it.group == CustomerGroup.COMMERCE }.contract
        val s = GameEngine.setFee(GameEngine.setContract(fresh, CustomerGroup.COMMERCE, c.copy(energyCt = 15.0)), 200)
        assertEquals(200, s.feePerMwh)
        assertEquals(200.0, Contracts.averageEur(Contracts.bills(s)), 0.01)
        val zero = GameEngine.setFee(GameEngine.setFee(s, 0), 120)
        assertEquals(120.0, Contracts.averageEur(Contracts.bills(zero)), 0.01)
        assertEquals(0.0, Contracts.penalty(Contracts.bills(Contracts.fair(s))), 0.0)
    }

    @Test
    fun flexibleContractsNeedTheirTechAndLowerTheLoad() {
        val g = CustomerGroup.PRIVATE
        val c = Contracts.bills(fresh).first { it.group == g }.contract
        val wish = c.copy(kind = ContractKind.DYNAMIC)
        assertEquals("Ohne Technik kein dynamischer Vertrag", fresh, GameEngine.setContract(fresh, g, wish))
        val ready = fresh.copy(techs = setOf(Tech.SMART_METER, Tech.DYNAMIC_TARIFF, Tech.DEMAND_RESPONSE))
        val s = GameEngine.setContract(ready, g, wish)
        assertEquals(0.94 * Contracts.loads(ready).getValue(g), Contracts.loads(s).getValue(g), 0.01)
        assertEquals("Abschaltbar gilt nur für Industrie", ready, GameEngine.setContract(ready, g, c.copy(kind = ContractKind.INTERRUPTIBLE)))
        // In teuren Monaten steigt der Preis mit.
        val cheap = s.copy(market = s.market.copy(history = List(12) { PricePoint(it, Economy.importPrice(s) / 2, 60, 60, 1.0) }))
        assertEquals(1.3, Contracts.bills(cheap).first { it.group == g }.energyCt / c.energyCt, 0.02)
        // Lastgang und Spielzug rechnen mit derselben flexiblen Last.
        assertTrue(Profiles.day(s, null, 0).load.max() < Profiles.day(ready, null, 0).load.max())
    }

    @Test
    fun everyPlantHasItsOwnFullCost() {
        val a = Plant(9001, PlantType.WIND, uw.id, 3000, uw.x, uw.y, paidMio = 4.0, ageMonths = 24, meanKw = 1100.0)
        val b = a.copy(id = 9002, paidMio = 8.0)
        val c = a.copy(id = 9003, meanKw = 550.0)
        fun cost(p: Plant) = PlantCosts.of(fresh, p)
        assertTrue(cost(a).running.eur > 0)
        assertEquals(2 * cost(a).capitalEur, cost(b).capitalEur, 1e-6)
        assertEquals("Halber Ertrag, doppelte Fixkosten je MWh", 2 * cost(a).fixedEur, cost(c).fixedEur, 1e-6)
        for (t in PlantType.entries) assertTrue("$t", Economy.marginalCost(fresh, t) > 0)
    }

    @Test
    fun plantsRememberWhatTheyCost() {
        var s = fresh.copy(budgetMio = 50.0)
        val o = BuildOrder.BuildPlant(PlantType.SOLAR, uw.id, 3000)
        val price = GameEngine.orderCost(s, o)!!
        val old = s.plants.filter { it.type == PlantType.SOLAR }.sumOf { PlantCosts.paidMio(s, it) }
        s = (GameEngine.place(s, o) as PlaceResult.Placed).state
        repeat(8) { s = GameEngine.endMonth(s, Random(it)).state }
        assertEquals(old + price, s.plants.filter { it.type == PlantType.SOLAR }.sumOf { PlantCosts.paidMio(s, it) }, 1e-6)
        assertTrue(s.plants.all { it.meanKw != null })
    }

    @Test
    fun roofFeedInIsPaidAndSpreadOverThePrice() {
        val s = GameEngine.setPolicy(fresh, Trend.PV, 3).copy(month = 5, trendKw = mapOf(Trend.PV to fresh.stations.filter { it.kind == StationKind.SECONDARY }.associate { it.id to 200.0 }))
        val r = month(s)
        assertTrue(r.pvKw > 0)
        assertEquals(mwh(r.pvKw.toDouble()) * Economy.ROOF_EUR / 1e6, r.roofMio, 1e-9)
        assertTrue(MeritOrder.of(r)!!.parts.any { "Dach-PV" in it.label })
    }
}
