package io.github.mazieb.westerwald

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mazieb.westerwald.game.LevelLoader
import io.github.mazieb.westerwald.ui.GameRoute
import io.github.mazieb.westerwald.ui.GameViewModel
import io.github.mazieb.westerwald.ui.WesterwaldTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WesterwaldTheme {
                val assets = LocalContext.current.applicationContext.assets
                val viewModel: GameViewModel = viewModel(
                    factory = GameViewModel.factory {
                        LevelLoader.parse(assets.open("levels/goldhausen.json").bufferedReader().use { it.readText() })
                    },
                )
                GameRoute(viewModel)
            }
        }
    }
}
