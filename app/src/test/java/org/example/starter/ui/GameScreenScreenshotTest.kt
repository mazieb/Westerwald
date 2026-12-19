package org.example.starter.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import kotlin.random.Random
import org.example.starter.game.BuildOrder
import org.example.starter.game.GameEngine
import org.example.starter.game.GameState
import org.example.starter.game.MonthReport
import org.example.starter.game.PlaceResult
import org.example.starter.game.PlantType
import org.example.starter.game.Quality
import org.example.starter.game.SampleLevel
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

    private fun show(state: GameState, report: MonthReport?, selection: Selection?) {
        composeRule.setContent {
            StarterTheme(darkTheme = false) {
                GameScreen(
                    state = state,
                    report = report,
                    selection = selection,
                    onSelect = {},
                    onEndMonth = {},
                    onFeeChange = {},
                    onPlace = { _, _ -> null },
                    onRestart = {},
                )
            }
        }
    }

    private fun capture(name: String) {
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun played(months: Int, prepare: (GameState) -> GameState = { it }): Pair<GameState, MonthReport?> {
        var state = prepare(GameEngine.start(SampleLevel.create()))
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
        show(GameEngine.start(SampleLevel.create()), null, null)
        capture("game_start")
    }

    @Test
    fun afterAWinterWithTownSelected() {
        // 12 Monate nichts tun: Engpässe im Winter, Stimmung sinkt
        val (state, report) = played(11)
        show(state, report, Selection.OfTown("cronau"))
        capture("game_town_selected")
    }

    @Test
    fun lineSelectedWithConstructionSites() {
        val (state, report) = played(3) { s0 ->
            var s = s0
            val orders = listOf(
                BuildOrder.BuildPlant(PlantType.SOLAR, "dietental", 40) to Quality.SOLID,
                BuildOrder.BuildLine("altdorf", "dietental", 40) to Quality.SHODDY,
                BuildOrder.BuildPlant(PlantType.WIND, "cronau", 40) to Quality.SOLID,
            )
            for ((order, quality) in orders) {
                s = (GameEngine.place(s, order, quality) as PlaceResult.Placed).state
            }
            s
        }
        show(state, report, Selection.OfLine(2))
        capture("game_construction")
    }

    @Test
    fun nextMonthButtonAdvancesTheGame() {
        val vm = GameViewModel()
        composeRule.setContent { StarterTheme(darkTheme = false) { GameRoute(vm) } }
        composeRule.onNodeWithText("Jan · Jahr 1").assertIsDisplayed()
        composeRule.onNodeWithText("Nächster Monat").performClick()
        composeRule.onNodeWithText("Feb · Jahr 1").assertIsDisplayed()
    }
}
