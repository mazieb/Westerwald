package io.github.mazieb.westerwald.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutagesTest {
    private val fresh = GameEngine.start(TestLevels.goldhausen())
    private val infeed = fresh.stations.first { it.kind == StationKind.INFEED }
    private val uw = fresh.stations.first { it.kind == StationKind.SUBSTATION }
    private val ons = fresh.stations.first { it.kind == StationKind.SECONDARY }

    private val calm = object : Random() {
        override fun nextBits(bitCount: Int) = 0x7fffffff.shr(31 - bitCount)
        override fun nextDouble() = 0.999
        override fun nextInt(from: Int, until: Int) = from
    }

    private fun play(s: GameState) = GameEngine.endMonth(s, calm)

    private fun gridFault(s: GameState = fresh) =
        play(s.copy(stations = s.stations.map { if (it.id == infeed.id) it.copy(outageMonthsLeft = 1) else it }))

    @Test fun noOutageWithoutMissingPower() {
        val r = play(fresh)
        assertEquals(r.report.demandKw, r.report.servedKw)
        assertTrue(Outages.analyze(r.state, r.report).isEmpty())
    }

    @Test fun gridFaultIsExplainedAfterItIsOver() {
        val r = gridFault(fresh.copy(budgetMio = 500.0))
        assertEquals("Die Störung ist im Spielstand schon vorbei", 0, r.state.station(infeed.id)!!.outageMonthsLeft)
        val o = Outages.analyze(r.state, r.report).single()
        assertEquals(OutageCause.GRID_FAULT, o.cause)
        assertEquals("Alles Fehlende ist erfasst", r.report.unservedKw, o.missingKw)
        assertTrue(o.fixes.isNotEmpty())
        val advice = Advisor.advise(r.state, r.report)
        assertEquals(1, advice.count { it.kind == AdviceKind.BLACKOUT })
        assertTrue(advice.first().text.contains("Überlandnetz war gestört"))
        // Jeder Vorschlag schließt die Lücke bei der nächsten Störung.
        for (f in o.fixes) {
            var s = (GameEngine.place(r.state, f.order) as PlaceResult.Placed).state
            repeat(s.projects.single().monthsLeft) { s = play(s).state }
            val again = gridFault(s.copy(month = r.state.month)).report
            assertTrue("${f.label}: ${again.unservedKw}", again.unservedKw < 0.1 * o.missingKw)
        }
    }

    @Test fun anOutageDoesNotCountAsIndependence() {
        val normal = play(fresh).report.metrics.autarky
        val fault = gridFault().report.metrics.autarky
        assertEquals(normal, fault, 0.02)
    }

    @Test fun brokenLineIsNamedEvenWhenRepaired() {
        val hv = fresh.lines.filter { it.voltage == Voltage.HV }
        for (left in listOf(1, 3)) {
            val r = play(fresh.copy(lines = fresh.lines.map { if (it in hv) it.copy(outageMonthsLeft = left) else it }))
            val o = Outages.analyze(r.state, r.report).single()
            assertEquals(OutageCause.BROKEN, o.cause)
            assertTrue(o.lineId in hv.map { it.id })
            assertEquals(left == 1, o.advice.contains("Inzwischen"))
        }
    }

    @Test fun smallTrafosAreSeparateOutages() {
        val r = play(fresh.copy(stations = fresh.stations.map { if (it.id == ons.id) it.copy(transformerKw = 10) else it }))
        val o = Outages.analyze(r.state, r.report).single()
        assertEquals(OutageCause.FULL, o.cause)
        assertEquals(ons.id, o.causeStationId)
        assertEquals(listOf(ons.id), o.stationIds)
        assertTrue(o.fixes.first().order is BuildOrder.UpgradeTransformer)
    }

    @Test fun fullLinesFarAwayAreFound() {
        // Die Leitungen am Umspannwerk sind zu schwach, die betroffenen Orte liegen auch weiter hinten.
        val first = fresh.lines.filter { it.voltage == Voltage.MV && (it.from == uw.id || it.to == uw.id) }.map { it.id }
        val r = play(fresh.copy(lines = fresh.lines.map { if (it.id in first) it.copy(capacityKw = 200) else it }))
        val list = Outages.analyze(r.state, r.report)
        assertTrue(list.isNotEmpty())
        assertTrue(list.all { it.cause == OutageCause.FULL && it.lineId in first })
        assertEquals(r.report.unservedKw, list.sumOf { it.missingKw })
    }

    @Test fun fullGridConnectionIsNamed() {
        val r = play(fresh.copy(stations = fresh.stations.map { if (it.id == infeed.id) it.copy(transformerKw = 2_000) else it }))
        val o = Outages.analyze(r.state, r.report).single()
        assertEquals(OutageCause.FULL, o.cause)
        assertEquals(infeed.id, o.causeStationId)
    }
}
