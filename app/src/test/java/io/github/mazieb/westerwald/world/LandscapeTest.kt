package io.github.mazieb.westerwald.world

import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.TestLevels
import io.github.mazieb.westerwald.game.Trend
import io.github.mazieb.westerwald.ui.MapTransform
import io.github.mazieb.westerwald.ui.Relief
import io.github.mazieb.westerwald.ui.hitStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeTest {
    private val level = TestLevels.goldhausenWithTerrain()
    private val terrain = level.map.terrain!!
    private val start = GameEngine.start(level)
    private val uw = start.stations.first { it.kind == StationKind.SUBSTATION }
    private fun with(vararg p: Pair<PlantType, Int>): GameState =
        start.copy(plants = start.plants + p.mapIndexed { i, (t, kw) -> Plant(900 + i, t, uw.id, kw, uw.x + 60, uw.y) })
    private fun land(s: GameState, known: Map<Int, Spot> = emptyMap()) = Landscape(s, level.map, terrain, known)
    private fun Landscape.site(id: Int) = sites.single { it.plant.id == id }

    @Test fun terrainHasHillsAndForest() {
        val all = (-45..45).flatMap { i -> (-40..40).map { j -> i * 100.0 to j * 100.0 } }
        val h = all.map { (x, y) -> terrain.height(x, y) }
        assertTrue("${h.min()} bis ${h.max()}", h.min() >= 0f && h.max() in 200f..260f)
        assertTrue(all.count { (x, y) -> terrain.cover(x, y) == 'f' } > all.size / 5)
    }

    @Test fun coalAndGasSpoilTheirSurroundings() {
        val clean = land(start)
        assertEquals(0.0, clean.blight(0.0, 0.0), 0.0)
        assertEquals(0.0, clean.haze, 0.0)
        val coal = land(with(PlantType.COAL to 20_000))
        val at = coal.site(900).main
        assertTrue(coal.blight(at.x, at.y) > 0.5)
        assertTrue(coal.blight(at.x + 600, at.y) < coal.blight(at.x, at.y))
        assertEquals(0.0, coal.blight(at.x + 3_000, at.y), 0.0)
        val gas = land(with(PlantType.GAS to 20_000))
        assertTrue(gas.haze in 0.01..coal.haze)
        assertEquals(0.0, land(with(PlantType.WIND to 20_000, PlantType.BIOGAS to 5_000)).haze, 0.0)
    }

    @Test fun windStandsOnHillsAndGrowsWithoutMoving() {
        val small = land(with(PlantType.WIND to 6_000)).site(900)
        val large = land(with(PlantType.WIND to 21_000)).site(900)
        assertEquals(2, small.spots.size)
        assertEquals(7, large.spots.size)
        assertEquals(small.spots, large.spots.take(2))
        assertTrue(small.spots.all { terrain.height(it.x, it.y) > terrain.height(uw.x, uw.y) + 30 })
    }

    @Test fun plantsKeepTheirPlaceWhenAnotherIsRemoved() {
        val both = with(PlantType.BATTERY to 5_000, PlantType.BIOGAS to 2_000)
        val before = land(both)
        val known = before.sites.associate { it.plant.id to it.main }
        val after = land(both.copy(plants = both.plants.filter { it.id != 900 }), known)
        assertEquals(before.site(901).main, after.site(901).main)
    }

    @Test fun roofsFollowThePolicy() {
        val st = start.stations.first { it.kind == StationKind.SECONDARY }
        assertEquals(0.0, land(start.copy(trendKw = emptyMap())).zone(st.id).solar, 0.0)
        val kw = start.baseLoadKw.getValue(st.id).values.sum() * Trend.PV.cap
        val z = land(start.copy(trendKw = mapOf(Trend.PV to mapOf(st.id to kw)))).zone(st.id)
        assertEquals(1.0, z.solar, 1e-6)
        assertEquals(0.0, z.heatPump, 0.0)
    }

    @Test fun tiltedViewStaysTouchable() {
        val t = MapTransform(720f, 1000f, 0.0, 0.0, 0.4f, 0.62f, Relief { x, y -> terrain.height(x, y) * 1.7f }).centeredOn(300.0, 200.0)
        assertEquals(500f, t.screenY(300.0, 200.0), 0.01f)
        for (s in start.stations) assertEquals(s, hitStation(listOf(s), t, t.screenX(s.x), t.screenY(s.x, s.y), 1f))
        // Der Punkt unter den Fingern bleibt beim Zoomen dort.
        val z = t.gesture(200f, 300f, 0f, 0f, 1.5f, 0.01f, 10f)
        assertEquals(t.worldY(300f), z.worldY(300f), 1e-3)
    }
}
