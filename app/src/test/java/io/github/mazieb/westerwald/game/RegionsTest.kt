package io.github.mazieb.westerwald.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class RegionsTest {
    private val level = TestLevels.goldhausen()
    private val fresh = GameEngine.start(level).copy(budgetMio = 1000.0, mayorTrust = 90.0, termMonths = 999)
    private val uw = fresh.stations.first { it.kind == StationKind.SUBSTATION }
    private val infeed = fresh.stations.first { it.kind == StationKind.INFEED }

    private fun order(type: PlantType, kw: Int, region: Region, deal: Deal = Deal.OWN) = BuildOrder.BuildPlant(type, infeed.id, kw, region = region, deal = deal)
    private fun placed(s: GameState, o: BuildOrder) = (GameEngine.place(s, o) as PlaceResult.Placed).state
    private fun reason(s: GameState, o: BuildOrder) = (GameEngine.place(s, o) as PlaceResult.Rejected).reason
    private fun GameState.months(n: Int): GameState {
        var s = this
        repeat(n) { s = GameEngine.endMonth(s.copy(budgetMio = 500.0, mayorTrust = 90.0), Random(it)).state }
        return s
    }
    private fun plant(type: PlantType, kw: Int, region: Region, deal: Deal = Deal.OWN, price: Int? = null, age: Int = 0) =
        Plant(9000, type, infeed.id, kw, 0.0, 0.0, region = region, deal = deal, priceEur = price, contractMonths = if (price != null) Deals.CONTRACT_MONTHS else null, ageMonths = age, paidMio = 0.0)

    @Test fun regionsOfferOnlyWhatFits() {
        assertEquals(RejectReason.NOT_ALLOWED, reason(fresh, order(PlantType.OFFSHORE, 5000, Region.ALPS)))
        assertNotNull(Ground.range(fresh, PlantType.OFFSHORE, infeed.id, region = Region.NORTH_SEA))
        assertNull(Ground.range(fresh, PlantType.GEOTHERMAL, infeed.id, region = Region.COAST))
        // Die alten Zechen brauchen erst die Technik.
        assertEquals(RejectReason.NOT_ALLOWED, reason(fresh, order(PlantType.PUMPED, 10_000, Region.RUHR)))
        placed(fresh.copy(techs = setOf(Tech.MINE_PUMPED)), order(PlantType.PUMPED, 10_000, Region.RUHR))
        for (r in Region.entries) for ((t, f) in r.fits) {
            assertNotNull("$r $t", Placement.plantRange(t, StationKind.INFEED))
            assertTrue("$r $t", f.maxKw >= Placement.plantRange(t, StationKind.INFEED)!!.min)
        }
        // Vor Ort gibt es keine Region.
        assertEquals(RejectReason.NOT_ALLOWED, reason(fresh, BuildOrder.BuildPlant(PlantType.WIND, uw.id, 3000, region = Region.COAST)))
    }

    @Test fun everyRegionHasItsOwnSpace() {
        val s = placed(fresh, order(PlantType.HYDRO, 10_000, Region.ALPS))
        assertEquals(0, Ground.freeKw(s, PlantType.HYDRO, infeed.id, region = Region.ALPS))
        assertEquals(10_000, Ground.freeKw(s, PlantType.HYDRO, infeed.id, region = Region.UPPER_RHINE))
    }

    @Test fun conditionsChangeYieldAndCost() {
        val coast = plant(PlantType.WIND, 6000, Region.COAST)
        val hills = plant(PlantType.WIND, 6000, Region.HUNSRUECK)
        assertTrue(GameEngine.avail(fresh, coast) > GameEngine.avail(fresh, hills))
        fun cost(o: BuildOrder) = GameEngine.orderCost(fresh, o)!!
        assertTrue(cost(order(PlantType.GEOTHERMAL, 5000, Region.ALPS)) < 0.6 * cost(BuildOrder.BuildPlant(PlantType.GEOTHERMAL, uw.id, 5000)))
        assertEquals(Region.ALPS, Region.bestFor(PlantType.GEOTHERMAL).first())
        assertEquals(Region.COAST, Region.bestFor(PlantType.WIND).first())
    }

    @Test fun sharedPlantsAreCheaperSmallerAndSlower() {
        val own = order(PlantType.PUMPED, 5000, Region.THURINGIA)
        val shared = own.copy(deal = Deal.SHARED)
        assertEquals(GameEngine.orderCost(fresh, own)!! * Deals.SHARED_COST, GameEngine.orderCost(fresh, shared)!!, 1e-6)
        assertTrue(GameEngine.buildMonths(fresh, shared)!! > GameEngine.buildMonths(fresh, own)!!)
        assertEquals(RejectReason.INVALID_CAPACITY, reason(fresh, own.copy(capacityKw = 1000)))
        placed(fresh, shared.copy(capacityKw = 1000))
        // Eigene und gemeinsame Anlagen bleiben getrennt, gleiche wachsen zusammen.
        val s = placed(placed(placed(fresh, order(PlantType.SOLAR, 3000, Region.LUSATIA)), order(PlantType.SOLAR, 2000, Region.LUSATIA)), order(PlantType.SOLAR, 1000, Region.LUSATIA, Deal.SHARED)).months(16)
        assertEquals(listOf(5000, 1000), s.plants.filter { it.region == Region.LUSATIA }.sortedBy { it.deal }.map { it.capacityKw })
    }

    @Test fun sharedPlantsFollowTheMarket() {
        val p = plant(PlantType.GAS, 5000, Region.RUHR, Deal.SHARED)
        val s = fresh.copy(plants = fresh.plants + p, ops = fresh.ops.copy(levels = mapOf(p.id to 0.5)))
        assertFalse(Workdays.steerable(p))
        assertTrue(Workdays.level(s, p) != 0.5)
        assertEquals(0.5, Workdays.level(s, p.copy(deal = Deal.OWN)), 0.0)
    }

    @Test fun suppliersTakeNoMoneyUpFrontButAFixedPrice() {
        val o = order(PlantType.WIND, 6000, Region.COAST, Deal.SUPPLIER)
        val s = placed(fresh.copy(budgetMio = 0.5), o)
        assertEquals(0.5, s.budgetMio, 1e-9)
        val price = (s.projects.last().order as BuildOrder.BuildPlant).priceEur!!
        assertTrue("$price", price in 30..120)
        // Der Preis bleibt, auch wenn sich der Markt ändert.
        val done = placed(fresh, o).months(12)
        val p = done.plants.first { it.deal == Deal.SUPPLIER }
        assertEquals(Deals.priceEur(fresh, PlantType.WIND, Region.COAST, 6000), p.priceEur)
        assertEquals(p.priceEur, Economy.marginalCost(done, p))
        assertEquals(0.0, Deals.upkeepMio(p), 0.0)
        assertEquals(p.priceEur!!.toDouble(), PlantCosts.of(done, p).fullEur, 1e-6)
        // Er baut nichts, was er nicht kalkulieren kann, und Kredite braucht es nicht.
        assertEquals(RejectReason.NOT_ALLOWED, reason(fresh, order(PlantType.GAS, 5000, Region.RUHR, Deal.SUPPLIER)))
        assertEquals(RejectReason.NOT_ALLOWED, reason(fresh, o.copy(financing = Financing.LOAN)))
    }

    @Test fun supplyIsPaidPerMwh() {
        val p = plant(PlantType.WIND, 6000, Region.COAST, Deal.SUPPLIER, price = 70)
        val s = fresh.copy(plants = fresh.plants + p)
        val d = GameEngine.dispatch(s)
        val kw = d.flow.producedKw[p.id] ?: 0
        assertTrue(kw > 1000)
        assertEquals(mwh(kw.toDouble()) * 70 / 1e6, GameEngine.books(s, d).localFuelMio - GameEngine.books(fresh, GameEngine.dispatch(fresh)).localFuelMio, 1e-4)
    }

    @Test fun contractsEndOrAreExtended() {
        val p = plant(PlantType.WIND, 6000, Region.COAST, Deal.SUPPLIER, price = 70, age = 56)
        val s = fresh.copy(plants = fresh.plants + p)
        assertEquals(RejectReason.NOT_ALLOWED, reason(s, BuildOrder.Repower(p.id, PlantType.WIND, 6000)))
        assertNull("Der Anbieter repariert selbst", GameEngine.orderCost(s.copy(plants = s.plants.map { it.copy(outageMonthsLeft = 2) }), BuildOrder.RepairPlant(p.id)))
        val end = s.months(6)
        assertTrue(end.plants.none { it.id == p.id })
        assertTrue(end.news.any { it.title == "Liefervertrag beendet" })
        assertEquals(0.0, GameEngine.orderCost(s, BuildOrder.Extend(p.id))!!, 0.0)
        val longer = GameEngine.setRule(s, p.id, PlantRule(LifeRule.EXTEND)).months(6)
        assertTrue(longer.plants.first { it.id == p.id }.remainingMonths > 24)
        assertTrue("Kündigen kostet", GameEngine.orderCost(s, BuildOrder.Decommission(p.id))!! > 0.02)
    }

    @Test fun savedGamesKeepRegionAndDeal() {
        val s = placed(fresh.copy(plants = fresh.plants + plant(PlantType.WIND, 6000, Region.COAST, Deal.SUPPLIER, price = 70)), order(PlantType.PUMPED, 5000, Region.THURINGIA, Deal.SHARED))
        val back = File.createTempFile("save", ".json").let { f ->
            val store = SaveStore(f)
            assertTrue(store.save(SaveGame(s, null, emptyList())))
            store.load(s.levelName)!!.state.also { f.delete() }
        }
        assertEquals(s.plants, back.plants)
        assertEquals(s.projects, back.projects)
    }

    @Test fun streetNamesGetTheRightArticle() {
        val want = mapOf(
            "Hauptstraße" to "an der Hauptstraße", "Bodener Weg" to "am Bodener Weg", "Am Ahrbach" to "Am Ahrbach", "Südring" to "am Südring",
            "Steinerne Brücke" to "an der Steinernen Brücke", "Schäfergasse" to "an der Schäfergasse", "Auf der Heide" to "Auf der Heide",
            "An der Wiesenmühle" to "An der Wiesenmühle", "Zum Sportplatz" to "Zum Sportplatz", "Ortsrand" to "am Ortsrand", "Allmannshausen" to "in der Straße Allmannshausen",
        )
        for ((name, text) in want) assertEquals(text, Places.at(name))
        for (site in level.sites) assertFalse(site.street, Places.at(site.street).contains("der Am ") || Places.at(site.street).startsWith("in der Straße"))
    }

    @Test fun techAdviceFollowsTheSituation() {
        assertEquals(Match.LOW, TechFit.of(fresh, Tech.DEEP_GEO).match)
        assertEquals(Match.LOW, TechFit.of(fresh.copy(lastLineUtil = mapOf(1 to 0.3)), Tech.HT_CONDUCTORS).match)
        assertEquals(Match.NOW, TechFit.of(fresh.copy(lastLineUtil = mapOf(1 to 0.95)), Tech.HT_CONDUCTORS).match)
        val windy = fresh.copy(plants = fresh.plants + Plant(9100, PlantType.WIND, uw.id, 6000, 0.0, 0.0))
        assertTrue(TechFit.best(windy, 9).any { it.first == Tech.BIG_WIND })
        assertTrue(TechFit.best(windy.copy(techs = setOf(Tech.BIG_WIND)), 9).none { it.first == Tech.BIG_WIND })
    }
}
