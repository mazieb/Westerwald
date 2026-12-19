package org.example.starter

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class HomeScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun counterIncrements() {
        composeRule.onNodeWithText("Zähler: 0").assertIsDisplayed()
        composeRule.onNodeWithText("Hochzählen").performClick()
        composeRule.onNodeWithText("Zähler: 1").assertIsDisplayed()
    }
}
