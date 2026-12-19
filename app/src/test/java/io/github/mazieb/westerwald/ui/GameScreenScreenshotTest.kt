package io.github.mazieb.westerwald.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isRoot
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
import io.github.mazieb.westerwald.game.Quality
import io.github.mazieb.westerwald.game.StationKind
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

    private fun show(state: GameState, report: MonthReport?, selection: Selection?, focus: MapFocus? = null, intro: Boolean = false) {
        composeRule.setContent {
            WesterwaldTheme {
                GameScreen(
                    state = state,
                    map = level.map,
                    report = report,
                    selection = selection,
                    onSelect = {},
                    onEndMonth = {},
                    onFeeChange = {},
                    onPlace = { _, _ -> null },
                    onRestart = {},
                    focus = focus,
                    showIntro = intro,
                )
            }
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
                BuildOrder.BuildPlant(PlantType.SOLAR, st.id, 100) to Quality.SOLID,
                BuildOrder.BuildPlant(PlantType.WIND, uw.id, 3000) to Quality.SOLID,
                BuildOrder.UpgradeTransformer(uw.id, 5000) to Quality.SHODDY,
            )
            for ((order, quality) in orders) {
                s = (GameEngine.place(s, order, quality) as PlaceResult.Placed).state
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

    @Test
    fun nextMonthButtonAdvancesTheGame() {
        val vm = GameViewModel(level)
        vm.dismissIntro()
        composeRule.setContent { WesterwaldTheme { GameRoute(vm) } }
        composeRule.onNodeWithText("Jan · Jahr 1").assertIsDisplayed()
        composeRule.onNodeWithText("Nächster Monat").performClick()
        composeRule.onNodeWithText("Feb · Jahr 1").assertIsDisplayed()
    }
}
