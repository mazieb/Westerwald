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
        val s = GameEngine.setAutomation(fresh(), repair = true, upgrade = true)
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

    @Test fun autopilotUpgradesFullTransformer() {
        val base = fresh()
        val st = base.stations.first { it.kind == StationKind.SUBSTATION }
        val s = base.copy(
            budgetMio = 50.0, techs = setOf(Tech.SMART_METER), autoUpgrade = true, reserveMio = 0.0,
            lastTrafoUtil = mapOf(st.id to 0.95),
        )
        val after = GameEngine.autopilot(s).first
        assertTrue(after.projects.any { (it.order as? BuildOrder.UpgradeTransformer)?.stationId == st.id })
    }

    @Test fun biggerRangesAllowLateGameBuilds() {
        assertTrue(Placement.upgradeRange(StationKind.SUBSTATION).max >= 100_000)
        assertTrue(Placement.lineRange(Voltage.HV).max >= 400_000)
    }
}

class MergePlantsTest {
    private val level = TestLevels.goldhausen()

    @Test fun newPlantAtSameStationIsMerged() {
        val s0 = GameEngine.start(level)
        val st = level.stations.first { it.kind == StationKind.SECONDARY }
        var s = s0.copy(budgetMio = 50.0)
        repeat(2) { s = (GameEngine.place(s, BuildOrder.BuildPlant(PlantType.SOLAR, st.id, 100), Quality.SOLID) as PlaceResult.Placed).state }
        val before = s.plants.count { it.stationId == st.id && it.type == PlantType.SOLAR }
        val kwBefore = s.plants.filter { it.stationId == st.id && it.type == PlantType.SOLAR }.sumOf { it.capacityKw }
        repeat(12) { s = GameEngine.endMonth(s, kotlin.random.Random(1)).state }
        val mine = s.plants.filter { it.stationId == st.id && it.type == PlantType.SOLAR }
        assertTrue(mine.size <= maxOf(1, before))
        assertEquals(kwBefore + 200, mine.sumOf { it.capacityKw })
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

    @Test fun autopilotExpandsInfeedConnection() {
        val infeed = fresh().stations.first { it.kind == StationKind.INFEED }
        val s = fresh().copy(
            budgetMio = 50.0, techs = setOf(Tech.SMART_METER), autoUpgrade = true, reserveMio = 0.0,
            lastTrafoUtil = mapOf(infeed.id to 0.97),
        )
        val after = GameEngine.autopilot(s).first
        assertTrue(after.projects.any { (it.order as? BuildOrder.UpgradeTransformer)?.stationId == infeed.id })
    }
}
