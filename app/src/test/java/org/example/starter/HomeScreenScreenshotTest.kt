package org.example.starter

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.example.starter.ui.HomeScreen
import org.example.starter.ui.StarterTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Rendert den Startbildschirm ohne Emulator und speichert ein PNG
 * unter app/build/outputs/roborazzi/ (CI lädt es als Artifact hoch).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
class HomeScreenScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homeScreen() {
        composeRule.setContent {
            StarterTheme(darkTheme = false) { HomeScreen() }
        }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/home_screen.png")
    }
}
