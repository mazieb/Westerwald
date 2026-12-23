package io.github.mazieb.westerwald.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TechTest {
    private val level = TestLevels.goldhausen()
    private fun fresh() = GameEngine.start(level)
    private fun noFailures(): Random = object : Random() {
        override fun nextBits(bitCount: Int) = 0x7fffffff.shr(31 - bitCount)
        override fun nextDouble() = 0.999
        override fun nextInt(from: Int, until: Int) = from
    }

    @Test fun researchTakesTimeAndMoney() {
        val s0 = fresh().copy(budgetMio = 10.0)
        val s1 = (GameEngine.research(s0, Tech.SMART_METER) as PlaceResult.Placed).state
        assertEquals(10.0 - Tech.SMART_METER.costMio, s1.budgetMio, 1e-9)
        var s = s1
        repeat(Tech.SMART_METER.months) { s = GameEngine.endMonth(s, noFailures()).state }
        assertTrue(s.has(Tech.SMART_METER))
        assertTrue(s.research.isEmpty())
    }

    @Test fun prerequisitesAreEnforced() {
        val s = fresh().copy(budgetMio = 50.0)
        assertTrue(GameEngine.research(s, Tech.V2G) is PlaceResult.Rejected)
    }

    @Test fun conductorsRaiseLineCapacity() {
        val s = fresh()
        val l = s.lines.first()
        val boosted = s.copy(techs = setOf(Tech.HT_CONDUCTORS))
        assertEquals(l.capacityKw * 1.25, GameEngine.effLineKw(boosted, l).toDouble(), 1.0)
        assertEquals(l.capacityKw, GameEngine.effLineKw(s, l))
    }

    @Test fun automationNeedsSmartMeter() {
        val s = GameEngine.setAutomation(fresh(), repair = true)
        assertFalse(s.autoRepair)
    }

    @Test fun autopilotRepairsBrokenPlant() {
        val base = fresh()
        val plant = base.plants.firstOrNull()
        if (plant == null) return
        val s = base.copy(
            budgetMio = 20.0, techs = setOf(Tech.SMART_METER), autoRepair = true, reserveMio = 1.0,
            plants = base.plants.map { if (it.id == plant.id) it.copy(outageMonthsLeft = 3) else it },
        )
        val (after, news) = GameEngine.autopilot(s)
        assertTrue(after.projects.size > s.projects.size)
        assertTrue(news != null)
    }

    @Test fun autopilotKeepsReserve() {
        val base = fresh()
        val plant = base.plants.firstOrNull() ?: return
        val s = base.copy(
            budgetMio = 0.01, techs = setOf(Tech.SMART_METER), autoRepair = true, reserveMio = 5.0,
            plants = base.plants.map { if (it.id == plant.id) it.copy(outageMonthsLeft = 3) else it },
        )
        assertEquals(s.projects.size, GameEngine.autopilot(s).first.projects.size)
    }

    @Test fun autopilotNoLongerBuildsOnItsOwn() {
        val base = fresh()
        val st = base.stations.first { it.kind == StationKind.SUBSTATION }
        val s = base.copy(budgetMio = 50.0, techs = setOf(Tech.SMART_METER), autoRepair = true, reserveMio = 0.0, lastTrafoUtil = mapOf(st.id to 0.99))
        assertTrue(GameEngine.autopilot(s).first.projects.isEmpty())
    }

    @Test fun repairAllFixesEverythingAffordable() {
        val base = fresh().copy(budgetMio = 50.0)
        val broken = base.copy(plants = base.plants.map { it.copy(outageMonthsLeft = 2) })
        val after = GameEngine.repairAll(broken)
        assertEquals(base.plants.size, after.projects.count { it.order is BuildOrder.RepairPlant })
    }

    @Test fun biggerRangesAllowLateGameBuilds() {
        assertTrue(Placement.upgradeRange(StationKind.SUBSTATION).max >= 100_000)
        assertTrue(Placement.lineRange(Voltage.HV).max >= 400_000)
    }
}

class MergePlantsTest {
    private val level = TestLevels.goldhausen()

    @Test fun newPlantAtSameStationIsMerged() {
        val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
        var s = GameEngine.start(level).copy(budgetMio = 80.0)
        repeat(2) { s = (GameEngine.place(s, BuildOrder.BuildPlant(PlantType.WIND, uw.id, 3000), Quality.SOLID) as PlaceResult.Placed).state }
        repeat(30) { s = GameEngine.endMonth(s.copy(mayorTrust = 90.0, termMonths = 999), kotlin.random.Random(1)).state }
        val mine = s.plants.filter { it.stationId == uw.id && it.type == PlantType.WIND }
        assertEquals(1, mine.size)
        assertEquals(6000, mine.single().capacityKw)
    }

    @Test fun rooftopPlantsCannotBeBuiltAnymore() {
        assertTrue(Placement.plantRange(PlantType.SOLAR, StationKind.SECONDARY) == null)
        assertTrue(Placement.plantRange(PlantType.BATTERY, StationKind.SECONDARY) == null)
    }
}

class FinancingTest {
    private val level = TestLevels.goldhausen()
    private val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
    private fun fresh() = GameEngine.start(level).copy(budgetMio = 20.0)

    @Test fun loanPaysOnlyAShareUpfrontAndCreatesRates() {
        val full = BuildOrder.BuildPlant(PlantType.COAL, uw.id, 10_000)
        val cost = GameEngine.orderCost(fresh(), full)!!
        val r = GameEngine.place(fresh(), full.copy(financing = Financing.LOAN), Quality.SOLID) as PlaceResult.Placed
        assertEquals(20.0 - cost * 0.2, r.state.budgetMio, 1e-6)
        assertEquals(1, r.state.debts.size)
        assertTrue(r.state.debts.single().monthlyMio > 0)
        val m = GameEngine.endMonth(r.state, kotlin.random.Random(1))
        assertTrue(m.report.debtMio > 0)
    }

    @Test fun citizensOnlyForGreenTechnology() {
        val coal = BuildOrder.BuildPlant(PlantType.COAL, uw.id, 10_000, Financing.CITIZENS)
        assertTrue(GameEngine.place(fresh(), coal, Quality.SOLID) is PlaceResult.Rejected)
        val wind = BuildOrder.BuildPlant(PlantType.WIND, uw.id, 6_000, Financing.CITIZENS)
        val r = GameEngine.place(fresh(), wind, Quality.SOLID) as PlaceResult.Placed
        assertTrue(r.state.debts.single().citizens)
    }

    @Test fun smallPlantsCannotBeLoaned() {
        val small = BuildOrder.BuildPlant(PlantType.SOLAR, uw.id, 500, Financing.LOAN)
        assertTrue(GameEngine.place(fresh(), small, Quality.SOLID) is PlaceResult.Rejected)
    }

    @Test fun debtsAreRepaidEventually() {
        val o = BuildOrder.BuildPlant(PlantType.WIND, uw.id, 6_000, Financing.CITIZENS)
        var s = (GameEngine.place(fresh().copy(budgetMio = 500.0), o, Quality.SOLID) as PlaceResult.Placed).state
        repeat(GameEngine.CITIZENS_MONTHS + 1) { s = GameEngine.endMonth(s.copy(budgetMio = 500.0, mayorTrust = 90.0, termMonths = 999), kotlin.random.Random(1)).state }
        assertTrue(s.debts.isEmpty())
    }
}

class NewPlantTypesTest {
    @Test fun newTypesAreRegisteredWithRanges() {
        for (t in listOf(PlantType.HYDRO, PlantType.BIOGAS, PlantType.GEOTHERMAL)) {
            assertTrue(Placement.plantRange(t, StationKind.SUBSTATION) != null)
            assertTrue(t.lifetimeMonths > 0 && t.isGreen)
        }
    }

    @Test fun lessonsAreExplainedOnce() {
        val s = GameEngine.start(TestLevels.goldhausen())
        val ctx = Lessons.Context(dunkelflaute = true, congested = false, demandKw = 1000, buildingAnger = 0)
        val first = Lessons.due(s, ctx)
        assertEquals("dunkelflaute", first.single().id)
        assertTrue(Lessons.due(s.copy(lessons = setOf("dunkelflaute")), ctx).none { it.id == "dunkelflaute" })
    }

    @Test fun darkDoldrumsCutWindAndSolar() {
        val s = GameEngine.start(TestLevels.goldhausen())
        val dark = s.copy(renewFactor = 0.25)
        assertEquals(GameEngine.avail(s, PlantType.WIND) * 0.25, GameEngine.avail(dark, PlantType.WIND), 1e-9)
        assertEquals(GameEngine.avail(s, PlantType.COAL), GameEngine.avail(dark, PlantType.COAL), 1e-9)
    }
}

class ZoneTest {
    private val level = TestLevels.goldhausen()
    private fun good() = GameEngine.start(level).copy(month = 30, mayorTrust = 85.0, budgetMio = 20.0, reliability = 1.0, spentOnBuildingMio = 5.0)

    @Test fun zoneIsOfferedAndGrowsOnlyWhenAccepted() {
        val (offered, news) = Zone.offer(good())
        assertTrue(offered.zoneOffer)
        assertTrue(news != null)
        assertEquals(0, offered.zone)
        val s1 = GameEngine.answerZone(offered, true)
        assertEquals(1, s1.zone)
        assertTrue(!s1.zoneOffer)
        val added = s1.stations.filter { it.id.startsWith("z1_") }
        assertTrue(added.isNotEmpty())
        assertTrue(added.all { st -> s1.lines.any { it.to == st.id } })
        assertTrue(added.all { s1.baseLoadKw[it.id]?.isNotEmpty() == true && it.id in s1.mood })
    }

    @Test fun decliningResetsTheWait() {
        val (offered, _) = Zone.offer(good())
        val s = GameEngine.answerZone(offered, false)
        assertEquals(0, s.zone)
        assertTrue(!Zone.ready(s.copy(month = s.month + 5, spentOnBuildingMio = 50.0)))
    }

    @Test fun zoneDoesNotGrowWhenTrustLow() {
        assertTrue(!Zone.ready(good().copy(mayorTrust = 50.0)))
    }

    @Test fun gameKeepsRunningAfterGrowth() {
        var s = GameEngine.answerZone(Zone.offer(good()).first, true)
        repeat(3) { s = GameEngine.endMonth(s, kotlin.random.Random(2)).state }
        assertTrue(s.stations.any { it.id.startsWith("z1_") })
    }
}

class LifecycleTest {
    private val level = TestLevels.goldhausen()
    private fun fresh() = GameEngine.start(level)
    private fun noFailures(): kotlin.random.Random = object : kotlin.random.Random() {
        override fun nextBits(bitCount: Int) = 0x7fffffff.shr(31 - bitCount)
        override fun nextDouble() = 0.999
        override fun nextInt(from: Int, until: Int) = from
    }

    @Test fun repowerReplacesPlantAndResetsAge() {
        val p = fresh().plants.first()
        val st = level.stations.first { it.id == p.stationId }
        val r = Placement.plantRange(PlantType.GAS, st.kind)
        if (r == null) return
        val cap = p.capacityKw.coerceIn(r.min, r.max)
        var s = fresh().copy(budgetMio = 50.0)
        s = (GameEngine.place(s, BuildOrder.Repower(p.id, PlantType.GAS, cap), Quality.SOLID) as PlaceResult.Placed).state
        repeat(20) { s = GameEngine.endMonth(s, noFailures()).state }
        val after = s.plants.first { it.id == p.id }
        assertEquals(PlantType.GAS, after.type)
        assertTrue(after.ageMonths < 24)
    }

    @Test fun oldPlantsAreRetiredAfterGrace() {
        val p = fresh().plants.first()
        var s = fresh().copy(plants = fresh().plants.map { if (it.id == p.id) it.copy(ageMonths = it.type.lifetimeMonths + GameEngine.PLANT_RETIRE_GRACE - 1) else it })
        s = GameEngine.endMonth(s, noFailures()).state
        assertTrue(s.plants.none { it.id == p.id })
    }

    @Test fun decommissionRemovesPlant() {
        val p = fresh().plants.first()
        var s = (GameEngine.place(fresh(), BuildOrder.Decommission(p.id), Quality.SOLID) as PlaceResult.Placed).state
        repeat(2) { s = GameEngine.endMonth(s, noFailures()).state }
        assertTrue(s.plants.none { it.id == p.id })
    }

    @Test fun starvedAreaShrinks() {
        val st = fresh().stations.first { it.kind == StationKind.SECONDARY }
        val s0 = fresh()
        val before = s0.baseLoadKw[st.id].orEmpty().values.sum()
        val (s1, news) = Society.shrink(s0, mapOf(st.id to 3))
        assertTrue(s1.baseLoadKw[st.id].orEmpty().values.sum() < before)
        assertTrue(news.isNotEmpty())
    }

}

class PlantRuleTest {
    private val level = TestLevels.goldhausen()
    private fun noFailures(): kotlin.random.Random = object : kotlin.random.Random() {
        override fun nextBits(bitCount: Int) = 0x7fffffff.shr(31 - bitCount)
        override fun nextDouble() = 0.999
        override fun nextInt(from: Int, until: Int) = from
    }
    /** Eine einzelne Solaranlage (3 MW) mit Regel und Restlaufzeit. */
    private fun with(rule: PlantRule, remaining: Int, budget: Double = 50.0): GameState {
        val s = GameEngine.start(level)
        val p = s.plants.first().copy(type = PlantType.SOLAR, capacityKw = 3000, rule = rule, ageMonths = PlantType.SOLAR.lifetimeMonths - remaining)
        return s.copy(budgetMio = budget, plants = listOf(p), mayorTrust = 90.0, termMonths = 999)
    }
    private fun play(s0: GameState, months: Int): GameState {
        var s = s0
        repeat(months) { s = GameEngine.endMonth(s, noFailures()).state }
        return s
    }

    @Test fun ruleWaitsUntilDueAndThenStarts() {
        val s = with(PlantRule(LifeRule.EXTEND), remaining = 6)
        assertTrue(GameEngine.applyRules(s).first.projects.isEmpty())
        val due = with(PlantRule(LifeRule.EXTEND), remaining = 3)
        assertEquals(BuildOrder.Extend(due.plants.first().id), GameEngine.applyRules(due).first.projects.single().order)
    }

    @Test fun extendRuleKeepsWorkingUntilChanged() {
        val s = play(with(PlantRule(LifeRule.EXTEND), remaining = 5), 90)
        val p = s.plants.single()
        assertEquals(LifeRule.EXTEND, p.rule.kind)
        assertTrue(p.remainingMonths > 0)
    }

    @Test fun rebuildRuleCanChangeTypeAndCapacity() {
        val s = play(with(PlantRule(LifeRule.REBUILD, PlantType.WIND, 6000), remaining = 10), 14)
        val p = s.plants.single()
        assertEquals(PlantType.WIND, p.type)
        assertEquals(6000, p.capacityKw)
        assertEquals(LifeRule.REBUILD, p.rule.kind)
    }

    @Test fun demolishRuleRemovesPlant() {
        assertTrue(play(with(PlantRule(LifeRule.DEMOLISH), remaining = 2), 4).plants.isEmpty())
    }

    @Test fun ruleWithoutMoneyWaitsAndTellsThePlayer() {
        val (s, news) = GameEngine.applyRules(with(PlantRule(LifeRule.EXTEND), remaining = 3, budget = 0.01))
        assertTrue(s.projects.isEmpty())
        assertEquals("Regel wartet auf Geld", news.single().title)
        // Sobald Geld da ist, startet die Regel.
        assertEquals(1, GameEngine.applyRules(s.copy(budgetMio = 50.0)).first.projects.size)
    }

    @Test fun withoutRuleNothingHappens() {
        assertTrue(GameEngine.applyRules(with(PlantRule(), remaining = 1)).first.projects.isEmpty())
    }

    @Test fun brownfieldAndGreenfieldCostsDiffer() {
        val s = with(PlantRule(), remaining = 10)
        val p = s.plants.single()
        val green = GameEngine.plantCost(s, BuildOrder.BuildPlant(PlantType.SOLAR, p.stationId, 3000))!!
        val same = GameEngine.plantCost(s, BuildOrder.Repower(p.id, PlantType.SOLAR, 3000))!!
        assertTrue(green.landMio > 0 && green.demolitionMio == 0.0)
        assertTrue(same.landMio == 0.0 && same.demolitionMio > 0)
        assertTrue(same.totalMio < green.totalMio)
        // Mehr Leistung braucht mehr Fläche: nur der Zuwachs kostet Grundstück.
        val bigger = GameEngine.plantCost(s, BuildOrder.Repower(p.id, PlantType.SOLAR, 6000))!!
        assertEquals(green.landMio, bigger.landMio, 1e-9)
    }

    @Test fun rebuildCanBeFinanced() {
        val s = with(PlantRule(LifeRule.REBUILD, capacityKw = 8_000, financing = Financing.LOAN), remaining = 2, budget = 1.5)
        val after = GameEngine.applyRules(s).first
        assertEquals(1, after.debts.size)
        assertEquals(1, after.projects.size)
    }
}
