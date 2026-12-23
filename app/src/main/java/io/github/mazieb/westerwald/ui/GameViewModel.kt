package io.github.mazieb.westerwald.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.Economy
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Tech
import io.github.mazieb.westerwald.game.LevelConfig
import io.github.mazieb.westerwald.game.Measure
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.Scenario
import io.github.mazieb.westerwald.game.Society
import io.github.mazieb.westerwald.game.PlaceResult
import io.github.mazieb.westerwald.game.PlantRule
import io.github.mazieb.westerwald.game.Quality
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.Trend

/** Was auf der Karte gerade ausgewählt ist. */
sealed interface Selection {
    data class OfStation(val id: String) : Selection
    data class OfLine(val id: Int) : Selection
    data class OfSettlement(val id: Int) : Selection
}

class GameViewModel(val level: LevelConfig) : ViewModel() {
    var state by mutableStateOf(GameEngine.start(level))
        private set
    var report by mutableStateOf<MonthReport?>(null)
        private set
    var selection by mutableStateOf<Selection?>(null)
        private set
    var showIntro by mutableStateOf(true)
        private set

    /** Berichte aller bisher gespielten Monate für das Kostenmenü. */
    val history = mutableStateListOf<MonthReport>()

    fun dismissIntro() {
        showIntro = false
    }

    fun select(value: Selection?) {
        selection = value
    }

    fun endMonth() {
        val result = GameEngine.endMonth(state)
        state = result.state
        report = result.report
        history += result.report
    }

    fun setPolicy(trend: Trend, level: Int) {
        state = GameEngine.setPolicy(state, trend, level)
    }

    fun measure(m: Measure): RejectReason? = when (val r = Society.applyMeasure(state, m)) {
        is PlaceResult.Placed -> {
            state = r.state
            null
        }
        is PlaceResult.Rejected -> r.reason
    }

    fun research(t: Tech): RejectReason? = when (val r = GameEngine.research(state, t)) {
        is PlaceResult.Placed -> {
            state = r.state
            null
        }
        is PlaceResult.Rejected -> r.reason
    }

    fun zone(accept: Boolean) {
        state = GameEngine.answerZone(state, accept)
    }

    fun setRule(plantId: Int, rule: PlantRule) {
        state = GameEngine.setRule(state, plantId, rule)
    }

    fun setAutomation(repair: Boolean, reserveMio: Double) {
        state = GameEngine.setAutomation(state, repair, reserveMio)
    }

    fun takeLoan() {
        state = Economy.takeBankLoan(state)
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

    /** Nach der Wiederwahl geht es mit demselben Netz in die nächste Amtszeit, aber die Weltlage ändert sich. */
    fun nextRound() {
        state = GameEngine.nextTerm(state, (Scenario.entries - state.scenario).random())
        selection = null
    }

    fun restart() {
        state = GameEngine.start(level)
        report = null
        selection = null
        history.clear()
        showIntro = true
    }

    companion object {
        fun factory(loadLevel: () -> LevelConfig): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                GameViewModel(loadLevel()) as T
        }
    }
}
