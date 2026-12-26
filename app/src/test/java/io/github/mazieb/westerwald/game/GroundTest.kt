package io.github.mazieb.westerwald.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GroundTest {
    private val fresh = GameEngine.start(TestLevels.goldhausen()).copy(budgetMio = 1000.0)
    private val uw = fresh.stations.first { it.kind == StationKind.SUBSTATION }
    private val infeed = fresh.stations.first { it.kind == StationKind.INFEED }

    private fun GameState.with(type: PlantType, kw: Int, st: Station = uw, id: Int = 9000 + plants.size) =
        copy(plants = plants + Plant(id, type, st.id, kw, st.x, st.y))

    private fun place(s: GameState, o: BuildOrder) = GameEngine.place(s, o)
    private fun reason(r: PlaceResult) = (r as PlaceResult.Rejected).reason

    @Test
    fun localResourcesRunOut() {
        val water = Ground.range(fresh, PlantType.HYDRO, uw.id)!!
        assertEquals(1000, water.max)
        assertEquals(RejectReason.NO_SPACE, reason(place(fresh, BuildOrder.BuildPlant(PlantType.HYDRO, uw.id, 1500))))
        // Auch die Baustelle belegt schon den Fluss.
        val s = (place(fresh, BuildOrder.BuildPlant(PlantType.HYDRO, uw.id, 1000)) as PlaceResult.Placed).state
        assertNull(Ground.range(s, PlantType.HYDRO, uw.id))
        assertNotNull("In der Ferne geht es noch", Ground.range(s, PlantType.HYDRO, infeed.id))
        assertEquals(2.0, Ground.total(fresh.copy(zone = 4), Resource.WATER), 0.0)
    }

    @Test
    fun solarAndCoalShareTheLand() {
        val before = Ground.freeKw(fresh, PlantType.SOLAR, uw.id)
        assertEquals(before - 10_000, Ground.freeKw(fresh.with(PlantType.COAL, 20_000), PlantType.SOLAR, uw.id))
        assertEquals("Doppelte Nutzung halbiert den Bedarf", 60_000 - 4911, Ground.freeKw(fresh.copy(techs = setOf(Tech.AGRI_PV)), PlantType.SOLAR, uw.id))
    }

    @Test
    fun oldPlantsBeyondTheLimitMayStayAndBeRenewed() {
        val s = fresh.with(PlantType.HYDRO, 5000, id = 9000)
        assertEquals(0, Ground.freeKw(s, PlantType.HYDRO, uw.id))
        assertTrue(place(s, BuildOrder.Repower(9000, PlantType.HYDRO, 5000)) is PlaceResult.Placed)
        assertEquals(RejectReason.NO_SPACE, reason(place(s, BuildOrder.Repower(9000, PlantType.HYDRO, 5500))))
        // Eine Regel ohne Platz für den Wunsch erneuert das Alte.
        val full = s.with(PlantType.WIND, 15_000)
        val p = full.plants.first { it.id == 9000 }.copy(rule = PlantRule(LifeRule.REBUILD, PlantType.WIND, 6000))
        assertEquals(PlantType.HYDRO, (GameEngine.ruleOrder(full, p) as BuildOrder.Repower).type)
    }

    @Test
    fun laterWindFarmsStandInWorseSpots() {
        val first = Ground.newYield(fresh, PlantType.WIND, uw.id, 3000)
        val later = Ground.newYield(fresh.with(PlantType.WIND, 12_000), PlantType.WIND, uw.id, 3000)
        assertEquals(1.0, first, 1e-9)
        assertTrue("$later", later < 0.7)
        // Der Ertrag aller Anlagen ist die Summe der einzelnen Abschnitte.
        val all = Ground.siteYield(fresh.with(PlantType.WIND, 15_000), PlantType.WIND, uw.id)
        val parts = (0 until 5).map { i -> Ground.newYield(fresh.with(PlantType.WIND, i * 3000), PlantType.WIND, uw.id, 3000) }.average()
        assertEquals(parts, all, 0.01)
        val land = Ground.fullLoadHours(fresh, PlantType.WIND, first)
        val sea = Ground.fullLoadHours(fresh, PlantType.OFFSHORE, 1.0)
        assertTrue("$land $sea", land in 1800..2200 && sea in 3400..4000)
    }

    @Test
    fun offshoreComesOverTheInfeedAndStopsWithIt() {
        assertEquals(RejectReason.NOT_ALLOWED, reason(place(fresh, BuildOrder.BuildPlant(PlantType.OFFSHORE, uw.id, 5000))))
        assertTrue(place(fresh, BuildOrder.BuildPlant(PlantType.OFFSHORE, infeed.id, 5000)) is PlaceResult.Placed)
        val s = fresh.with(PlantType.OFFSHORE, 5000, infeed)
        val without = GameEngine.dispatch(fresh)
        val with = GameEngine.dispatch(s)
        assertTrue(with.farKw > 3000)
        assertEquals("Ersetzt Zukauf, der Anschluss trägt gleich viel", without.importKw, with.importKw + with.farKw)
        val down = GameEngine.dispatch(s.copy(stations = s.stations.map { if (it.id == infeed.id) it.copy(outageMonthsLeft = 1) else it }))
        assertEquals(0, down.farKw + down.importKw)
        // Der Anschluss begrenzt beides zusammen.
        val small = GameEngine.dispatch(s.copy(stations = s.stations.map { if (it.id == infeed.id) it.copy(transformerKw = 2000) else it }))
        assertEquals(2000, small.farKw + small.importKw)
    }

    @Test
    fun farPowerIsCleanButNotIndependent() {
        val a = GameEngine.endMonth(fresh, Random(3)).report
        val b = GameEngine.endMonth(fresh.with(PlantType.OFFSHORE, 5000, infeed), Random(3)).report
        assertTrue(b.metrics.co2Tons < a.metrics.co2Tons)
        assertEquals(a.metrics.autarky, b.metrics.autarky, 1e-6)
        assertEquals("Das Netzentgelt zählt die ganze Spitze am Anschluss", a.gridFeeMio, b.gridFeeMio, 1e-6)
    }

    @Test
    fun supplyChartStaysBalancedWithFarPlants() {
        val s = fresh.with(PlantType.OFFSHORE, 6000, infeed).with(PlantType.SOLAR, 10_000, infeed).with(PlantType.HYDRO, 2000, infeed).with(PlantType.WIND, 6000)
        for (m in 0 until 12) {
            val d = Generation.day(s, null, m)
            for (h in d.load.indices) assertEquals(d.load[h] + d.charging[h] + d.surplus[h], d.sources.values.sumOf { it[h] } + d.gap[h], 1.0)
        }
        assertTrue(Generation.day(s, null, 0).details.getValue(Source.WIND).containsKey(PlantType.OFFSHORE.label))
        assertTrue("Ohne Überlandnetz zählt die Ferne nicht", AdequacyCheck.all(s)[0].renewable < AdequacyCheck.all(s.copy(plants = s.plants.map { it.copy(stationId = uw.id) }))[0].renewable)
    }
}
