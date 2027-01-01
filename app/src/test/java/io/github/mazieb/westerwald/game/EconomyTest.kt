package io.github.mazieb.westerwald.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TechTreeTest {
    private val level = TestLevels.goldhausen()

    @Test fun treeGrowsFromLeftToRight() {
        for (t in Tech.entries) for (r in t.requires) assertTrue("$r -> $t", r.tier < t.tier && r.fromMonth <= t.fromMonth)
    }

    @Test fun everyFieldHasItsOwnPlaceInItsBranch() {
        assertEquals(Tech.entries.size, Tech.entries.map { it.tier to it.lane }.toSet().size)
        for ((_, techs) in Tech.entries.groupBy { it.lane }) assertEquals(1, techs.map { it.branch }.toSet().size)
    }

    @Test fun immatureTechAndThirdProjectAreRejected() {
        val s = GameEngine.start(level).copy(budgetMio = 100.0, techs = setOf(Tech.BIG_WIND))
        assertTrue(GameEngine.research(s, Tech.HIGH_WIND) is PlaceResult.Rejected)
        assertTrue(GameEngine.research(s.copy(month = Tech.HIGH_WIND.fromMonth), Tech.HIGH_WIND) is PlaceResult.Placed)
        val busy = s.copy(research = mapOf(Tech.SMART_METER to 3, Tech.AGRI_PV to 3))
        assertTrue(GameEngine.research(busy, Tech.DISTRICT_HEAT) is PlaceResult.Rejected)
    }

    @Test fun reactorsNeedResearch() {
        val s = GameEngine.start(level).copy(budgetMio = 1000.0)
        val infeed = s.stations.first { it.kind == StationKind.INFEED }
        val o = BuildOrder.BuildPlant(PlantType.SMR, infeed.id, 10_000, region = Region.LUSATIA)
        assertTrue(GameEngine.place(s, o) is PlaceResult.Rejected)
        assertTrue(GameEngine.place(s.copy(techs = setOf(Tech.SMR)), o) is PlaceResult.Placed)
        // Vor Ort fehlt ein Fluss zum Kühlen.
        assertTrue(GameEngine.place(s.copy(techs = setOf(Tech.SMR)), BuildOrder.BuildPlant(PlantType.SMR, "uw", 10_000)) is PlaceResult.Rejected)
    }
}

class EconomyTest {
    private val level = TestLevels.goldhausen()
    private fun fresh() = GameEngine.start(level)

    @Test fun gasCrisisMakesGasAndImportsDearer() {
        val s = fresh()
        val c = s.copy(market = s.market.copy(events = mapOf(MarketEvent.GAS_CRISIS to 5)))
        assertTrue(GameEngine.marginalCost(c, PlantType.GAS) > GameEngine.marginalCost(s, PlantType.GAS) * 1.4)
        assertTrue(Economy.importPrice(c) > Economy.importPrice(s))
        assertEquals(GameEngine.marginalCost(s, PlantType.WIND), GameEngine.marginalCost(c, PlantType.WIND))
    }

    @Test fun laborShortageMakesBuildingSlowerAndDearer() {
        val s = fresh()
        val c = s.copy(market = s.market.copy(events = mapOf(MarketEvent.LABOR_SHORTAGE to 5)))
        val o = BuildOrder.BuildPlant(PlantType.WIND, "uw", 3_000)
        assertTrue(GameEngine.orderCost(c, o)!! > GameEngine.orderCost(s, o)!!)
        assertTrue(GameEngine.buildMonths(c, o)!! > GameEngine.buildMonths(s, o)!!)
    }

    @Test fun gridFeeFollowsTheHighestPeakOfTheYear() {
        val s = fresh().copy(importPeaks = listOf(5_000, 9_000, 4_000))
        assertEquals(9_000 * 45.0 / 12 / 1e6, Economy.gridFeeMio(s, 3_000), 1e-9)
        assertEquals(12_000 * 45.0 / 12 / 1e6, Economy.gridFeeMio(s, 12_000), 1e-9)
    }

    @Test fun regulatorTakesOnlyIdleProfit() {
        val year = RegulatoryYear(revenueMio = 10.0, netMio = 6.0, spentAtStartMio = 0.0)
        assertEquals(4.2, Economy.clawbackMio(year, 100.0, 0.0), 1e-9)
        assertEquals(0.0, Economy.clawbackMio(year, 100.0, 6.0), 1e-9)
        assertEquals(0.0, Economy.clawbackMio(year, 10.0, 0.0), 1e-9)
    }

    @Test fun bankLendsUntilTheLimit() {
        var s = GameEngine.endMonth(fresh(), Random(1)).state
        val before = s.budgetMio
        s = Economy.takeBankLoan(s)
        assertTrue(s.budgetMio > before && s.debts.size == 1)
        repeat(10) { s = Economy.takeBankLoan(s) }
        assertFalse(Economy.bankLoanAllowed(s))
        assertTrue(s.debts.size < 10)
    }

    @Test fun repairsArePossibleWithAnEmptyAccount() {
        val s = fresh().let { f -> f.copy(budgetMio = 0.0, plants = f.plants.map { it.copy(outageMonthsLeft = 3) }) }
        assertTrue(GameEngine.place(s, BuildOrder.RepairPlant(s.plants.first().id)) is PlaceResult.Placed)
        assertTrue(GameEngine.place(s, BuildOrder.BuildPlant(PlantType.WIND, "uw", 3_000)) is PlaceResult.Rejected)
    }
}
