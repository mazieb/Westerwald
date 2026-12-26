package io.github.mazieb.westerwald

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class GameScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun nextDayAdvancesTheDate() {
        composeRule.onNodeWithText("Los geht's").performClick()
        composeRule.onNodeWithText("Jan · Jahr 1 · Mo, Woche 1", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Nächster Tag").performClick()
        composeRule.onNodeWithText("Jan · Jahr 1 · Di, Woche 1", substring = true).assertIsDisplayed()
    }
}
