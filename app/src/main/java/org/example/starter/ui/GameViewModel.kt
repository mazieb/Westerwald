package org.example.starter.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import org.example.starter.game.BuildOrder
import org.example.starter.game.GameEngine
import org.example.starter.game.GameState
import org.example.starter.game.MonthReport
import org.example.starter.game.PlaceResult
import org.example.starter.game.Quality
import org.example.starter.game.RejectReason
import org.example.starter.game.SampleLevel

/** Was auf der Karte gerade ausgewählt ist. */
sealed interface Selection {
    data class OfTown(val id: String) : Selection
    data class OfLine(val id: Int) : Selection
}

class GameViewModel : ViewModel() {
    var state by mutableStateOf(newGame())
        private set
    var report by mutableStateOf<MonthReport?>(null)
        private set
    var selection by mutableStateOf<Selection?>(null)
        private set

    fun select(value: Selection?) {
        selection = value
    }

    fun endMonth() {
        val result = GameEngine.endMonth(state)
        state = result.state
        report = result.report
    }

    fun setFee(fee: Int) {
        state = GameEngine.setFee(state, fee)
    }

    /** Gibt null zurück, wenn der Auftrag angenommen wurde, sonst den Ablehnungsgrund. */
    fun place(order: BuildOrder, quality: Quality): RejectReason? =
        when (val r = GameEngine.place(state, order, quality)) {
            is PlaceResult.Placed -> {
                state = r.state
                null
            }
            is PlaceResult.Rejected -> r.reason
        }

    fun restart() {
        state = newGame()
        report = null
        selection = null
    }

    private fun newGame(): GameState = GameEngine.start(SampleLevel.create())
}
