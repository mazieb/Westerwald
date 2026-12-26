package io.github.mazieb.westerwald.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import io.github.mazieb.westerwald.game.CustomerGroup
import io.github.mazieb.westerwald.game.Contracts
import io.github.mazieb.westerwald.game.Contract
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.Economy
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.DayStep
import io.github.mazieb.westerwald.game.Workdays
import io.github.mazieb.westerwald.game.Tech
import io.github.mazieb.westerwald.game.LevelConfig
import io.github.mazieb.westerwald.game.Measure
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.SaveGame
import io.github.mazieb.westerwald.game.SaveStore
import io.github.mazieb.westerwald.game.Scenario
import io.github.mazieb.westerwald.game.SlotInfo
import io.github.mazieb.westerwald.game.Society
import io.github.mazieb.westerwald.game.PlaceResult
import io.github.mazieb.westerwald.game.PlantRule
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.Trend
import kotlin.random.Random

/** Was auf der Karte gerade ausgewählt ist. */
sealed interface Selection {
    data class OfStation(val id: String) : Selection
    data class OfLine(val id: Int) : Selection
    data class OfSettlement(val id: Int) : Selection
}

class GameViewModel(val level: LevelConfig, private val store: SaveStore? = null) : ViewModel() {
    private val saved = store?.load(level.name)

    private fun seeded(s: GameState) = Workdays.seeded(s, Random.nextLong(1, Long.MAX_VALUE))

    var state by mutableStateOf(seeded(saved?.state ?: GameEngine.start(level)))
        private set
    var report by mutableStateOf(saved?.report)
        private set
    var selection by mutableStateOf<Selection?>(null)
        private set
    var showIntro by mutableStateOf(saved == null)
        private set

    /** Summen aller bisher gespielten Monate für das Kostenmenü. */
    val history = mutableStateListOf<MonthReport>().apply { saved?.history?.let(::addAll) }

    /** Speichert den Spielstand. Wird aufgerufen, sobald die App in den Hintergrund geht. */
    fun save() {
        if (!showIntro) store?.save(SaveGame(state, report, history.toList()))
    }

    /** Belegung der Speicherplätze. Wird erst gelesen, wenn das Spielmenü aufgeht. */
    var slots by mutableStateOf<List<SlotInfo?>>(List(SLOTS) { null })
        private set

    fun readSlots() {
        slots = List(SLOTS) { store?.slotInfo(it + 1, level.name) }
    }

    fun saveTo(slot: Int): Boolean {
        val ok = store?.saveSlot(slot + 1, SaveGame(state, report, history.toList())) ?: false
        readSlots()
        return ok
    }

    fun loadFrom(slot: Int): Boolean {
        val game = store?.loadSlot(slot + 1, level.name) ?: return false
        state = seeded(game.state)
        report = game.report
        history.clear()
        history += game.history
        selection = null
        showIntro = false
        save()
        return true
    }

    fun dismissIntro() {
        showIntro = false
    }

    fun select(value: Selection?) {
        selection = value
    }

    /** Rechnet einen ganzen Monat auf einmal, ohne Tagesgeschäft. Nur für Tests. */
    internal fun endMonth() {
        val result = GameEngine.endMonth(state)
        state = result.state
        report = result.report
        history += result.report.totalsOnly()
    }

    fun nextDay() = take(Workdays.nextDay(state))

    /** Spult vor, bis etwas eine Entscheidung braucht oder der Monat endet. */
    fun skip() = take(Workdays.skip(state))

    private fun take(step: DayStep) {
        state = step.state
        step.month?.let {
            report = it
            history += it.totalsOnly()
        }
    }

    /** Eine Entscheidung im Tagesgeschäft. */
    fun decide(change: (GameState) -> GameState) {
        state = change(state)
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

    fun setContract(group: CustomerGroup, contract: Contract) {
        state = GameEngine.setContract(state, group, contract)
    }

    fun fairContracts() {
        state = Contracts.fair(state)
    }

    fun setFee(fee: Int) {
        state = GameEngine.setFee(state, fee)
    }

    /** Gibt null zurück, wenn der Auftrag angenommen wurde, sonst den Ablehnungsgrund. */
    fun place(order: BuildOrder): RejectReason? =
        when (val r = GameEngine.place(state, order)) {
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

    fun restart(scenario: Scenario = Scenario.STEADY) {
        state = seeded(GameEngine.start(level, scenario))
        report = null
        selection = null
        history.clear()
        showIntro = true
    }

    companion object {
        const val SLOTS = 3

        fun factory(store: SaveStore, loadLevel: () -> LevelConfig): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                GameViewModel(loadLevel(), store) as T
        }
    }
}
