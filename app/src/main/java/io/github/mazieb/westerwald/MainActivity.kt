package io.github.mazieb.westerwald

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mazieb.westerwald.game.LevelLoader
import io.github.mazieb.westerwald.game.SaveStore
import io.github.mazieb.westerwald.ui.GameRoute
import io.github.mazieb.westerwald.ui.GameViewModel
import io.github.mazieb.westerwald.ui.WesterwaldTheme
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WesterwaldTheme {
                val assets = LocalContext.current.applicationContext.assets
                val viewModel: GameViewModel = viewModel(
                    factory = GameViewModel.factory(SaveStore(File(filesDir, "spielstand.json"))) {
                        fun read(name: String) = assets.open("levels/$name").bufferedReader().use { it.readText() }
                        LevelLoader.parse(read("goldhausen.json"), read("goldhausen-terrain.json"))
                    },
                )
                LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.save() }
                GameRoute(viewModel)
            }
        }
    }
}
