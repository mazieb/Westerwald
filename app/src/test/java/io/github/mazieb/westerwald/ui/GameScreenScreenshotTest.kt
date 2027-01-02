package io.github.mazieb.westerwald.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import io.github.mazieb.westerwald.game.LifeRule
import io.github.mazieb.westerwald.game.PlantRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import kotlin.random.Random
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.LevelConfig
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.PlaceResult
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.Region
import io.github.mazieb.westerwald.game.Deal
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.Trend
import io.github.mazieb.westerwald.game.TestLevels
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Rendert den Spielbildschirm ohne Emulator. Die PNGs landen unter
 * app/build/outputs/roborazzi/ und werden von der CI veröffentlicht.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class GameScreenScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val level: LevelConfig = TestLevels.goldhausen()
    private val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
    private val secondary = level.stations.filter { it.kind == StationKind.SECONDARY }

    private fun show(state: GameState, report: MonthReport?, selection: Selection?, focus: MapFocus? = null, intro: Boolean = false, menu: Menu? = null, sub: Int = 0, history: List<MonthReport> = emptyList(), layer: io.github.mazieb.westerwald.game.MapLayer? = null, onPlace: (BuildOrder) -> io.github.mazieb.westerwald.game.RejectReason? = { null }) {
        composeRule.setContent {
            // Der Sparplan rechnet sonst im Hintergrund und wäre auf dem Bild mal da, mal nicht.
            androidx.compose.runtime.CompositionLocalProvider(LocalPaintDispatcher provides kotlinx.coroutines.Dispatchers.Unconfined) { WesterwaldTheme {
                GameScreen(
                    state = state,
                    map = level.map,
                    report = report,
                    selection = selection,
                    onSelect = {},
                    onPlace = onPlace,
                    onRestart = {},
                    focus = focus,
                    showIntro = intro,
                    initialMenu = menu,
                    initialSub = sub,
                    initialLayer = layer,
                    history = history,
                )
            } }
        }
    }

    private fun capture(name: String) {
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun played(months: Int, prepare: (GameState) -> GameState = { it }): Pair<GameState, MonthReport?> {
        var state = prepare(GameEngine.start(level))
        var report: MonthReport? = null
        val random = Random(3)
        repeat(months) {
            val r = GameEngine.endMonth(state, random)
            state = r.state
            report = r.report
        }
        return state to report
    }

    @Test
    fun gameStart() {
        show(GameEngine.start(level), null, null)
        capture("game_start")
    }

    /** Ebene 110 kV: Überlandnetz, Umspannwerk und Solarparks. */
    @Test
    fun levelHighVoltage() {
        val (state, report) = played(12)
        show(state, report, Selection.OfStation(uw.id), MapFocus(-2200.0, 0.0, 22f))
        capture("lod_110kv")
    }

    /** Ebene 20 kV: Ortsnetzstationen mit Stimmung und Trafo-Auslastung. */
    @Test
    fun levelMediumVoltageAfterAWinter() {
        val (state, report) = played(14)
        show(state, report, Selection.OfStation(secondary.first().id))
        capture("lod_20kv")
    }

    /** Ebene 0,4 kV: Straßen, Häuser und Hausanschlüsse. */
    @Test
    fun levelLowVoltage() {
        val st = secondary.first()
        val (state, report) = played(2)
        show(state, report, Selection.OfStation(st.id), MapFocus(st.x, st.y, 1.6f))
        capture("lod_04kv")
    }

    @Test
    fun constructionSites() {
        val st = secondary.first()
        val (state, report) = played(3) { s0 ->
            var s = s0
            val orders = listOf(
                BuildOrder.BuildPlant(PlantType.BIOGAS, uw.id, 2000),
                BuildOrder.BuildPlant(PlantType.WIND, uw.id, 3000),
                BuildOrder.UpgradeTransformer(uw.id, 5000),
            )
            for (order in orders) {
                s = (GameEngine.place(s, order) as PlaceResult.Placed).state
            }
            s
        }
        show(state, report, Selection.OfStation(uw.id), MapFocus(uw.x + 300, uw.y, 6f))
        capture("game_construction")
    }

    @Test
    fun introExplainsTheGoal() {
        show(GameEngine.start(level), null, null, intro = true)
        // Mit offenem Dialog gibt es zwei Wurzeln (Bildschirm und Dialog): der Dialog ist die letzte.
        composeRule.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/intro.png")
    }

    /** Ein Kraftwerk und ein Trafo sind kaputt: Berater und Reparatur-Buttons. */
    @Test
    fun repairAndAdvisor() {
        val (played, report) = played(4)
        val plant = Plant(9001, PlantType.SOLAR, uw.id, 3000, uw.x + 40, uw.y, outageMonthsLeft = 6)
        val broken = played.copy(
            plants = played.plants + plant,
            stations = played.stations.map { if (it.id == secondary.first().id) it.copy(outageMonthsLeft = 6) else it },
        )
        show(broken, report, Selection.OfStation(uw.id))
        capture("repair_advisor")
    }

    private fun playedWithHistory(months: Int, prepare: (GameState) -> GameState = { it }): Triple<GameState, MonthReport?, List<MonthReport>> {
        var state = prepare(GameEngine.start(level))
        val reports = mutableListOf<MonthReport>()
        val random = Random(3)
        repeat(months) {
            val r = GameEngine.endMonth(state, random)
            state = r.state
            reports += r.report
        }
        return Triple(state, reports.lastOrNull(), reports)
    }

    @Test
    fun menuBuildTree() {
        val st = secondary.first()
        val (state, report, _) = playedWithHistory(3) { s0 ->
            var s = s0
            s = (GameEngine.place(s, BuildOrder.BuildPlant(PlantType.WIND, uw.id, 3000)) as PlaceResult.Placed).state
            s = (GameEngine.place(s, BuildOrder.UpgradeTransformer(st.id, 100)) as PlaceResult.Placed).state
            s
        }
        val broken = state.copy(plants = state.plants + Plant(9001, PlantType.SOLAR, uw.id, 3000, uw.x + 40, uw.y, outageMonthsLeft = 6))
        show(broken, report, null, menu = Menu.BUILD)
        capture("menu_build")
    }

    /** Regel fürs Lebensende: Neubau öffnet den Dialog mit Typ, Leistung und Kostenvergleich. */
    @Test
    fun plantRulesAndRebuildDialog() {
        val vm = GameViewModel(level)
        vm.dismissIntro()
        val p = vm.state.plants.minByOrNull { it.remainingMonths }!!
        vm.setRule(p.id, PlantRule(LifeRule.EXTEND))
        composeRule.setContent { WesterwaldTheme { GameRoute(vm) } }
        composeRule.onNodeWithText("Bauen").performClick()
        if (composeRule.onAllNodesWithText("Fragen").fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithText("Kraftwerke (${vm.state.plants.size})").performScrollTo().performClick()
        }
        capture("plant_rules")
        composeRule.onAllNodesWithText("Neubau")[0].performScrollTo().performClick()
        composeRule.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/rebuild_dialog.png")
        composeRule.onAllNodesWithText("Windpark").onLast().performClick()
        composeRule.onAllNodesWithText("+").onLast().performScrollTo().performClick()
        composeRule.onNodeWithText("Regel speichern").performClick()
        val rule = vm.state.plants.first { it.id == p.id }.rule
        assertEquals(LifeRule.REBUILD, rule.kind)
        assertEquals(PlantType.WIND, rule.type)
        assertEquals(3000, rule.capacityKw)
    }

    /** Die Legende ist eingeklappt und lässt sich öffnen und schließen. */
    @Test
    fun legendOpensAndCloses() {
        show(GameEngine.start(level), null, null)
        composeRule.onAllNodesWithText("Wohnen").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Legende").performClick()
        composeRule.onNodeWithText("Wohnen").assertIsDisplayed()
        capture("legend_open")
        composeRule.onNodeWithContentDescription("Legende schließen", useUnmergedTree = true).performClick()
        composeRule.onAllNodesWithText("Wohnen").assertCountEquals(0)
    }

    @Test
    fun menuNetworkStatus() {
        val (state, report, _) = playedWithHistory(20)
        show(state, report, null, menu = Menu.NETWORK, sub = 2)
        capture("menu_network")
    }

    @Test
    fun menuCosts() {
        val (state, report, history) = playedWithHistory(9) { s0 ->
            GameEngine.setPolicy(s0, Trend.PV, 2)
        }
        show(state, report, null, menu = Menu.COSTS, history = history)
        capture("menu_costs")
    }

    /** Merit-Order mit Kohle, Gas, Wind und Speicher: Wer setzt den Preis? */
    @Test
    fun menuPrice() {
        val (state, report, history) = playedWithHistory(9) { it.copy(plants = it.plants + mix()) }
        show(state, report, null, menu = Menu.COSTS, sub = 2, history = history)
        capture("menu_price")
        composeRule.onNodeWithText("Preis der Verträge").performScrollTo()
        capture("menu_price_2")
    }

    /** Verträge je Kundengruppe, mit freigeschaltetem dynamischem Tarif. */
    @Test
    fun menuContracts() {
        val vm = GameViewModel(level)
        vm.dismissIntro()
        repeat(3) { vm.endMonth() }
        composeRule.setContent { WesterwaldTheme { GameRoute(vm) } }
        composeRule.onNodeWithText("Kosten").performClick()
        composeRule.onNodeWithText("Preise ändern").performClick()
        composeRule.onNodeWithText("Privathaushalte").assertIsDisplayed()
        composeRule.onNodeWithText("Alle auf den fairen Preis").performClick()
        assertTrue(kotlin.math.abs(vm.state.feePerMwh - vm.state.fairFee) <= 3)
        capture("menu_contracts")
        composeRule.onNodeWithText("Industrie").performScrollTo()
        composeRule.onNodeWithText("Abschaltbar", substring = false).performScrollTo()
        capture("menu_contracts_2")
    }

    /** Kaum noch Platz vor Ort: Offshore-Wind liefert aus der Ferne. */
    @Test
    fun farPlantsAndGround() {
        val infeed = GameEngine.start(level).stations.first { it.kind == io.github.mazieb.westerwald.game.StationKind.INFEED }
        val (state, report, history) = playedWithHistory(9) {
            it.copy(budgetMio = 60.0, plants = it.plants + Plant(9700, PlantType.OFFSHORE, infeed.id, 4000, infeed.x + 60, infeed.y, paidMio = 12.4) +
                Plant(9701, PlantType.WIND, uw.id, 9000, uw.x, uw.y, paidMio = 14.0) + Plant(9702, PlantType.HYDRO, uw.id, 1000, uw.x, uw.y, paidMio = 2.4))
        }
        show(state, report, null, menu = Menu.BUILD, history = history)
        composeRule.onNodeWithText("Platz in der Region").performScrollTo().performClick()
        composeRule.onAllNodesWithText("Freie Flächen teilen sich", substring = true).assertCountEquals(0)
        capture("menu_ground")
        composeRule.onNodeWithContentDescription("Kein Platz mehr für: Wasserkraft", substring = true).performScrollTo().assertIsDisplayed()
        capture("menu_build_grades")
    }

    /** Deutschlandkarte: Technik wählen, Region antippen, als Anbieter-Vertrag bestellen. */
    @Test
    fun regionsAndDeals() {
        val infeed = GameEngine.start(level).stations.first { it.kind == io.github.mazieb.westerwald.game.StationKind.INFEED }
        val (state, report, history) = playedWithHistory(9) {
            it.copy(budgetMio = 60.0, plants = it.plants +
                Plant(9700, PlantType.OFFSHORE, infeed.id, 4000, infeed.x + 60, infeed.y, paidMio = 12.4, region = Region.NORTH_SEA) +
                Plant(9701, PlantType.WIND, infeed.id, 6000, infeed.x + 60, infeed.y, paidMio = 0.0, region = Region.COAST, deal = Deal.SUPPLIER, priceEur = 62, contractMonths = 60, ageMonths = 40))
        }
        var order: BuildOrder? = null
        show(state, report, null, menu = Menu.BUILD, history = history, onPlace = { order = it; null })
        composeRule.onNodeWithText("Auslaufen").performScrollTo().assertIsDisplayed()
        capture("menu_supplier")
        composeRule.onNodeWithText("Deutschland").performClick()
        capture("regions")
        composeRule.onNodeWithContentDescription("Nur Geothermie").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Region Alpenvorland, passt gut").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Region Nordsee, geht hier nicht").assertExists()
        capture("regions_geothermal")
        composeRule.onNodeWithContentDescription("Region Alpenvorland, passt gut").performClick()
        composeRule.onNodeWithText("Heißes Wasser im Kalkstein", substring = true).performScrollTo()
        capture("region_alps")
        composeRule.onNodeWithText("Heißes Wasser im Kalkstein", substring = true).performClick()
        composeRule.onNodeWithText("Verbund").performScrollTo().performClick()
        composeRule.onNodeWithText("12 % billiger", substring = true).assertIsDisplayed()
        composeRule.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/build_region_shared.png")
        composeRule.onNodeWithText("Anbieter").performClick()
        composeRule.onNodeWithContentDescription("Fester Preis", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/build_region_supplier.png")
        composeRule.onNodeWithText("Unterschreiben").performClick()
        val o = order as BuildOrder.BuildPlant
        assertEquals(listOf(PlantType.GEOTHERMAL, Region.ALPS, Deal.SUPPLIER), listOf(o.type, o.region, o.deal))
    }

    @Test
    fun menuSavings() {
        val (state, report, history) = playedWithHistory(9) { it.copy(budgetMio = 30.0, plants = it.plants + mix()) }
        show(state, report, null, menu = Menu.COSTS, sub = 3, history = history)
        composeRule.onNodeWithText("Nilays Sparplan", ignoreCase = true).assertIsDisplayed()
        capture("menu_savings")
        composeRule.onAllNodesWithText("Bau planen …")[0].performScrollTo().performClick()
        composeRule.onAllNodesWithContentDescription("Kosten rund", useUnmergedTree = true)[0].performScrollTo()
        composeRule.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/build_costs.png")
    }

    /** Der Hinweis des Beraters führt direkt zum Sparplan. */
    @Test
    fun advisorOpensSavings() {
        val (state, report, _) = playedWithHistory(3) { it.copy(budgetMio = 30.0) }
        show(state, report, null)
        composeRule.onNodeWithContentDescription("Nilay, Forscherin").performClick()
        capture("advisor_savings")
        composeRule.onNodeWithText("im Monat sparen", substring = true).performClick()
        composeRule.onNodeWithText("Nilays Sparplan", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun plantUsageInNetworkMenu() {
        val (state, report, _) = playedWithHistory(9) { it.copy(plants = it.plants + mix()) }
        show(state, report, null, menu = Menu.NETWORK, sub = 2)
        composeRule.onAllNodesWithText("Windpark 3,0 MW")[0].performScrollTo()
        capture("plant_usage")
    }

    private fun mix() = listOf(PlantType.WIND to 3000, PlantType.COAL to 5000, PlantType.GAS to 4000, PlantType.BATTERY to 1000)
        .mapIndexed { i, (t, kw) -> Plant(9600 + i, t, uw.id, kw, uw.x, uw.y) }

    /** Spielmenü: speichern, laden und ein neues Spiel mit anderem Szenario beginnen. */
    @Test
    fun gameMenuSavesLoadsAndRestarts() {
        val dir = java.nio.file.Files.createTempDirectory("spiel").toFile()
        val vm = GameViewModel(level, io.github.mazieb.westerwald.game.SaveStore(java.io.File(dir, "spielstand.json")))
        vm.dismissIntro()
        vm.endMonth()
        composeRule.setContent { WesterwaldTheme { GameRoute(vm) } }
        composeRule.onNodeWithContentDescription("Spielmenü").performClick()
        composeRule.onAllNodesWithText("Speichern")[0].performClick()
        composeRule.onNodeWithText("Auf Platz 1 gespeichert.").assertIsDisplayed()
        capture("game_menu")
        composeRule.onNodeWithText("Weiterspielen").performClick()
        composeRule.onNodeWithText("Nächster Tag").performClick()
        assertEquals(1, vm.state.ops.day)
        composeRule.onNodeWithContentDescription("Spielmenü").performClick()
        composeRule.onAllNodesWithText("Laden")[0].performClick()
        composeRule.onAllNodesWithText("Laden").onLast().performClick()
        assertEquals(0, vm.state.ops.day)
        composeRule.onNodeWithText("Feb · Jahr 1", substring = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Spielmenü").performClick()
        composeRule.onNodeWithText("Krisenjahre").performScrollTo().performClick()
        composeRule.onNodeWithText("Neu beginnen …").performScrollTo()
        capture("game_menu_new")
        composeRule.onNodeWithText("Neu beginnen …").performClick()
        composeRule.onNodeWithText("Neu beginnen").performClick()
        assertEquals(0, vm.state.month)
        assertEquals(io.github.mazieb.westerwald.game.Scenario.CRISIS, vm.state.scenario)
        dir.deleteRecursively()
    }

    @Test
    fun menuPlanning() {
        val (state, report, _) = playedWithHistory(6) { s0 ->
            GameEngine.setPolicy(GameEngine.setPolicy(s0, Trend.PV, 3), Trend.HEAT_PUMP, 2)
        }
        show(state, report, null, menu = Menu.POLITICS)
        capture("menu_plan")
    }

    /** Spielt mit viel Bauland, bis sich einiges angesiedelt hat. */
    private fun withSettlements(months: Int = 30): Triple<GameState, MonthReport?, MonthReport?> {
        var s = GameEngine.setPolicy(GameEngine.setPolicy(GameEngine.start(level), Trend.HOUSING, 3), Trend.COMMERCE, 3)
        var lastNews: MonthReport? = null
        var last: MonthReport? = null
        val random = Random(3)
        repeat(months) {
            val r = GameEngine.endMonth(s, random)
            s = r.state
            last = r.report
            if (r.report.news.any { n -> n.icon == io.github.mazieb.westerwald.game.NewsIcon.FACTORY || n.icon == io.github.mazieb.westerwald.game.NewsIcon.HOUSE }) lastNews = r.report
        }
        return Triple(s, last, lastNews)
    }

    @Test
    fun settlementsAreDrawnOnTheMap() {
        val (state, last, _) = withSettlements()
        val se = state.settlements.first { it.kind == io.github.mazieb.westerwald.game.SettlementKind.HOUSING }
        show(state, last, Selection.OfSettlement(se.id), MapFocus(se.x, se.y, 3f))
        capture("settlements_close")
    }

    @Test
    fun settlementsOverview() {
        val (state, last, _) = withSettlements()
        show(state, last, null, MapFocus(0.0, 0.0, 9f))
        capture("settlements_overview")
    }

    @Test
    fun newsToastsAnnounceSettlements() {
        val (state, _, news) = withSettlements()
        composeRule.mainClock.autoAdvance = false
        show(state, news, null, MapFocus(0.0, 0.0, 9f))
        composeRule.mainClock.advanceTimeBy(700)
        capture("news_toasts")
    }

    @Test
    fun menuBottlenecks() {
        val (state, report, _) = playedWithHistory(30)
        show(state, report, null, menu = Menu.NETWORK)
        capture("menu_bottlenecks")
    }

    /** Störung im Überlandnetz: Karte und Engpässe müssen dieselbe Ursache nennen, auch wenn sie schon vorbei ist. */
    private fun gridFault(): GameEngineResult {
        val (s0, _, _) = playedWithHistory(20)
        val r = GameEngine.endMonth(s0.copy(stations = s0.stations.map { if (it.kind == StationKind.INFEED) it.copy(outageMonthsLeft = 1) else it }), Random(3))
        return GameEngineResult(r.state.copy(news = emptyList()), r.report)
    }

    private class GameEngineResult(val state: GameState, val report: MonthReport)

    @Test
    fun allUpgradesListTheNewProjects() {
        val (s, report, _) = playedWithHistory(30)
        show(s.copy(budgetMio = 500.0, news = emptyList()), report, null)
        composeRule.onNodeWithContentDescription("Greta, Netzmeisterin").performClick()
        capture("advisor_bottlenecks")
        composeRule.onNodeWithText("! Zuerst: ", substring = true).performClick()
        composeRule.onNodeWithText(" ausbauen · ", substring = true).performScrollTo().performClick()
        composeRule.onNodeWithText("neue Bauvorhaben", substring = true).assertExists()
        composeRule.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/new_projects.png")
    }

    @Test
    fun outageIsExplainedInBottlenecks() {
        val r = gridFault()
        show(r.state, r.report, null, menu = Menu.NETWORK)
        composeRule.onNodeWithText("Das Überlandnetz war gestört, von außen kam kein Strom.").assertExists()
        capture("outage_bottlenecks")
    }

    @Test
    fun outageIsExplainedByAdvisor() {
        val r = gridFault()
        show(r.state, r.report, null)
        capture("outage_map")
    }

    @Test
    fun bottleneckTimeView() {
        val (state, report, _) = playedWithHistory(30) { s0 ->
            GameEngine.setPolicy(GameEngine.setPolicy(s0, Trend.PV, 3), Trend.HEAT_PUMP, 3).copy(techs = setOf(io.github.mazieb.westerwald.game.Tech.SMART_METER))
        }
        composeRule.setContent {
            WesterwaldTheme {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(8.dp)) {
                    TimePanel(state, secondary.first().id)
                }
            }
        }
        composeRule.onNodeWithText("Winter").performClick()
        capture("bottleneck_day")
        composeRule.onNodeWithText("Jahr").performClick()
        capture("bottleneck_year")
    }

    @Test
    fun lineSelectionOffersSimpleUpgrade() {
        val (state, report, _) = playedWithHistory(30)
        val line = state.lines.first { it.voltage == io.github.mazieb.westerwald.game.Voltage.MV }
        val a = state.station(line.from)!!
        show(state, report, Selection.OfLine(line.id), MapFocus(a.x, a.y, 12f))
        capture("line_upgrade")
    }

    private fun grown() = playedWithHistory(40) { s0 ->
        listOf(Trend.PV, Trend.HEAT_PUMP, Trend.WALLBOX, Trend.HOME_STORAGE).fold(s0) { s, t -> GameEngine.setPolicy(s, t, 3) }
    }

    @Test
    fun mapLayers() {
        val (state, report, _) = grown()
        // Ohne Meldungen, die sonst neun Sekunden lang über der Karte liegen.
        show(state, report?.copy(news = emptyList()), null, MapFocus(0.0, 0.0, 9f), layer = io.github.mazieb.westerwald.game.MapLayer.HEAT_PUMP)
        composeRule.onNodeWithText("Wärmepumpen: ", substring = true).assertIsDisplayed()
        capture("layer_heat")
        composeRule.onNodeWithText("Wärmepumpen: ", substring = true).performClick()
        composeRule.onNodeWithText("Private Speicher").assertIsDisplayed()
        capture("layer_picker")
        composeRule.onNodeWithText("Energiedichte").performClick()
        composeRule.onNodeWithText("MWh je Hektar und Jahr").assertIsDisplayed()
        capture("layer_energy")
        composeRule.onNodeWithText("Energiedichte: ", substring = true).performClick()
        composeRule.onNodeWithText("Keine Ebene").performClick()
        composeRule.onNodeWithContentDescription("Ebenen").assertIsDisplayed()
    }

    @Test
    fun analysisShowsLoadAndShifting() {
        val (s, _, _) = grown()
        fun p(id: Int, t: PlantType, kw: Int) = Plant(id, t, uw.id, kw, uw.x, uw.y)
        val state = s.copy(
            techs = setOf(io.github.mazieb.westerwald.game.Tech.SMART_METER, io.github.mazieb.westerwald.game.Tech.DYNAMIC_TARIFF),
            plants = s.plants + listOf(p(9401, PlantType.WIND, 21_000), p(9402, PlantType.BATTERY, 2000), p(9403, PlantType.PUMPED, 10_000), p(9404, PlantType.SEASONAL, 4000)),
        )
        show(state, null, null, menu = Menu.NETWORK, sub = 1)
        composeRule.onNodeWithText("Passt alles zusammen?").assertIsDisplayed()
        capture("analysis_check")
        composeRule.onNodeWithText("Monate: das Winterhalbjahr").performScrollTo()
        capture("analysis_check_long")
        composeRule.onNodeWithText("Wer verbraucht wann?").performScrollTo()
        capture("analysis_load")
        composeRule.onNodeWithText("Verbrauch (Linie)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("MW geliefert, ", substring = true).assertExists()
        capture("analysis_supply")
        composeRule.onNodeWithText("Sommer").performScrollTo().performClick()
        composeRule.onNodeWithText("Verbrauch (Linie)").performScrollTo()
        capture("analysis_supply_summer")
        composeRule.onNodeWithText("Jahr").performScrollTo().performClick()
        composeRule.onNodeWithText("Verbrauch (Linie)").performScrollTo()
        capture("analysis_supply_year")
        composeRule.onNodeWithText("Kurzfristig").performScrollTo()
        composeRule.onNodeWithText("Heimspeicher: ", substring = true).performScrollTo().assertIsDisplayed()
        capture("analysis_short")
        composeRule.onNodeWithText("Mittelfristig").performScrollTo().performClick()
        composeRule.onNodeWithText("Pumpspeicherwerk: ", substring = true).performScrollTo().assertIsDisplayed()
        capture("analysis_medium")
        composeRule.onNodeWithText("Langfristig").performScrollTo().performClick()
        composeRule.onNodeWithText("Saisonspeicher: ", substring = true).performScrollTo().assertIsDisplayed()
        capture("analysis_long")
    }

    @Test
    fun bottleneckTimeShowsAllSources() {
        val (s, _, _) = grown()
        fun p(id: Int, t: PlantType, kw: Int) = Plant(id, t, uw.id, kw, uw.x, uw.y)
        val state = s.copy(plants = s.plants + listOf(
            p(9401, PlantType.WIND, 6_000), p(9402, PlantType.BATTERY, 2_000), p(9403, PlantType.PUMPED, 5_000), p(9405, PlantType.BIOGAS, 1_000), p(9406, PlantType.GAS, 2_000), p(9407, PlantType.SOLAR, 6_000),
        ))
        composeRule.setContent {
            WesterwaldTheme { androidx.compose.material3.Surface { TimePanel(state, null) } }
        }
        composeRule.onNodeWithText("Trafo-Grenze (Linie)").assertExists()
        capture("bottleneck_sources_winter")
        composeRule.onNodeWithText("Sommer").performClick()
        capture("bottleneck_sources_summer")
        composeRule.onNodeWithText("Jahr").performClick()
        capture("bottleneck_sources_year")
    }

    @Test
    fun zonesNeedSmartMeters() {
        show(GameEngine.start(level), null, null, menu = Menu.NETWORK, sub = 1)
        composeRule.onAllNodesWithText("Einzelne Zonen siehst du", substring = true).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Erklärungen einblenden").performClick()
        composeRule.onNodeWithText("Einzelne Zonen siehst du", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(secondary.first().id.removePrefix("ons")).assertCountEquals(0)
        capture("analysis_locked")
    }

    @Test
    fun menuCitizens() {
        val uwSt = uw
        val (state, report, _) = playedWithHistory(10) { s0 ->
            val s = GameEngine.setFee(s0, 280)
            s.copy(plants = s.plants + Plant(9100, PlantType.COAL, uwSt.id, 6000, uwSt.x + 40, uwSt.y))
        }
        show(state.copy(news = state.news + io.github.mazieb.westerwald.game.NewsItem(10, io.github.mazieb.westerwald.game.NewsIcon.FACTORY, io.github.mazieb.westerwald.game.NewsTone.GOOD, "Möbelfabrik baut ein Werk", "90 neue Arbeitsplätze, 350 kW Last am Umspannwerk.")), report, null, menu = Menu.POLITICS)
        capture("menu_citizens")
    }

    @Test
    fun menuTech() {
        val (state, report, _) = playedWithHistory(6) { s0 ->
            s0.copy(techs = setOf(io.github.mazieb.westerwald.game.Tech.SMART_METER), autoRepair = true, research = mapOf(io.github.mazieb.westerwald.game.Tech.VPP to 5))
        }
        show(state, report, null, menu = Menu.TECH)
        capture("menu_tech")
    }

    @Test
    fun techDetailDialog() {
        val (state, report, _) = playedWithHistory(3) { it }
        show(state, report, null, menu = Menu.TECH)
        composeRule.onAllNodes(androidx.compose.ui.test.hasText("Leitungs-Sensoren")).onFirst().performClick()
        composeRule.onNodeWithText("Erforschen").assertIsDisplayed()
        composeRule.onNodeWithText("Stand heute: im Einsatz").assertIsDisplayed()
        composeRule.onNodeWithText("Hilft dir jetzt").assertIsDisplayed()
        composeRule.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/tech_detail.png")
    }

    @Test
    fun menuCostsMarkets() {
        val (state, report, history) = playedWithHistory(30) { it.copy(budgetMio = 20.0) }
        show(state, report, null, menu = Menu.COSTS, history = history)
        composeRule.onNodeWithText("Gasstrom").performScrollTo()
        capture("menu_markets")
    }

    @Test
    fun menusSwitchAndShowTheirContent() {
        val vm = GameViewModel(level)
        vm.dismissIntro()
        composeRule.setContent { WesterwaldTheme { GameRoute(vm) } }
        composeRule.onNodeWithText("Politik").performClick()
        composeRule.onNodeWithText("Photovoltaik auf Dächern").assertIsDisplayed()
        composeRule.onNodeWithText("Kosten").performClick()
        composeRule.onNodeWithText("Preise ändern").assertIsDisplayed()
        composeRule.onNodeWithText("Netz").performClick()
        composeRule.onNodeWithText("Greta").assertIsDisplayed()
        composeRule.onNodeWithText("Zustand").performClick()
        composeRule.onNodeWithText("Zustand des Netzes").assertIsDisplayed()
        composeRule.onNodeWithText("Politik").performClick()
        composeRule.onNodeWithText("Klima und Wirtschaft").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Vorausschau", substring = true).assertCountEquals(0)
        composeRule.onNodeWithText("Technik").performClick()
        composeRule.onNodeWithText("Forschung", ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("Bauen").performClick()
        composeRule.onNodeWithText("Reparaturen", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Karte").performClick()
    }

    @Test
    fun dayButtonsAdvanceTheGame() {
        val vm = GameViewModel(level)
        vm.dismissIntro()
        composeRule.setContent { WesterwaldTheme { GameRoute(vm) } }
        composeRule.onNodeWithText("Jan · Jahr 1", substring = true).assertIsDisplayed()
        repeat(20) { composeRule.onNodeWithText("Nächster Tag").performClick() }
        composeRule.onNodeWithText("Feb · Jahr 1", substring = true).assertIsDisplayed()
    }

    /** Tagesgeschäft: Lücke kaufen, Fahrplan, Speicher und ein Trupp für eine Reparatur. */
    @Test
    fun dailyOperations() {
        val vm = GameViewModel(level)
        vm.dismissIntro()
        vm.decide { s -> s.copy(plants = s.plants + mix(), ops = s.ops.copy(seed = 7), budgetMio = 20.0) }
        composeRule.setContent { androidx.compose.runtime.CompositionLocalProvider(LocalPaintDispatcher provides kotlinx.coroutines.Dispatchers.Unconfined) { WesterwaldTheme { GameRoute(vm) } } }
        capture("day_map")
        composeRule.onNodeWithText("Betrieb").performClick()
        capture("day_rules")
        composeRule.onNodeWithText("Absichern").performClick()
        composeRule.onNodeWithText("Bereitschaft").performScrollTo().performClick()
        composeRule.onNodeWithText("Groß").performScrollTo().performClick()
        composeRule.onNodeWithText("Ich entscheide").performScrollTo().performClick()
        vm.state.ops.let { assertEquals(listOf(io.github.mazieb.westerwald.game.TradePlan.SAFE, io.github.mazieb.westerwald.game.CrewFocus.HELP, io.github.mazieb.westerwald.game.CrewSize.LARGE, false), listOf(it.trade, it.focus, it.crew, it.repair)) }
        composeRule.onNodeWithText("Sofort").performScrollTo().performClick()
        capture("day_rules_2")
        composeRule.onNodeWithText("Zahlen").performScrollTo().performClick()
        composeRule.onNodeWithText("Verbrauch").performScrollTo().assertIsDisplayed()
        capture("day_numbers")
        composeRule.onAllNodesWithText("Kraftwerke")[0].performClick()
        composeRule.onAllNodesWithText("Aus")[0].performScrollTo().performClick()
        composeRule.onAllNodesWithText("Aus")[1].performScrollTo().performClick()
        assertEquals(0.0, io.github.mazieb.westerwald.game.Workdays.plan(vm.state).plantKw, 0.0)
        composeRule.onAllNodesWithText("Auto")[0].performScrollTo().performClick()
        assertEquals(1, vm.state.ops.levels.size)
        capture("day_plants")
        composeRule.onAllNodesWithText("Laden")[0].performScrollTo().performClick()
        assertEquals(listOf(io.github.mazieb.westerwald.game.StorageMode.CHARGE), vm.state.ops.modes.values.toList())
        // Ein Defekt erledigt sich ohne weiteres Zutun.
        val line = vm.state.lines.first { it.voltage == io.github.mazieb.westerwald.game.Voltage.MV }.id
        vm.decide { s -> s.copy(lines = s.lines.map { if (it.id == line) it.copy(outageMonthsLeft = 6) else it }) }
        composeRule.onNodeWithText("Nächster Tag").performClick()
        assertTrue(vm.state.ops.teams.any { it.projectId != null })
        composeRule.onNodeWithContentDescription("Vorspulen").performClick()
        assertTrue(vm.state.ops.day > 1 || vm.state.month > 0)
    }

    /** Das Team: Jede Person spricht auf Antippen, Erklärungen kommen erst mit dem Fragezeichen. */
    @Test
    fun advisorsSpeakAndExplainOnRequest() {
        val (played, report) = played(4)
        val state = played.copy(stations = played.stations.map { if (it.id == secondary.first().id) it.copy(outageMonthsLeft = 6) else it })
        show(state, report, null)
        composeRule.onNodeWithText("Trafo kaputt: ", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("Reparieren!", substring = true).assertCountEquals(0)
        capture("advisors")
        composeRule.onNodeWithContentDescription("Klara, Finanzchefin").performClick()
        composeRule.onNodeWithText("Klara").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Otto, Bürgermeister").performClick()
        composeRule.onNodeWithText("Otto").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Bruno, Bauleiter").performClick()
        composeRule.onNodeWithContentDescription("Erklärungen einblenden").performClick()
        composeRule.onNodeWithText("Reparieren!", substring = true).assertIsDisplayed()
        capture("advisors_explain")
        composeRule.onNodeWithText("Politik").performClick()
        capture("menu_politics_explain")
        composeRule.onNodeWithContentDescription("Erklärungen ausblenden").assertIsDisplayed()
    }

    /** Landschaftskarte: dieselbe Gegend mit verschiedenen Entscheidungen. */
    private fun showWorld(state: GameState, report: MonthReport?, focus: MapFocus? = null, selection: Selection? = null) {
        val world = TestLevels.goldhausenWithTerrain()
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalPaintDispatcher provides kotlinx.coroutines.Dispatchers.Unconfined) {
                WesterwaldTheme {
                    GameScreen(
                        state = state.copy(news = emptyList()), map = world.map, report = report?.copy(news = emptyList()), selection = selection, onSelect = {}, 
                        onPlace = { null }, onRestart = {}, focus = focus,
                    )
                }
            }
        }
    }

    private fun decided(vararg plants: Pair<PlantType, Int>, trend: Double, co2: Double): Pair<GameState, MonthReport?> {
        val (s, report) = played(18)
        val base = s.baseLoadKw.mapValues { it.value.values.sum() }
        return s.copy(
            month = 41,
            plants = s.plants + plants.mapIndexed { i, (t, kw) -> Plant(9500 + i, t, uw.id, kw, uw.x + 60, uw.y, ageMonths = 60) },
            trendKw = listOf(Trend.PV, Trend.HEAT_PUMP, Trend.WALLBOX).associateWith { t -> base.mapValues { it.value * t.cap * trend } },
            metrics = s.metrics.copy(co2ReductionPct = co2),
        ) to report
    }

    @Test
    fun landscapeStartAndSwitch() {
        showWorld(GameEngine.start(level), null)
        capture("landscape_start")
        composeRule.onNodeWithContentDescription("Zum Schaltplan").performClick()
        composeRule.onNodeWithContentDescription("Zur Landschaft").assertIsDisplayed()
        capture("landscape_off")
    }

    @Test
    fun landscapeGreen() {
        val (s, r) = decided(PlantType.WIND to 21_000, PlantType.BATTERY to 5_000, PlantType.BIOGAS to 2_000, PlantType.SOLAR to 6_000, trend = 0.6, co2 = 90.0)
        showWorld(s, r)
        capture("landscape_green")
    }

    @Test
    fun landscapeFossil() {
        val (s, r) = decided(PlantType.COAL to 30_000, PlantType.GAS to 20_000, trend = 0.02, co2 = 0.0)
        showWorld(s, r)
        capture("landscape_fossil")
    }

    @Test
    fun landscapeCloseUp() {
        val (s, r) = decided(PlantType.WIND to 9_000, trend = 0.5, co2 = 60.0)
        showWorld(s, r, MapFocus(secondary.first().x, secondary.first().y, 1.3f), Selection.OfStation(secondary.first().id))
        capture("landscape_close")
    }
}
