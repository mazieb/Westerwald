package org.example.starter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import org.example.starter.ui.GameRoute
import org.example.starter.ui.GameViewModel
import org.example.starter.ui.StarterTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StarterTheme {
                val viewModel: GameViewModel = viewModel()
                GameRoute(viewModel)
            }
        }
    }
}
