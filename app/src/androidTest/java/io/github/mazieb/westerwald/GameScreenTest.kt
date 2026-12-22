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
    fun nextMonthAdvancesTheDate() {
        composeRule.onNodeWithText("Los geht's").performClick()
        composeRule.onNodeWithText("Jan · Jahr 1", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Nächster Monat").performClick()
        composeRule.onNodeWithText("Feb · Jahr 1", substring = true).assertIsDisplayed()
    }
}
