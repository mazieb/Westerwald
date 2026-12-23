package io.github.mazieb.westerwald.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdequacyTest {
    private val fresh = GameEngine.start(TestLevels.goldhausen())
    private val uw = fresh.stations.first { it.kind == StationKind.SUBSTATION }
    private fun with(vararg p: Pair<PlantType, Int>) =
        fresh.copy(plants = p.mapIndexed { i, (t, kw) -> Plant(9000 + i, t, uw.id, kw, uw.x, uw.y) })
    private fun check(s: GameState, h: Horizon) = AdequacyCheck.all(s).single { it.horizon == h }

    @Test fun sharesAddUpToTheNeed() {
        for (s in listOf(fresh, with(PlantType.WIND to 21_000, PlantType.BATTERY to 3_000, PlantType.GAS to 2_000, PlantType.SEASONAL to 2_000)))
            for (a in AdequacyCheck.all(s)) {
                assertEquals(a.need, a.plants + a.renewable + a.storage + a.grid + a.gap, 1e-3)
                assertEquals(a.covered, a.addKw == null)
            }
    }

    @Test fun batteriesHelpForHoursButNotForDays() {
        val s = with(PlantType.BATTERY to 20_000)
        assertTrue(check(s, Horizon.SHORT).covered)
        val lull = check(s, Horizon.MEDIUM)
        assertTrue(!lull.covered && lull.storage < 0.3 * lull.need)
    }

    @Test fun suggestedSizeClosesTheGap() {
        for (h in Horizon.entries) {
            val a = check(with(), h)
            val fixed = check(with(a.addType to a.addKw!!), h)
            assertTrue("$h: ${a.ownGap} -> ${fixed.ownGap}", fixed.ownGap < 0.25 * a.ownGap)
        }
    }

    @Test fun seasonalStorageNeedsSurplus() {
        assertEquals(0.0, check(with(PlantType.SEASONAL to 5_000), Horizon.LONG).storageUse!!, 0.0)
        val rich = check(with(PlantType.SEASONAL to 5_000, PlantType.SOLAR to 60_000, PlantType.WIND to 40_000), Horizon.LONG)
        assertTrue(rich.surplusKwh > 0 && rich.storageUse!! > 0)
        assertNull(check(with(PlantType.GAS to 5_000), Horizon.LONG).storageUse)
        assertNotNull(check(with(PlantType.BATTERY to 5_000), Horizon.SHORT).storageUse)
    }

    @Test fun gridOutageDoesNotChangeThePlan() {
        val s = fresh.copy(stations = fresh.stations.map { it.copy(outageMonthsLeft = 1) })
        assertEquals(AdequacyCheck.all(fresh), AdequacyCheck.all(s))
    }
}
