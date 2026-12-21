package io.github.mazieb.westerwald.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SocietyTest {
    private val level = TestLevels.goldhausen()
    private fun fresh() = GameEngine.start(level)

    private fun run(start: GameState, months: Int, seed: Int = 7, each: (GameState) -> GameState = { it }): GameState {
        var s = start
        val rnd = Random(seed)
        repeat(months) {
            if (s.outcome == Outcome.RUNNING) s = each(GameEngine.endMonth(s, rnd).state)
        }
        return s
    }

    @Test fun levelHasFreeSitesNearStationsAndTheSubstation() {
        val sites = level.sites
        assertTrue("Flächen: ${sites.size}", sites.size >= 20)
        assertTrue(sites.any { level.stations.first { st -> st.id == it.stationId }.kind == StationKind.SUBSTATION })
        assertTrue(sites.any { level.stations.first { st -> st.id == it.stationId }.kind == StationKind.SECONDARY })
        assertEquals(sites.size, sites.map { it.id }.toSet().size)
        for (a in sites) for (b in sites) if (a.id < b.id) assertTrue(kotlin.math.hypot(a.x - b.x, a.y - b.y) >= 47.0)
    }

    @Test fun nothingSettlesInTheFirstMonths() {
        val s = run(fresh().let { GameEngine.setPolicy(GameEngine.setPolicy(it, Trend.HOUSING, 3), Trend.COMMERCE, 3) }, 2)
        assertTrue(s.settlements.isEmpty())
    }

    @Test fun settlementsAppearGrowLoadAndAnnounceThemselves() {
        var s = GameEngine.setPolicy(GameEngine.setPolicy(fresh(), Trend.HOUSING, 3), Trend.COMMERCE, 3)
        val rnd = Random(3)
        var lastNews = emptyList<NewsItem>()
        repeat(36) {
            val r = GameEngine.endMonth(s, rnd)
            s = r.state
            lastNews += r.report.news
        }
        assertTrue("Ansiedlungen: ${s.settlements.size}", s.settlements.size >= 4)
        assertTrue(s.settlements.size <= Society.MAX_SETTLEMENTS)
        val sn = lastNews.filter { it.icon == NewsIcon.HOUSE || it.icon == NewsIcon.SHOP || it.icon == NewsIcon.FACTORY }
        assertTrue(sn.size >= s.settlements.size)
        assertTrue(sn.all { it.text.contains("kW") && it.text.contains("%") })
        // Jede Ansiedlung belegt eine eigene Fläche
        assertEquals(s.settlements.size, s.settlements.map { it.siteId }.toSet().size)
        // Last wirkt auf die Station
        val sett = s.settlements.first { it.kind != SettlementKind.INDUSTRY }
        assertTrue(GameEngine.stationLoadKw(s, sett.stationId) > GameEngine.stationLoadKw(s.copy(settlements = emptyList()), sett.stationId))
    }

    @Test fun industryLoadsTheSubstationAndBringsJobs() {
        val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
        val s0 = fresh()
        val site = s0.sites.first { it.stationId == uw.id }
        val ind = Settlement(1000, SettlementKind.INDUSTRY, "Testwerk", uw.id, site.x, site.y, 600.0, 100, 0, 3, site.id, "weil")
        val s1 = s0.copy(settlements = listOf(ind))
        val season = 1 + Rules.DEMAND_SEASON_AMPLITUDE * Rules.seasonFactor(0)
        assertEquals(GameEngine.externalLoadKw(s0, uw) + 600.0 * season, GameEngine.externalLoadKw(s1, uw), 1e-6)
        val after = GameEngine.endMonth(s1, Random(1)).state
        assertEquals(s0.jobsBase + 100, after.metrics.jobs)
    }

    @Test fun noLandPolicyMeansNoSettlements() {
        val s = run(GameEngine.setPolicy(GameEngine.setPolicy(fresh(), Trend.HOUSING, 0), Trend.COMMERCE, 0), 40)
        assertTrue(s.settlements.isEmpty())
    }

    @Test fun betterConditionsAttractMore() {
        val good = Attractiveness(100.0, 80.0, 80.0, 90.0, 60.0, 80.0)
        val bad = Attractiveness(40.0, 20.0, 0.0, 10.0, 0.0, 30.0)
        val s = fresh()
        for (k in SettlementKind.entries) {
            assertTrue(Society.chance(s, k, good) > Society.chance(s, k, bad))
            assertTrue(Society.chance(s, k, good) <= 0.6)
        }
        assertTrue(good.housing > bad.housing)
    }

    @Test fun climateStartsAtBaselineAndFallsWithRenewables() {
        val s0 = fresh()
        assertTrue(s0.co2BaselineTons > 0)
        val r = GameEngine.endMonth(s0, Random(1))
        assertEquals(0.0, r.report.metrics.co2ReductionPct, 8.0)
        // viel Wind und PV senken CO2 und erhöhen die Autarkie
        val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
        val withWind = s0.copy(plants = s0.plants + Plant(9001, PlantType.WIND, uw.id, 6000, uw.x + 50, uw.y))
        val m = GameEngine.endMonth(withWind, Random(1)).report.metrics
        assertTrue(m.co2ReductionPct > r.report.metrics.co2ReductionPct)
        assertTrue(m.autarky > r.report.metrics.autarky)
        val coal = s0.copy(plants = s0.plants + Plant(9002, PlantType.COAL, uw.id, 6000, uw.x + 50, uw.y))
        assertTrue(GameEngine.endMonth(coal, Random(1)).report.metrics.intensityG > 0)
    }

    @Test fun heatPumpsAndWallboxesPayOff() {
        // Mehr Wärmepumpen und Wallboxen: weniger CO2 aus Heizung/Verkehr, bessere Stimmung, Klimaprämie
        val base = fresh()
        val ons = level.stations.first { it.kind == StationKind.SECONDARY }
        val peak = base.baseLoadKw.getValue(ons.id).values.sum()
        val green = base.copy(trendKw = mapOf(
            Trend.HEAT_PUMP to level.stations.filter { it.kind == StationKind.SECONDARY }.associate { it.id to (base.baseLoadKw[it.id]?.values?.sum() ?: 0.0) * 0.8 },
        ))
        assertTrue(Society.heatTrafficTons(green) < Society.heatTrafficTons(base))
        assertTrue(Society.greenMoodBonus(green, ons.id) > 0.0)
        assertEquals(0.0, Society.greenMoodBonus(base, ons.id), 0.0)
        assertTrue(peak > 0)
    }

    @Test fun angerGrowsWithHighFeesAndCoalAndMeasuresHelp() {
        val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
        val bad = GameEngine.setFee(fresh(), 300).let { it.copy(plants = it.plants + Plant(9003, PlantType.COAL, uw.id, 8000, uw.x + 40, uw.y)) }
        val s = run(bad, 8)
        assertTrue("Wutbürger: ${s.anger}", Society.angryTotal(s) >= 3)
        assertTrue(Society.angryTotal(s) <= AngerCause.entries.size * Society.ANGER_MAX)
        val withCoop = (Society.applyMeasure(s.copy(budgetMio = 5.0), Measure.COOPERATIVE) as PlaceResult.Placed).state
        val t1 = Society.angerTargets(s, 40.0, 40.0, 0.0)
        val t2 = Society.angerTargets(withCoop, 40.0, 40.0, 0.0)
        assertTrue(t2.getValue(AngerCause.POLLUTION) < t1.getValue(AngerCause.POLLUTION))
        assertTrue(t2.getValue(AngerCause.FEE) < t1.getValue(AngerCause.FEE))
    }

    @Test fun measuresCostMoneyAndHaveRules() {
        val s = fresh().copy(anger = mapOf(AngerCause.FEE to 4), budgetMio = 5.0)
        val c = Society.applyMeasure(s, Measure.IMAGE_CAMPAIGN) as PlaceResult.Placed
        assertEquals(5.0 - Measure.IMAGE_CAMPAIGN.costMio, c.state.budgetMio, 1e-9)
        assertEquals(Society.CAMPAIGN_MONTHS, c.state.campaignMonthsLeft)
        assertTrue(Society.applyMeasure(c.state, Measure.IMAGE_CAMPAIGN) is PlaceResult.Rejected)
        val t = Society.applyMeasure(s, Measure.ROUND_TABLE) as PlaceResult.Placed
        assertEquals(2, t.state.anger.getValue(AngerCause.FEE))
        assertTrue(Society.applyMeasure(t.state, Measure.ROUND_TABLE) is PlaceResult.Rejected)
        assertTrue(Society.applyMeasure(s.copy(budgetMio = 0.01), Measure.COOPERATIVE) is PlaceResult.Rejected)
        assertTrue(c.state.news.isNotEmpty())
    }

    @Test fun roundTableNeedsAnAngryCitizen() {
        assertTrue(Society.applyMeasure(fresh().copy(budgetMio = 5.0), Measure.ROUND_TABLE) is PlaceResult.Rejected)
    }

    @Test fun cooperativePaysDividends() {
        val s = fresh().copy(cooperative = true)
        val r = GameEngine.endMonth(s, Random(1)).report
        assertEquals(r.revenueMio * Society.DIVIDEND_FRACTION, r.dividendMio, 1e-9)
    }

    @Test fun gridFaultCanHitTheInfeedAndLocalPowerKeepsLightsOn() {
        val infeed = level.stations.first { it.kind == StationKind.INFEED }
        val s = fresh().copy(stations = fresh().stations.map { if (it.id == infeed.id) it.copy(outageMonthsLeft = 1) else it })
        val r = GameEngine.endMonth(s, Random(1)).report
        assertEquals(0, r.importKw)
        assertTrue(r.servedKw < r.demandKw)
        assertFalse(GameEngine.orderCost(s, BuildOrder.RepairStation(infeed.id)) != null)
    }

    @Test fun milestonesAreReportedOnce() {
        val s0 = fresh()
        val c = Climate(1.0, 0.0, 0.6, 0.6, 55.0)
        val (got, news) = Society.milestones(s0, c)
        assertTrue("co2-50" in got && "autarky-50" in got)
        assertEquals(4, news.size)
        assertTrue(Society.milestones(s0.copy(milestones = got), c).second.isEmpty())
    }

    @Test fun buildFinishedMakesNews() {
        assertTrue(Society.projectNews(3, BuildOrder.BuildPlant(PlantType.WIND, "x", 3000))!!.icon == NewsIcon.WIND)
    }

    /** Machbarkeit: ein aktiver Spieler wird wiedergewählt, ein untätiger nicht. */
    @Test fun activePlayerIsReelectedIdleIsNot() {
        fun simulate(active: Boolean, seed: Int): GameState {
            var s = fresh()
            if (active) {
                s = GameEngine.setFee(s, 110)
                for (t in listOf(Trend.PV, Trend.WALLBOX, Trend.HEAT_PUMP, Trend.SAVING)) s = GameEngine.setPolicy(s, t, 2)
                s = GameEngine.setPolicy(GameEngine.setPolicy(s, Trend.HOUSING, 2), Trend.COMMERCE, 2)
            }
            val rnd = Random(seed)
            while (s.outcome == Outcome.RUNNING) {
                if (active) s = smartPlayer(s)
                s = GameEngine.endMonth(s, rnd).state
            }
            println("${if (active) "aktiv" else "untätig"} seed=$seed -> ${s.outcome} Vertrauen %.1f Budget %.2f Ansiedlungen %d Jobs %d CO2 %.0f%% Autarkie %.0f%% Wut %d"
                .format(s.mayorTrust, s.budgetMio, s.settlements.size, s.metrics.jobs, s.metrics.co2ReductionPct, s.metrics.autarky * 100, Society.angryTotal(s)))
            return s
        }
        val idle = (1..4).map { simulate(false, it) }
        val active = (1..4).map { simulate(true, it) }
        assertTrue("untätig wird nie wiedergewählt: ${idle.map { it.outcome }}", idle.count { it.outcome == Outcome.REELECTED } <= 1)
        assertTrue("aktiv meist wiedergewählt: ${active.map { it.outcome }}", active.count { it.outcome == Outcome.REELECTED } >= 3)
    }

    private fun smartPlayer(s0: GameState): GameState {
        var s = s0
        // Reparieren
        for (p in s.plants.filter { it.outageMonthsLeft > 0 }) (GameEngine.place(s, BuildOrder.RepairPlant(p.id), Quality.SOLID) as? PlaceResult.Placed)?.let { s = it.state }
        for (l in s.lines.filter { it.outageMonthsLeft > 0 }) (GameEngine.place(s, BuildOrder.RepairLine(l.id), Quality.SOLID) as? PlaceResult.Placed)?.let { s = it.state }
        for (st in s.stations.filter { it.outageMonthsLeft > 0 && it.kind != StationKind.INFEED }) (GameEngine.place(s, BuildOrder.RepairStation(st.id), Quality.SOLID) as? PlaceResult.Placed)?.let { s = it.state }
        // Trafos ausbauen, wenn die Last (inkl. Prognose) knapp wird
        val forecast = Planner.stationOverloads(s, 12).map { it.stationId }.toSet()
        for (st in s.stations) {
            if (st.kind == StationKind.INFEED) continue
            val load = if (st.kind == StationKind.SECONDARY) GameEngine.stationLoadKw(s, st.id) - GameEngine.stationPvKw(s, st.id)
            else s.stations.filter { it.kind == StationKind.SECONDARY }.sumOf { GameEngine.stationLoadKw(s, it.id) } + GameEngine.externalLoadKw(s, st)
            val pending = s.projects.any { (it.order as? BuildOrder.UpgradeTransformer)?.stationId == st.id }
            if (!pending && (load > st.transformerKw * 0.85 || st.id in forecast)) {
                val range = Placement.upgradeRange(st.kind)
                val add = (st.transformerKw * 0.5).toInt().coerceIn(range.min, range.max)
                (GameEngine.place(s, BuildOrder.UpgradeTransformer(st.id, add), Quality.SOLID) as? PlaceResult.Placed)?.let { s = it.state }
            }
        }
        // Wutbürger beruhigen
        if (Society.angryTotal(s) >= 4) (Society.applyMeasure(s, Measure.COOPERATIVE) as? PlaceResult.Placed)?.let { s = it.state }
        if (Society.angryTotal(s) >= 3) (Society.applyMeasure(s, Measure.IMAGE_CAMPAIGN) as? PlaceResult.Placed)?.let { s = it.state }
        return s
    }
}

class SatisfactionTest {
    private val level = TestLevels.goldhausen()
    private fun fresh() = GameEngine.start(level)
    private val ons = level.stations.first { it.kind == StationKind.SECONDARY }
    private val climate0 = Climate(1.0, 380.0, 0.0, 0.0, 0.0)

    @Test fun weightsAddUp() {
        assertEquals(1.0, Society.W_FEE + Society.W_SECURITY + Society.W_CLIMATE + Society.W_IMAGE, 1e-9)
    }

    @Test fun eachFactorMovesTheTotal() {
        val s = fresh()
        val base = Society.satisfaction(s, ons.id, 0.0, 0.0, 0.0, climate0)
        assertTrue(Society.satisfaction(s, ons.id, 40.0, 0.0, 0.0, climate0).total < base.total)
        assertTrue(Society.satisfaction(s, ons.id, 0.0, 40.0, 0.0, climate0).total < base.total)
        assertTrue(Society.satisfaction(s, ons.id, 0.0, 0.0, 20.0, climate0).total < base.total)
        assertTrue(Society.satisfaction(s, ons.id, 0.0, 0.0, 0.0, climate0.copy(reductionPct = 60.0)).total > base.total)
        assertTrue(Society.satisfaction(s.copy(anger = mapOf(AngerCause.FEE to 6)), ons.id, 0.0, 0.0, 0.0, climate0).total < base.total)
        assertTrue(Society.satisfaction(s.copy(anger = mapOf(AngerCause.FEE to 6), cooperative = true, campaignMonthsLeft = 3), ons.id, 0.0, 0.0, 0.0, climate0).image > 
            Society.satisfaction(s.copy(anger = mapOf(AngerCause.FEE to 6)), ons.id, 0.0, 0.0, 0.0, climate0).image)
    }

    @Test fun bestCaseIsFullAndWorstCaseIsLow() {
        val best = Society.satisfaction(fresh().copy(reliability = 1.0), ons.id, 0.0, 0.0, 0.0, climate0.copy(reductionPct = 90.0))
        assertTrue(best.total > 90.0)
        val worst = Society.satisfaction(fresh().copy(anger = AngerCause.entries.associateWith { 6 }, reliability = 0.0), ons.id, Rules.FEE_PENALTY_MAX, Rules.BLACKOUT_PENALTY_MAX, Rules.POLLUTION_PENALTY_MAX, climate0.copy(reductionPct = -50.0))
        assertTrue(worst.total < 15.0)
    }

    @Test fun reportedSatisfactionIsSane() {
        val m = GameEngine.endMonth(fresh(), Random(1)).report.metrics.satisfaction
        for (v in listOf(m.fee, m.security, m.climate, m.image, m.total)) assertTrue("$m", v in 0.0..100.0)
    }
}
