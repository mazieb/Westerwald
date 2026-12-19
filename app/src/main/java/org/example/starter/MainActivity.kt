package org.example.starter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import org.example.starter.game.LevelLoader
import org.example.starter.ui.GameRoute
import org.example.starter.ui.GameViewModel
import org.example.starter.ui.StarterTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StarterTheme {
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
