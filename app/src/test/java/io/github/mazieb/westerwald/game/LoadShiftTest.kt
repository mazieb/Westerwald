package io.github.mazieb.westerwald.game

import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadShiftTest {
    private val level = TestLevels.goldhausen()
    private val start = GameEngine.start(level)
    private val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
    private val ons = level.stations.first { it.kind == StationKind.SECONDARY }
    private fun plant(id: Int, type: PlantType, kw: Int) = Plant(id, type, uw.id, kw, uw.x, uw.y)

    @Test fun levellingCutsThePeakAndPaysForItsLosses() {
        val net = listOf(10.0, 12.0, 20.0, 60.0, 100.0, 80.0, 30.0, 15.0)
        val x = LoadShift.level(net, LoadShift.Store(25.0, 40.0, 0.8))
        val after = net.zip(x) { a, b -> a - b }
        val out = x.sumOf { max(0.0, it) }
        assertEquals(40.0, out, 0.1)
        assertEquals(out / 0.8, x.sumOf { max(0.0, -it) }, 0.1)
        assertTrue(after.max() < net.max())
        assertTrue(x.all { it <= 25.0 + 1e-6 && it >= -25.0 - 1e-6 })
    }

    @Test fun levellingNeverMakesANewPeak() {
        val net = listOf(90.0, 100.0, 95.0)
        val after = net.zip(LoadShift.level(net, LoadShift.Store(500.0, 5000.0, 0.5))) { a, b -> a - b }
        assertTrue(after.max() <= 100.0 && after.max() >= net.average())
        assertEquals(List(3) { 50.0 }, List(3) { 50.0 }.zip(LoadShift.level(List(3) { 50.0 }, LoadShift.Store(9.0, 9.0, 0.9))) { a, b -> a - b })
    }

    @Test fun surplusStorageOnlyChargesFromSurplus() {
        val store = LoadShift.Store(50.0, 500.0, 0.5)
        assertTrue(LoadShift.level(listOf(10.0, 80.0, 40.0), store, 0.0).all { it == 0.0 })
        val x = LoadShift.level(listOf(-30.0, 80.0, 40.0), store, 0.0)
        assertEquals(-30.0, x[0], 0.1)
        assertEquals(15.0, x.sumOf { max(0.0, it) }, 0.1)
    }

    @Test fun eachStorageWorksOnItsOwnHorizon() {
        // Tage brauchen Überschuss und Mangel im Wechsel, der Saisonspeicher einen Winter mit Überschuss und einen Sommer mit Mangel.
        fun wind(kw: Int) = plant(1, PlantType.WIND, kw).copy(stationId = start.stations.first { it.kind == StationKind.INFEED }.id)
        fun moved(p: Plant, h: Horizon) = LoadShift.curve(start.copy(plants = listOf(wind(if (h == Horizon.LONG) 18_000 else 22_000), p)), null, h).movedKwh
        val battery = plant(2, PlantType.BATTERY, 5000)
        val pumped = plant(3, PlantType.PUMPED, 5000)
        val hydrogen = plant(4, PlantType.SEASONAL, 4000)
        assertTrue(moved(battery, Horizon.SHORT) > 0)
        assertEquals(0.0, moved(battery, Horizon.MEDIUM), 0.0)
        assertTrue(moved(pumped, Horizon.MEDIUM) > 0)
        assertEquals(0.0, moved(hydrogen, Horizon.SHORT), 0.0)
        assertTrue(moved(hydrogen, Horizon.LONG) > 0)
        assertEquals(0.0, LoadShift.curve(start.copy(plants = listOf(hydrogen)), null, Horizon.LONG).movedKwh, 0.0)
    }

    @Test fun nothingIsShiftedWhenThereIsOnlySurplus() {
        assertTrue(LoadShift.level(listOf(-30.0, -10.0, -5.0), LoadShift.Store(50.0, 500.0, 0.9)).all { it == 0.0 })
        val x = LoadShift.level(listOf(-30.0, -10.0, 5.0), LoadShift.Store(50.0, 500.0, 0.9))
        assertEquals(5.0, x.sumOf { max(0.0, it) }, 0.1)
    }

    @Test fun energyLayerFollowsPeopleLeaving() {
        val half = start.copy(baseLoadKw = start.baseLoadKw.mapValues { (_, m) -> m.mapValues { it.value / 2 } })
        assertEquals(MapLayers.grid(start, level.map, MapLayer.ENERGY).total / 2, MapLayers.grid(half, level.map, MapLayer.ENERGY).total, 1.0)
    }

    @Test fun flexibleTariffsShiftLoadInAZone() {
        val c = LoadShift.curve(start.copy(techs = setOf(Tech.SMART_METER, Tech.DYNAMIC_TARIFF)), ons.id, Horizon.SHORT)
        assertTrue(c.movedKwh > 0 && c.peakAfter < c.peakBefore)
    }

    @Test fun consumersAddUpToTheLoad() {
        val s = start.copy(trendKw = mapOf(Trend.HEAT_PUMP to mapOf(ons.id to 100.0), Trend.WALLBOX to mapOf(ons.id to 50.0)))
        for (scope in listOf(null, ons.id)) {
            val d = Profiles.day(s, scope, 0)
            for (h in 0..23) assertEquals(d.load[h], d.households[h] + d.business[h] + d.heatPumps[h] + d.cars[h], 1e-6)
        }
    }

    @Test fun newStorageNeedsResearchExceptPumpedHydro() {
        assertTrue(GameEngine.unlocked(start, PlantType.PUMPED))
        for ((type, tech) in listOf(PlantType.FLOW to Tech.REDOX_FLOW, PlantType.LIQUID_AIR to Tech.LIQUID_AIR, PlantType.CARNOT to Tech.CARNOT)) {
            assertFalse(GameEngine.unlocked(start, type))
            assertTrue(GameEngine.unlocked(start.copy(techs = setOf(tech)), type))
        }
        val order = BuildOrder.BuildPlant(PlantType.PUMPED, uw.id, 5000)
        assertTrue(GameEngine.orderCost(start.copy(techs = setOf(Tech.MINE_PUMPED)), order)!! < GameEngine.orderCost(start, order)!!)
    }

    @Test fun longStorageBridgesPartOfALull() {
        val wind = plant(1, PlantType.WIND, 30_000)
        val calm = start.copy(renewFactor = 0.25, plants = listOf(wind))
        val with = calm.copy(plants = listOf(wind, plant(2, PlantType.PUMPED, 20_000)))
        assertEquals(0.0, GameEngine.flauteBridge(calm), 0.0)
        assertEquals(0.0, GameEngine.flauteBridge(calm.copy(plants = listOf(wind, plant(2, PlantType.BATTERY, 20_000)))), 0.0)
        assertTrue(GameEngine.flauteBridge(with) in 0.01..0.5)
        assertTrue(GameEngine.avail(with, PlantType.WIND) > GameEngine.avail(calm, PlantType.WIND))
    }

    @Test fun mapLayersKeepTheTotals() {
        var s = start
        repeat(36) { s = GameEngine.advanceTrends(s).copy(month = s.month + 1) }
        for (l in MapLayer.entries) {
            val g = MapLayers.grid(s, level.map, l)
            assertTrue(l.label, g.cells.isNotEmpty())
            l.trend?.let { assertEquals(l.label, s.trendKw.getValue(it).values.sum(), g.total, 0.01) }
            assertEquals(g.cells.size, g.cells.map { it.x to it.y }.toSet().size)
            println("LAYER ${l.name} " + g.cells.groupingBy { c -> l.step(c.value) }.eachCount().toSortedMap() + " max " + g.cells.maxOf { it.value })
        }
        assertTrue(MapLayers.grid(start, level.map, MapLayer.PV).cells.isEmpty())
    }
}
