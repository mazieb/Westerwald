package io.github.mazieb.westerwald.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesTest {
    private val level = TestLevels.goldhausen()
    private fun fresh() = GameEngine.start(level)
    private val ons = level.stations.first { it.kind == StationKind.SECONDARY }
    private val names = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez")

    @Test fun eveningPeakAndNightValley() {
        val d = Profiles.day(fresh(), ons.id, 0)
        assertEquals(24, d.load.size)
        assertTrue(d.peakHour in 17..21)
        assertTrue(d.load[3] < d.load[19] * 0.5)
    }

    @Test fun loadPeakMatchesTheGamesMonthlyPeak() {
        val s = fresh()
        val d = Profiles.day(s, ons.id, s.monthOfYear)
        val engine = GameEngine.stationLoadKw(s, ons.id)
        assertEquals(engine, d.load.max(), engine * 0.02)
    }

    @Test fun solarOnlyAtDayAndStrongerInSummer() {
        val s = fresh().copy(trendKw = mapOf(Trend.PV to mapOf(ons.id to 400.0)))
        val summer = Profiles.day(s, ons.id, 6)
        val winter = Profiles.day(s, ons.id, 0)
        assertEquals(0.0, summer.solar[0], 0.0)
        assertTrue(summer.solar[12] > 0)
        assertTrue(summer.solar[12] > winter.solar[12] * 2)
        assertTrue(summer.solar.count { it > 0 } > winter.solar.count { it > 0 })
        // Spät am Abend hilft PV nicht mehr
        assertEquals(summer.load[22], summer.net[22], 1e-9)
        assertTrue(summer.solar[19] < summer.solar[12] * 0.3)
    }

    @Test fun summerBackflowAndWinterPeak() {
        val s = fresh().copy(trendKw = mapOf(Trend.PV to mapOf(ons.id to (fresh().baseLoadKw.getValue(ons.id).values.sum() * 1.0))))
        val year = Profiles.season(s, ons.id)
        assertTrue(year.minNet[6] < year.minNet[0])
        assertTrue(year.peakNet[0] > year.peakNet[6])
    }

    @Test fun batteryCutsEveningPeakAndChargesAtNoon() {
        val s0 = fresh().copy(trendKw = mapOf(Trend.PV to mapOf(ons.id to 300.0)))
        val s1 = s0.copy(plants = s0.plants + Plant(9001, PlantType.BATTERY, ons.id, 200, ons.x, ons.y))
        val a = Profiles.day(s0, ons.id, 6)
        val b = Profiles.day(s1, ons.id, 6)
        assertTrue(b.net[19] < a.net[19])
        assertTrue(b.net[12] > a.net[12])
        assertTrue(b.storage[19] > 0 && b.storage[12] < 0)
    }

    @Test fun wholeNetworkUsesSubstationCapacity() {
        val s = fresh()
        val d = Profiles.day(s, null, 0)
        assertEquals(s.stations.filter { it.kind == StationKind.SUBSTATION }.sumOf { it.transformerKw }.toDouble(), d.capacityKw, 0.0)
        assertTrue(d.peakNet > 0)
    }

    @Test fun seasonHasTwelveMonthsAndFindsOverload() {
        val s = fresh()
        val small = s.copy(stations = s.stations.map { if (it.id == ons.id) it.copy(transformerKw = 50) else it })
        val year = Profiles.season(small, ons.id)
        assertEquals(12, year.peakNet.size)
        assertTrue(year.overloadMonths.isNotEmpty())
        assertTrue(year.peakHour.all { it in 0..23 })
    }

    @Test fun monthsTextMergesRuns() {
        assertEquals("Nov–Feb", Profiles.monthsText(listOf(0, 1, 10, 11), names))
        assertEquals("Jun", Profiles.monthsText(listOf(5), names))
        assertEquals("Jan, Jun", Profiles.monthsText(listOf(0, 5), names))
        assertEquals("ganzjährig", Profiles.monthsText((0..11).toList(), names))
    }

    @Test fun bottlenecksCarryTheirCriticalTime() {
        val s0 = fresh()
        val small = s0.copy(stations = s0.stations.map { if (it.id == ons.id) it.copy(transformerKw = 50) else it })
        val b = Bottlenecks.analyze(small, null).first { it.stationId == ons.id }
        assertTrue(b.criticalMonths.isNotEmpty())
        assertTrue(b.criticalHour in 0..23)
    }
}
