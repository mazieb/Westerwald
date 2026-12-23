package io.github.mazieb.westerwald.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationTest {
    private val fresh = GameEngine.start(TestLevels.goldhausen())
    private val uw = fresh.stations.first { it.kind == StationKind.SUBSTATION }
    private val ons = fresh.stations.first { it.kind == StationKind.SECONDARY }
    private fun with(vararg p: Pair<PlantType, Int>) =
        fresh.copy(plants = p.mapIndexed { i, (t, kw) -> Plant(9000 + i, t, uw.id, kw, uw.x, uw.y) })

    private fun SupplyProfile.of(s: Source) = sources.getValue(s)

    @Test fun everyHourBalances() {
        val mix = with(PlantType.WIND to 21_000, PlantType.SOLAR to 20_000, PlantType.BATTERY to 3_000, PlantType.GAS to 4_000, PlantType.SEASONAL to 2_000, PlantType.HYDRO to 1_000)
            .copy(trendKw = mapOf(Trend.PV to mapOf(ons.id to 400.0), Trend.HOME_STORAGE to mapOf(ons.id to 100.0)))
        val profiles = listOf(fresh, mix).flatMap { s -> listOf(null, ons.id).flatMap { scope -> (0 until 12).map { Generation.day(s, scope, it) } + Generation.year(s, scope) } }
        for (p in profiles) for (i in p.load.indices) {
            val supplied = p.sources.values.sumOf { it[i] }
            assertEquals(p.load[i] + p.charging[i] + p.surplus[i], supplied + p.gap[i], 1e-6)
            assertTrue(p.sources.values.all { it[i] >= 0 } && p.gap[i] >= 0)
            for ((src, v) in p.sources) assertEquals("$src", v[i], p.details.getValue(src).values.sumOf { it[i] }, 1e-6)
        }
    }

    /** Der Verlauf am Trafo muss zu dem passen, was das Spiel im selben Monat rechnet. */
    @Test fun trafoLoadMatchesTheGame() {
        val r = GameEngine.endMonth(fresh, kotlin.random.Random(1)).report
        for (st in listOf(uw, ons)) {
            val d = Generation.day(fresh, if (st == uw) null else st.id, fresh.monthOfYear)
            assertEquals(r.transformerUtilization.getValue(st.id), d.trafo.max() / d.capacityKw, 0.05)
        }
    }

    /** Gleichen Speicher die Last am Trafo aus, gilt trotzdem die Stunde mit dem höchsten Verbrauch als Spitze. */
    @Test fun flatTrafoLoadPeaksWhenDemandPeaks() {
        val d = Generation.day(with(PlantType.PUMPED to 20_000), null, 0)
        assertTrue(d.trafo.max() - d.trafo.min() < 0.1 * d.trafo.max())
        assertEquals(d.load.max(), d.load[d.peakHour], 0.0)
    }

    @Test fun storesAndRooftopsAreListedSeparately() {
        val s = with(PlantType.SOLAR to 20_000, PlantType.BATTERY to 2_000, PlantType.PUMPED to 5_000).copy(trendKw = mapOf(Trend.PV to mapOf(ons.id to 400.0)))
        val d = Generation.day(s, null, 6)
        assertEquals(setOf("Dach-PV", "Solarparks"), d.details.getValue(Source.SOLAR).keys)
        assertTrue(d.details.getValue(Source.STORAGE).keys.containsAll(listOf(PlantType.BATTERY.label, PlantType.PUMPED.label)))
    }

    @Test fun cheapestSourceRunsFirst() {
        val s = with(PlantType.HYDRO to 2_000, PlantType.GAS to 50_000)
        val d = Generation.day(s, null, 0)
        assertTrue(d.of(Source.STEADY).all { it > 0 })
        val gasIsCheaper = GameEngine.marginalCost(s, PlantType.GAS) < Economy.importPrice(s)
        assertEquals(0.0, d.of(if (gasIsCheaper) Source.GRID else Source.FOSSIL).sum(), 1e-6)
    }

    @Test fun solarOnlyByDayAndStorageInTheEvening() {
        val d = Generation.day(with(PlantType.SOLAR to 30_000, PlantType.BATTERY to 5_000), null, 6)
        assertEquals(0.0, d.of(Source.SOLAR)[0], 0.0)
        assertTrue(d.of(Source.SOLAR)[12] > 0)
        assertTrue(d.of(Source.STORAGE).sum() > 0 && d.charging.sum() > 0)
        assertTrue(d.load.indices.none { d.of(Source.STORAGE)[it] > 1 && d.charging[it] > 1 })
    }

    @Test fun gridFaultLeavesAGap() {
        val s = fresh.copy(stations = fresh.stations.map { if (it.kind == StationKind.INFEED) it.copy(outageMonthsLeft = 1) else it })
        val d = Generation.day(s, null, 0)
        assertEquals(0.0, d.of(Source.GRID).sum(), 0.0)
        assertTrue(d.gap.max() > 0)
        assertEquals(0.0, Generation.day(fresh, null, 0).gap.max(), 1e-6)
    }

    @Test fun aZoneLivesFromRooftopsAndTheGrid() {
        val s = with(PlantType.WIND to 21_000).copy(trendKw = mapOf(Trend.PV to mapOf(ons.id to 300.0)))
        val d = Generation.day(s, ons.id, 6)
        assertEquals(0.0, d.of(Source.WIND).sum(), 0.0)
        assertTrue(d.of(Source.SOLAR).max() > 0 && d.of(Source.GRID).max() > 0)
    }
}
