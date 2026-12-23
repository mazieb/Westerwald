package io.github.mazieb.westerwald.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BottleneckTest {
    private val level = TestLevels.goldhausen()
    private fun fresh() = GameEngine.start(level)

    private fun noFailures(): Random = object : Random() {
        override fun nextBits(bitCount: Int) = 0x7fffffff.shr(31 - bitCount)
        override fun nextDouble() = 0.999
        override fun nextInt(from: Int, until: Int) = from
    }

    @Test fun upgradeLineAddsCapacityAfterBuildTime() {
        val line = fresh().lines.first { it.voltage == Voltage.MV }
        val order = BuildOrder.UpgradeLine(line.id, 1000)
        val s0 = fresh().copy(budgetMio = 20.0)
        val cost = GameEngine.orderCost(s0, order)!!
        assertTrue(cost > 0)
        val newLineCost = GameEngine.orderCost(s0, BuildOrder.BuildLine(line.from, line.to, 1000))!!
        assertTrue("Verstärken ist günstiger als neu bauen", cost < newLineCost)
        var s = (GameEngine.place(s0, order) as PlaceResult.Placed).state
        assertEquals(20.0 - cost, s.budgetMio, 1e-9)
        val months = s.projects.single().monthsLeft
        repeat(months) { s = GameEngine.endMonth(s, noFailures()).state }
        assertEquals(line.capacityKw + 1000, s.lines.first { it.id == line.id }.capacityKw)
    }

    @Test fun upgradeLineRejectsNonsense() {
        val s = fresh()
        assertTrue(GameEngine.place(s, BuildOrder.UpgradeLine(-5, 1000)) is PlaceResult.Rejected)
        assertTrue(GameEngine.place(s, BuildOrder.UpgradeLine(s.lines.first().id, 0)) is PlaceResult.Rejected)
    }

    @Test fun findsFullLinesAndTrafosWithPlacableFixes() {
        var s = fresh().copy(budgetMio = 50.0)
        var rep: MonthReport? = null
        val rnd = noFailures()
        repeat(40) { val r = GameEngine.endMonth(s, rnd); s = r.state; rep = r.report }
        val list = Bottlenecks.analyze(s, rep)
        assertTrue("Engpässe gefunden: ${list.size}", list.isNotEmpty())
        assertTrue(list.zipWithNext().all { (a, b) -> a.severity >= b.severity })
        val fixes = list.flatMap { it.fixes }
        assertTrue(fixes.isNotEmpty())
        for (f in fixes) {
            val result = GameEngine.place(s, f.order)
            assertTrue("${f.label} -> $result", result is PlaceResult.Placed)
        }
        // Trafos bieten Batterie und Solar an, Leitungen nur Verstärkung
        list.filter { it.kind == BottleneckKind.LINE }.forEach { b -> assertTrue(b.fixes.all { it.order is BuildOrder.UpgradeLine }) }
        assertTrue(list.filter { it.kind == BottleneckKind.TRAFO }.any { b -> b.fixes.any { (it.order as? BuildOrder.BuildPlant)?.type == PlantType.BATTERY } })
    }

    @Test fun linesAreDoubledAndListedOnlyOnce() {
        val s = fresh().copy(budgetMio = 500.0)
        val l = s.lines.first { it.voltage == Voltage.MV }
        val report = GameEngine.endMonth(s, noFailures()).report.copy(lineUtilization = s.lines.associate { it.id to if (it.id == l.id) 1.0 else 0.1 })
        val list = Bottlenecks.analyze(s, report)
        val fix = list.first { it.lineId == l.id }.fixes.single()
        assertEquals(BuildOrder.UpgradeLine(l.id, l.capacityKw), fix.order)
        val picks = Bottlenecks.criticalUpgrades(s, list)
        assertTrue(fix in picks)
        assertTrue(Advisor.advise(s, report).any { it.bottlenecks && "Flasch" in it.text })
        // Auch neben mehreren Reparaturen bleibt der Hinweis stehen.
        val down = s.copy(stations = s.stations.map { if (it.kind == StationKind.SECONDARY && it.id != l.from && it.id != l.to) it.copy(outageMonthsLeft = 1) else it })
        assertTrue(Advisor.advise(down, report, max = 2).any { it.bottlenecks })
        var after = s
        for (p in picks) after = (GameEngine.place(after, p.order) as PlaceResult.Placed).state
        assertEquals(picks.size, after.projects.size)
        assertTrue(Bottlenecks.criticalUpgrades(after, Bottlenecks.analyze(after, report)).isEmpty())
    }

    @Test fun brokenPartsComeFirst() {
        val s0 = fresh()
        val l = s0.lines.first()
        val s = s0.copy(lines = s0.lines.map { if (it.id == l.id) it.copy(outageMonthsLeft = 3) else it })
        val list = Bottlenecks.analyze(s, null)
        assertEquals(l.id, list.first().lineId)
        assertTrue(list.first().broken)
    }
}

class NextRoundTest {
    private val level = TestLevels.goldhausen()

    @Test fun reelectionStartsTheNextRound() {
        val won = GameEngine.start(level).copy(outcome = Outcome.REELECTED, month = 48, termMonths = 48, mayorTrust = 90.0, budgetMio = 5.0)
        val next = GameEngine.nextTerm(won, Scenario.CRISIS)
        assertEquals(Outcome.RUNNING, next.outcome)
        assertEquals(2, next.round)
        assertEquals(96, next.termMonths)
        assertEquals(8.0, next.budgetMio, 1e-9)
        assertEquals(65.0, next.mayorTrust, 1e-9)
        assertTrue(next.news.last().title.contains("Runde 2"))
        // Die neue Runde ändert die Last nicht sprunghaft, bringt aber eine neue Weltlage
        val ons = level.stations.first { it.kind == StationKind.SECONDARY }
        val r1 = GameEngine.stationLoadKw(won.copy(outcome = Outcome.RUNNING), ons.id)
        val r2 = GameEngine.stationLoadKw(next, ons.id)
        assertEquals(r1, r2, 1e-9)
        assertEquals(Scenario.CRISIS, next.scenario)
        // Das Spiel läuft weiter
        val after = GameEngine.endMonth(next, Random(1)).state
        assertEquals(49, after.month)
    }

    @Test fun otherOutcomesDoNotAdvance() {
        val lost = GameEngine.start(level).copy(outcome = Outcome.VOTED_OUT)
        assertEquals(Outcome.VOTED_OUT, GameEngine.nextTerm(lost).outcome)
    }
}
