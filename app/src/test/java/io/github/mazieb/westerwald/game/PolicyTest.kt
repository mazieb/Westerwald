package io.github.mazieb.westerwald.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyTest {
    private val level = TestLevels.goldhausen()
    private fun fresh() = GameEngine.start(level)
    private val ons = level.stations.first { it.kind == StationKind.SECONDARY }

    private fun after(state: GameState, months: Int): GameState {
        var s = state
        repeat(months) { s = GameEngine.advanceTrends(s).copy(month = s.month + 1) }
        return s
    }

    @Test fun defaultPolicyIsNormal() {
        assertTrue(fresh().policy.values.all { it == Policy.DEFAULT_LEVEL })
    }

    @Test fun setPolicyIsClamped() {
        assertEquals(3, GameEngine.setPolicy(fresh(), Trend.PV, 9).policy[Trend.PV])
        assertEquals(0, GameEngine.setPolicy(fresh(), Trend.PV, -4).policy[Trend.PV])
    }

    @Test fun higherLevelGrowsFaster() {
        val normal = after(fresh(), 12).trendKw[Trend.PV]!![ons.id]!!
        val strong = after(GameEngine.setPolicy(fresh(), Trend.PV, 3), 12).trendKw[Trend.PV]!![ons.id]!!
        val stopped = after(GameEngine.setPolicy(fresh(), Trend.PV, 0), 12).trendKw[Trend.PV]!![ons.id]!!
        assertTrue(strong > normal * 2.9)
        assertEquals(0.0, stopped, 1e-9)
    }

    @Test fun wallboxesAndHeatPumpsRaiseLoadAndPvLowersNetLoad() {
        val base = fresh()
        val ev = after(GameEngine.setPolicy(base, Trend.WALLBOX, 3), 12)
        assertTrue(GameEngine.stationLoadKw(ev, ons.id) > GameEngine.stationLoadKw(after(base, 12), ons.id))
        val pv = after(GameEngine.setPolicy(base, Trend.PV, 3), 12).copy(month = 12 + 6) // Juli
        assertTrue(GameEngine.stationPvKw(pv, ons.id) > 0.0)
        // im Januar liefert PV kaum etwas
        assertTrue(GameEngine.stationPvKw(pv.copy(month = 24), ons.id) < GameEngine.stationPvKw(pv, ons.id))
    }

    @Test fun heatPumpsLoadIsWinterHeavy() {
        val s = after(GameEngine.setPolicy(fresh(), Trend.HEAT_PUMP, 3), 24)
        val winter = GameEngine.stationLoadKw(s.copy(month = 36), ons.id)
        val summer = GameEngine.stationLoadKw(s.copy(month = 42), ons.id)
        assertTrue(winter > summer)
    }

    @Test fun savingReducesLoadButIsCapped() {
        val base = fresh()
        val saving = after(GameEngine.setPolicy(base, Trend.SAVING, 3), 200)
        assertEquals(Trend.SAVING.cap, saving.savingFraction, 1e-9)
        assertTrue(GameEngine.stationLoadKw(saving, ons.id) < GameEngine.stationLoadKw(saving.copy(savingFraction = 0.0), ons.id))
    }

    @Test fun programsCostMoneyEveryMonth() {
        val none = GameEngine.endMonth(fresh(), Random(1)).report
        val funded = GameEngine.endMonth(GameEngine.setPolicy(GameEngine.setPolicy(fresh(), Trend.PV, 3), Trend.HEAT_PUMP, 2), Random(1)).report
        assertEquals(0.0, none.policyCostMio, 1e-9)
        assertEquals(Policy.costMioPerMonth(Trend.PV, 3) + Policy.costMioPerMonth(Trend.HEAT_PUMP, 2), funded.policyCostMio, 1e-9)
        assertEquals(funded.revenueMio - funded.fuelCostMio - funded.upkeepMio - funded.policyCostMio +
            funded.taxMio + funded.premiumMio - funded.dividendMio - funded.gridFeeMio, funded.netMio, 1e-9)
    }

    @Test fun popularProgramsRaiseTrust() {
        fun trustAfter(level: Int, months: Int = 12): Double {
            var s = GameEngine.setPolicy(fresh(), Trend.PV, level)
            val rnd = Random(5)
            repeat(months) { s = GameEngine.endMonth(s, rnd).state }
            return s.mayorTrust
        }
        assertTrue(trustAfter(3) > trustAfter(1))
        assertTrue(trustAfter(0) < trustAfter(1))
    }

    @Test fun rooftopPvIsFedIntoTheGridInSummer() {
        var s = GameEngine.setPolicy(fresh(), Trend.PV, 3)
        val rnd = Random(2)
        repeat(18) { s = GameEngine.endMonth(s, rnd).state }
        // Monat 18 = Juli
        val r = GameEngine.endMonth(s, Random(2)).report
        assertTrue("PV-Erzeugung im Juli", r.pvKw > 0)
    }

    @Test fun forecastGrowsAndShowsFirstOverload() {
        val points = Planner.forecast(fresh(), 48)
        assertEquals(48, points.size)
        assertTrue(points.last().demandKw > points.first().demandKw)
        // mit starker Förderung von Wallboxen und Wärmepumpen kippt das Umspannwerk früher oder überhaupt
        val heavy = GameEngine.setPolicy(GameEngine.setPolicy(fresh(), Trend.WALLBOX, 3), Trend.HEAT_PUMP, 3)
        val a = Planner.firstSubstationOverload(Planner.forecast(fresh(), 48))
        val b = Planner.firstSubstationOverload(Planner.forecast(heavy, 48))
        assertNotNull(b)
        if (a != null) assertTrue(b!! <= a)
    }

    @Test fun forecastWithSavingStaysBelowCapacityLonger() {
        val sparsam = GameEngine.setPolicy(fresh(), Trend.SAVING, 3)
        val normal = Planner.forecast(fresh(), 48).last().demandKw
        assertTrue(Planner.forecast(sparsam, 48).last().demandKw < normal)
    }

    @Test fun forecastCountsLocalPlantsAndRunningUpgrades() {
        val uw = fresh().stations.first { it.kind == StationKind.SUBSTATION }
        // Der Verbrauch ist größer als das Umspannwerk, eigene Kraftwerke dahinter gleichen es aus.
        val s = fresh().copy(stations = fresh().stations.map { if (it.id == uw.id) it.copy(transformerKw = 5_000) else it })
        assertNotNull(Planner.firstSubstationOverload(Planner.forecast(s, 36)))
        fun plant(t: PlantType) = s.copy(plants = s.plants + Plant(9000, t, uw.id, 12_000, uw.x, uw.y))
        assertNull(Planner.firstSubstationOverload(Planner.forecast(plant(PlantType.BIOGAS), 36)))
        // Gas speist auf der 110-kV-Seite ein und entlastet das Umspannwerk nicht.
        assertNotNull(Planner.firstSubstationOverload(Planner.forecast(plant(PlantType.GAS), 36)))
        val building = s.copy(projects = listOf(Project(1, BuildOrder.UpgradeTransformer(uw.id, 20_000), 3, 1.0)))
        val points = Planner.forecast(building, 36)
        assertEquals(points[2].substationKw + 20_000, points[3].substationKw)
        assertTrue(points.drop(3).none { it.netKw > it.substationKw })
        // Eine Dunkelflaute trifft Wind, aber nur im Winter.
        val windy = Planner.forecast(plant(PlantType.WIND), 12)
        assertTrue(windy.first { it.month % 12 == 0 }.let { it.lullNetKw > it.netKw })
        assertTrue(windy.first { it.month % 12 == 6 }.let { it.lullNetKw == it.netKw })
    }

    @Test fun stationOverloadsListsSmallTransformersFirst() {
        val list = Planner.stationOverloads(fresh(), 48)
        assertTrue(list.isNotEmpty())
        assertEquals(list.sortedBy { it.firstMonth }, list)
        assertNull(list.firstOrNull { it.firstMonth < 0 })
    }
}
