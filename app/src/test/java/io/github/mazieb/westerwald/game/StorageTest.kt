package io.github.mazieb.westerwald.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageTest {
    private val level = TestLevels.goldhausen()
    private fun fresh() = GameEngine.start(level)
    private val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
    private val ons = level.stations.first { it.kind == StationKind.SECONDARY }

    private fun noFailures(): Random = object : Random() {
        override fun nextBits(bitCount: Int) = 0x7fffffff.shr(31 - bitCount)
        override fun nextDouble() = 0.999
        override fun nextInt(from: Int, until: Int) = from
    }

    private fun grown(s0: GameState, months: Int): GameState {
        var s = s0
        repeat(months) { s = GameEngine.advanceTrends(s).copy(month = s.month + 1) }
        return s
    }

    @Test fun homeStorageShavesPeakLoad() {
        val none = grown(GameEngine.setPolicy(fresh(), Trend.HOME_STORAGE, 0), 24)
        val strong = grown(GameEngine.setPolicy(fresh(), Trend.HOME_STORAGE, 3), 24)
        assertTrue(GameEngine.stationLoadKw(strong, ons.id) < GameEngine.stationLoadKw(none, ons.id))
    }

    @Test fun bigStorageAllowedAtSubstationAndNeighbourhood() {
        assertNotNull(Placement.plantRange(PlantType.BATTERY, StationKind.SUBSTATION))
        assertNotNull(Placement.plantRange(PlantType.BATTERY, StationKind.SECONDARY))
        assertNotNull(Placement.plantRange(PlantType.SEASONAL, StationKind.SUBSTATION))
        assertNull(Placement.plantRange(PlantType.SEASONAL, StationKind.SECONDARY))
    }

    @Test fun subsidyMakesStorageCheaper() {
        val order = BuildOrder.BuildPlant(PlantType.BATTERY, uw.id, 5000)
        val full = GameEngine.orderCost(fresh(), order)!!
        val sub = GameEngine.orderCost(GameEngine.setPolicy(fresh(), Trend.HOME_STORAGE, 3), order)!!
        assertEquals(full * 0.6, sub, 1e-9)
        val solar = BuildOrder.BuildPlant(PlantType.SOLAR, uw.id, 5000)
        assertEquals(GameEngine.orderCost(fresh(), solar)!!, GameEngine.orderCost(GameEngine.setPolicy(fresh(), Trend.HOME_STORAGE, 3), solar)!!, 1e-9)
    }

    @Test fun batterySuppliesPowerAndSeasonalNeedsSurplus() {
        val s0 = fresh()
        val batt = s0.copy(plants = s0.plants + Plant(9201, PlantType.BATTERY, uw.id, 5000, uw.x + 30, uw.y))
        val base = GameEngine.endMonth(s0, noFailures()).report
        val withB = GameEngine.endMonth(batt, noFailures()).report
        assertTrue(withB.localKw > base.localKw)
        // Saisonspeicher im Winter: ohne Wind/Solar-Überschuss kaum Leistung, mit viel Wind deutlich mehr
        val h2 = Plant(9202, PlantType.SEASONAL, uw.id, 4000, uw.x + 40, uw.y)
        val noSurplus = GameEngine.endMonth(s0.copy(plants = listOf(h2)), noFailures()).report.localKw
        val wind = Plant(9203, PlantType.WIND, uw.id, 9000, uw.x + 50, uw.y)
        val withWind = GameEngine.endMonth(s0.copy(plants = listOf(h2, wind)), noFailures()).report
        val windOnly = GameEngine.endMonth(s0.copy(plants = listOf(wind)), noFailures()).report
        assertTrue(withWind.localKw - windOnly.localKw > noSurplus)
        // Sommer: kein Saisonspeicher-Strom
        val summer = fresh().let { it.copy(month = 6, plants = listOf(h2, wind)) }
        val summerOnlyWind = fresh().let { it.copy(month = 6, plants = listOf(wind)) }
        assertEquals(GameEngine.endMonth(summerOnlyWind, noFailures()).report.localKw, GameEngine.endMonth(summer, noFailures()).report.localKw)
    }

    @Test fun storageStabilisesTheGridInEveryMonthOfTheYear() {
        // Großbatterie am Umspannwerk liefert in jedem Monat
        val s0 = fresh()
        for (m in 0 until 12) {
            val withB = s0.copy(month = m, plants = listOf(Plant(9301, PlantType.BATTERY, uw.id, 4000, uw.x, uw.y)))
            assertTrue(GameEngine.endMonth(withB, noFailures()).report.localKw > 0)
        }
    }
}
