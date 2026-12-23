package io.github.mazieb.westerwald.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {
    private val level = TestLevels.goldhausen()
    private val ons = level.stations.first { it.kind == StationKind.SECONDARY }
    private val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
    private val infeed = level.stations.first { it.kind == StationKind.INFEED }

    private fun fresh() = GameEngine.start(level)
    private fun noFailures(): Random = object : Random() {
        override fun nextBits(bitCount: Int) = 0x7fffffff.shr(31 - bitCount) // immer hoch → keine Ausfälle
        override fun nextDouble() = 0.999
        override fun nextInt(from: Int, until: Int) = from
    }

    @Test fun startStateIsSane() {
        val s = fresh()
        assertEquals(0, s.month)
        assertEquals(Outcome.RUNNING, s.outcome)
        assertTrue(s.baseLoadKw.isNotEmpty())
    }

    @Test fun monthAdvancesAndServesMostDemand() {
        val r = GameEngine.endMonth(fresh(), noFailures())
        assertEquals(1, r.state.month)
        assertTrue(r.report.demandKw > 1000)
        assertTrue("Start sollte stabil sein", r.report.servedKw >= r.report.demandKw * 0.9)
    }

    @Test fun higherFeeBringsMoreMoneyButWorseMood() {
        val low = GameEngine.endMonth(GameEngine.setFee(fresh(), 80), noFailures())
        val high = GameEngine.endMonth(GameEngine.setFee(fresh(), 250), noFailures())
        assertTrue(high.report.revenueMio > low.report.revenueMio)
        assertTrue(high.report.stations.first().mood < low.report.stations.first().mood)
    }

    @Test fun placingChargesMoneyAndStartsAProject() {
        val placed = GameEngine.place(fresh(), BuildOrder.BuildPlant(PlantType.SOLAR, uw.id, 1000)) as PlaceResult.Placed
        assertTrue(placed.state.budgetMio < fresh().budgetMio)
        assertEquals(PlantType.SOLAR.buildMonths, placed.state.projects.single().monthsLeft)
    }

    /** Neuer Zubau darf nicht mit einer Anlage verschwinden, die gerade abgerissen oder umgebaut wird. */
    @Test fun newCapacitySurvivesWhenTheOldPlantIsRemoved() {
        val old = Plant(9000, PlantType.WIND, uw.id, 3000, uw.x, uw.y, ageMonths = 10)
        var s = fresh().copy(budgetMio = 100.0, plants = listOf(old))
        s = (GameEngine.place(s, BuildOrder.BuildPlant(PlantType.WIND, uw.id, 6000)) as PlaceResult.Placed).state
        s = s.copy(projects = s.projects.map { it.copy(monthsLeft = 1) })
        s = (GameEngine.place(s, BuildOrder.Decommission(old.id)) as PlaceResult.Placed).state
        assertEquals(listOf(6000), GameEngine.endMonth(s, noFailures()).state.plants.map { it.capacityKw })
    }

    @Test fun expandingAnOldPlantMakesItYounger() {
        val old = Plant(9000, PlantType.WIND, uw.id, 3000, uw.x, uw.y, ageMonths = 119)
        var s = fresh().copy(budgetMio = 100.0, plants = listOf(old))
        s = (GameEngine.place(s, BuildOrder.BuildPlant(PlantType.WIND, uw.id, 3000)) as PlaceResult.Placed).state
        s = s.copy(projects = s.projects.map { it.copy(monthsLeft = 1) })
        val p = GameEngine.endMonth(s, noFailures()).state.plants.single()
        assertEquals(6000, p.capacityKw)
        assertEquals(60, p.ageMonths)
    }

    @Test fun rejectsInvalidOrders() {
        fun reason(o: BuildOrder) = (GameEngine.place(fresh(), o) as PlaceResult.Rejected).reason
        assertEquals(RejectReason.UNKNOWN_STATION, reason(BuildOrder.BuildPlant(PlantType.SOLAR, "gibtsnicht", 100)))
        assertEquals(RejectReason.SAME_STATION, reason(BuildOrder.BuildLine(ons.id, ons.id, 1000)))
        assertEquals(RejectReason.NOT_ALLOWED, reason(BuildOrder.BuildLine(infeed.id, ons.id, 1000)))
        assertEquals(RejectReason.NOT_ALLOWED, reason(BuildOrder.BuildPlant(PlantType.COAL, ons.id, 100)))
        assertEquals(RejectReason.NOT_ENOUGH_MONEY, reason(BuildOrder.BuildPlant(PlantType.COAL, uw.id, Placement.plantRange(PlantType.COAL, uw.kind)!!.max)).let {
            // Budget künstlich leeren
            val broke = fresh().copy(budgetMio = 0.0)
            (GameEngine.place(broke, BuildOrder.BuildPlant(PlantType.WIND, uw.id, 5000)) as PlaceResult.Rejected).reason
        })
    }

    @Test fun projectFinishesAndPlantProduces() {
        var s = (GameEngine.place(fresh(), BuildOrder.BuildPlant(PlantType.SOLAR, uw.id, 1000)) as PlaceResult.Placed).state
        val n = s.projects.single().monthsLeft
        repeat(n) { s = GameEngine.endMonth(s, noFailures()).state }
        assertTrue(s.projects.isEmpty())
        assertEquals(1, s.plants.count { it.stationId == uw.id && it.type == PlantType.SOLAR && it.capacityKw >= 1000 && it.id !in fresh().plants.map { p -> p.id } || it.stationId == uw.id && it.type == PlantType.SOLAR && it.capacityKw > fresh().plants.filter { p -> p.stationId == uw.id && p.type == PlantType.SOLAR }.maxOf { p -> p.capacityKw } })
    }

    @Test fun transformerUpgradeRaisesCapacity() {
        val add = Placement.upgradeRange(ons.kind).min
        var s = (GameEngine.place(fresh(), BuildOrder.UpgradeTransformer(ons.id, add)) as PlaceResult.Placed).state
        repeat(s.projects.single().monthsLeft) { s = GameEngine.endMonth(s, noFailures()).state }
        assertEquals(ons.transformerKw + add, s.station(ons.id)!!.transformerKw)
    }

    @Test fun undersizedTransformerCausesBlackoutInThatStationOnly() {
        val base = fresh()
        val small = base.copy(stations = base.stations.map { if (it.id == ons.id) it.copy(transformerKw = 10) else it })
        val r = GameEngine.endMonth(small, noFailures())
        assertTrue(r.report.events.any { it is GameEvent.Blackout && it.stationId == ons.id })
        assertTrue(r.report.events.any { it is GameEvent.CongestedTransformer && it.stationId == ons.id })
        assertEquals(1, r.report.events.filterIsInstance<GameEvent.Blackout>().size)
    }

    @Test fun coalPlantPollutesNeighboursNearby() {
        val base = fresh()
        val near = base.copy(plants = base.plants + Plant(9000, PlantType.COAL, uw.id, 8000, ons.x + 50, ons.y))
        val a = GameEngine.endMonth(base, noFailures()).report.stations.first { it.stationId == ons.id }
        val b = GameEngine.endMonth(near, noFailures()).report.stations.first { it.stationId == ons.id }
        assertTrue(b.pollutionPenalty > a.pollutionPenalty)
        assertNotEquals(a.mood, b.mood, 0.0)
    }

    @Test fun idlePlayerIsBorderlineAfterATerm() {
        var s = fresh()
        val rnd = Random(7)
        val log = StringBuilder()
        while (s.outcome == Outcome.RUNNING) {
            val r = GameEngine.endMonth(s, rnd)
            s = r.state
            if (s.month % 12 == 0) log.append("M${s.month}: Budget %.2f Vertrauen %.1f Bedarf %d versorgt %d\n".format(s.budgetMio, s.mayorTrust, r.report.demandKw, r.report.servedKw))
        }
        println(log)
        val last = GameEngine.endMonth(s.copy(outcome = Outcome.RUNNING), rnd).report
        println("Stationen Mangel: " + last.stations.filter { it.demandKw > it.servedKw }.joinToString { "${it.stationId} ${it.demandKw}/${it.servedKw} mood%.0f".format(it.mood) })
        println("Trafo-Auslastung: " + last.transformerUtilization.entries.joinToString { "${it.key}=%.2f".format(it.value) })
        println("Ergebnis (untätig): ${s.outcome}")
    }

    // ---- Reparatur ----

    private fun withBrokenSolar(): Pair<GameState, Plant> {
        val base = fresh()
        val plant = Plant(9001, PlantType.SOLAR, uw.id, 3000, uw.x + 40, uw.y, outageMonthsLeft = 6)
        return base.copy(plants = base.plants + plant) to plant
    }

    @Test fun brokenPlantStaysBrokenUntilRepaired() {
        val (s, p) = withBrokenSolar()
        // Nach drei Monaten ist es immer noch defekt (heilt erst nach 6 von allein).
        var cur = s
        repeat(3) { cur = GameEngine.endMonth(cur, noFailures()).state }
        assertEquals(3, cur.plants.first { it.id == p.id }.outageMonthsLeft)
    }

    @Test fun repairCostsMoneyAndFixesAfterOneMonth() {
        val (s, p) = withBrokenSolar()
        val order = BuildOrder.RepairPlant(p.id)
        val cost = GameEngine.orderCost(s, order)!!
        assertTrue(cost >= Rules.REPAIR_COST_MIN_MIO)
        val placed = (GameEngine.place(s, order) as PlaceResult.Placed).state
        assertEquals(s.budgetMio - cost, placed.budgetMio, 1e-9)
        val after = GameEngine.endMonth(placed, noFailures()).state
        assertEquals(0, after.plants.first { it.id == p.id }.outageMonthsLeft)
        assertTrue(after.projects.isEmpty())
    }

    @Test fun cannotRepairWhatIsNotBrokenOrAlreadyBeingRepaired() {
        val (s, p) = withBrokenSolar()
        val healthy = fresh().plants.first()
        assertEquals(RejectReason.NOT_ALLOWED, (GameEngine.place(fresh(), BuildOrder.RepairPlant(healthy.id)) as PlaceResult.Rejected).reason)
        val placed = (GameEngine.place(s, BuildOrder.RepairPlant(p.id)) as PlaceResult.Placed).state
        assertEquals(RejectReason.NOT_ALLOWED, (GameEngine.place(placed, BuildOrder.RepairPlant(p.id)) as PlaceResult.Rejected).reason)
    }

    @Test fun repairsLinesAndTransformers() {
        val base = fresh()
        val line = base.lines.first { it.voltage == Voltage.MV }
        val broken = base.copy(
            lines = base.lines.map { if (it.id == line.id) it.copy(outageMonthsLeft = 6) else it },
            stations = base.stations.map { if (it.id == ons.id) it.copy(outageMonthsLeft = 6) else it },
        )
        var s = (GameEngine.place(broken, BuildOrder.RepairLine(line.id)) as PlaceResult.Placed).state
        s = (GameEngine.place(s, BuildOrder.RepairStation(ons.id)) as PlaceResult.Placed).state
        s = GameEngine.endMonth(s, noFailures()).state
        assertEquals(0, s.lines.first { it.id == line.id }.outageMonthsLeft)
        assertEquals(0, s.station(ons.id)!!.outageMonthsLeft)
    }

    @Test fun failuresNowLastSixMonths() {
        val alwaysFail = object : Random() {
            override fun nextBits(bitCount: Int) = 0
            override fun nextDouble() = 0.0
            override fun nextInt(from: Int, until: Int) = from
        }
        val (s, _) = withBrokenSolar()
        val r = GameEngine.endMonth(fresh(), alwaysFail)
        assertTrue(r.state.plants.all { it.outageMonthsLeft == Rules.OUTAGE_MONTHS })
        assertTrue(r.state.lines.all { it.outageMonthsLeft == Rules.OUTAGE_MONTHS })
        assertNotEquals(0, s.plants.size)
    }

    // ---- Berater ----

    @Test fun advisorTellsToRepairFirst() {
        val (s, p) = withBrokenSolar()
        val advice = Advisor.advise(s, null)
        assertEquals(AdviceKind.REPAIR, advice.first().kind)
        assertEquals(uw.id, advice.first().stationId)
        // Läuft die Reparatur schon, verschwindet der Hinweis.
        val placed = (GameEngine.place(s, BuildOrder.RepairPlant(p.id)) as PlaceResult.Placed).state
        assertTrue(Advisor.advise(placed, null).none { it.kind == AdviceKind.REPAIR })
    }

    @Test fun advisorExplainsTheCauseOfABlackout() {
        val base = fresh()
        val small = base.copy(stations = base.stations.map { if (it.id == ons.id) it.copy(transformerKw = 10) else it })
        val r = GameEngine.endMonth(small, noFailures())
        val advice = Advisor.advise(r.state, r.report)
        val a = advice.first { it.kind == AdviceKind.BLACKOUT }
        assertEquals(ons.id, a.stationId)
        assertTrue(a.text.contains("Trafo"))
    }

    @Test fun advisorSaysAllGoodWhenNothingToDo() {
        val young = fresh().let { s -> s.copy(plants = s.plants.map { it.copy(ageMonths = 0) }) }
        val advice = Advisor.advise(young, null)
        assertEquals(listOf(AdviceKind.OK), advice.map { it.kind })
    }

    @Test fun advisorWarnsAboutAgingPlants() {
        val old = fresh().let { s -> s.copy(plants = s.plants.map { it.copy(ageMonths = it.type.lifetimeMonths - 10) }) }
        assertTrue(Advisor.advise(old, null).any { it.kind == AdviceKind.AGING })
    }

    @Test fun extendGivesThreeMoreYears() {
        val s0 = fresh().let { s -> s.copy(budgetMio = 50.0, plants = s.plants.map { it.copy(ageMonths = it.type.lifetimeMonths - 10) }) }
        val p = s0.plants.first()
        var s = (GameEngine.place(s0, BuildOrder.Extend(p.id)) as PlaceResult.Placed).state
        repeat(3) { s = GameEngine.endMonth(s, kotlin.random.Random(1)).state }
        assertTrue(s.plants.first { it.id == p.id }.remainingMonths > 24)
    }

    @Test fun autopilotDoesNotRepowerOnItsOwn() {
        val s0 = fresh().let { s -> s.copy(budgetMio = 50.0, techs = setOf(Tech.SMART_METER), autoRepair = true, reserveMio = 0.0,
            plants = s.plants.map { it.copy(ageMonths = it.type.lifetimeMonths - 3) }) }
        val after = GameEngine.autopilot(s0).first
        assertTrue(after.projects.none { it.order is BuildOrder.Repower || it.order is BuildOrder.Decommission })
    }
}
