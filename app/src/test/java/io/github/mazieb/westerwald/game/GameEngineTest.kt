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

    @Test fun placingChargesMoneyAndShoddyIsFasterButRiskier() {
        val order = BuildOrder.BuildPlant(PlantType.SOLAR, ons.id, 100)
        val normal = GameEngine.place(fresh(), order, Quality.SOLID) as PlaceResult.Placed
        val shoddy = GameEngine.place(fresh(), order, Quality.SHODDY) as PlaceResult.Placed
        assertTrue(normal.state.budgetMio < fresh().budgetMio)
        assertTrue(shoddy.state.projects.single().monthsLeft < normal.state.projects.single().monthsLeft)
        assertTrue(GameEngine.failureRisk(true, Quality.SHODDY) > GameEngine.failureRisk(true, Quality.SOLID))
    }

    @Test fun rejectsInvalidOrders() {
        fun reason(o: BuildOrder) = (GameEngine.place(fresh(), o, Quality.SOLID) as PlaceResult.Rejected).reason
        assertEquals(RejectReason.UNKNOWN_STATION, reason(BuildOrder.BuildPlant(PlantType.SOLAR, "gibtsnicht", 100)))
        assertEquals(RejectReason.SAME_STATION, reason(BuildOrder.BuildLine(ons.id, ons.id, 1000)))
        assertEquals(RejectReason.NOT_ALLOWED, reason(BuildOrder.BuildLine(infeed.id, ons.id, 1000)))
        assertEquals(RejectReason.NOT_ALLOWED, reason(BuildOrder.BuildPlant(PlantType.COAL, ons.id, 100)))
        assertEquals(RejectReason.NOT_ENOUGH_MONEY, reason(BuildOrder.BuildPlant(PlantType.COAL, uw.id, Placement.plantRange(PlantType.COAL, uw.kind)!!.max)).let {
            // Budget künstlich leeren
            val broke = fresh().copy(budgetMio = 0.0)
            (GameEngine.place(broke, BuildOrder.BuildPlant(PlantType.WIND, uw.id, 5000), Quality.SOLID) as PlaceResult.Rejected).reason
        })
    }

    @Test fun projectFinishesAndPlantProduces() {
        var s = (GameEngine.place(fresh(), BuildOrder.BuildPlant(PlantType.SOLAR, ons.id, 150), Quality.SOLID) as PlaceResult.Placed).state
        val n = s.projects.single().monthsLeft
        repeat(n) { s = GameEngine.endMonth(s, noFailures()).state }
        assertTrue(s.projects.isEmpty())
        assertEquals(1, s.plants.count { it.stationId == ons.id && it.type == PlantType.SOLAR })
    }

    @Test fun transformerUpgradeRaisesCapacity() {
        val add = Placement.upgradeRange(ons.kind).min
        var s = (GameEngine.place(fresh(), BuildOrder.UpgradeTransformer(ons.id, add), Quality.SOLID) as PlaceResult.Placed).state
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
        val near = base.copy(plants = base.plants + Plant(9000, PlantType.COAL, uw.id, 8000, ons.x + 50, ons.y, quality = Quality.SOLID))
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
}
