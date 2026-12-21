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

    @Test fun zoneGrowsWhenDoingWell() {
        val s0 = GameEngine.start(level).copy(month = 14, mayorTrust = 85.0, budgetMio = 20.0, reliability = 1.0, spentOnBuildingMio = 5.0)
        val (s1, news) = Zone.maybeGrow(s0)
        assertEquals(1, s1.zone)
        assertTrue(news != null)
        assertTrue(s1.stations.size > s0.stations.size)
        val added = s1.stations.filter { it.id.startsWith("z1_") }
        assertTrue(added.all { st -> s1.lines.any { it.to == st.id } })
        assertTrue(added.all { s1.baseLoadKw[it.id]?.isNotEmpty() == true && it.id in s1.mood })
        // zu früh für die nächste Erweiterung
        assertEquals(1, Zone.maybeGrow(s1.copy(month = 20, spentOnBuildingMio = 50.0)).first.zone)
    }

    @Test fun zoneDoesNotGrowWhenTrustLow() {
        val s0 = GameEngine.start(level).copy(month = 14, mayorTrust = 50.0, budgetMio = 20.0)
        assertEquals(0, Zone.maybeGrow(s0).first.zone)
    }

    @Test fun gameKeepsRunningAfterGrowth() {
        var s = GameEngine.start(level).copy(month = 14, mayorTrust = 90.0, budgetMio = 30.0, spentOnBuildingMio = 5.0)
        s = Zone.maybeGrow(s).first
        repeat(3) { s = GameEngine.endMonth(s, kotlin.random.Random(2)).state }
        assertTrue(s.stations.any { it.id.startsWith("z1_") })
    }
}
