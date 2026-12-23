package io.github.mazieb.westerwald.game

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveGameTest {
    @get:Rule val folder = TemporaryFolder()

    private val level = TestLevels.goldhausen()

    /** Ein Spiel mit laufenden Baustellen, Kredit, Regel, Forschung und einigen Jahren Verlauf. */
    private fun played(): SaveGame {
        val uw = level.stations.first { it.kind == StationKind.SUBSTATION }
        val ons = level.stations.first { it.kind == StationKind.SECONDARY }
        var s = GameEngine.start(level).copy(budgetMio = 100.0, termMonths = 999)
        for (o in listOf(
            BuildOrder.BuildPlant(PlantType.WIND, uw.id, 3000, Financing.LOAN), BuildOrder.UpgradeTransformer(ons.id, 200),
            BuildOrder.BuildLine(uw.id, ons.id, 1000), BuildOrder.UpgradeLine(s.lines.first().id, 1000),
        )) s = (GameEngine.place(s, o) as PlaceResult.Placed).state
        s = GameEngine.setRule(s, s.plants.first().id, PlantRule(LifeRule.REBUILD, PlantType.BATTERY, 2000))
        s = (GameEngine.research(s, Tech.entries.first { it.requires.isEmpty() && it.fromMonth == 0 }) as PlaceResult.Placed).state
        val random = Random(5)
        val history = mutableListOf<MonthReport>()
        var last: MonthReport? = null
        repeat(40) {
            val r = GameEngine.endMonth(s.copy(outcome = Outcome.RUNNING), random)
            s = r.state
            last = r.report
            history += r.report.totalsOnly()
        }
        s = (GameEngine.place(s.copy(budgetMio = 100.0, outcome = Outcome.RUNNING), BuildOrder.BuildPlant(PlantType.GAS, uw.id, 2000)) as PlaceResult.Placed).state
        return SaveGame(s, last, history)
    }

    @Test fun savedGameComesBackIdenticalAndPlaysOnTheSame() {
        val store = SaveStore(File(folder.root, "spiel.json"))
        val game = played()
        assertTrue(store.save(game))
        val back = store.load(level.name)!!
        assertEquals(game, back)
        assertEquals(GameEngine.endMonth(game.state, Random(1)), GameEngine.endMonth(back.state, Random(1)))
    }

    @Test fun missingBrokenOrForeignSavesAreIgnored() {
        val file = File(folder.root, "spiel.json")
        val store = SaveStore(file)
        assertNull(store.load(level.name))
        file.writeText("{ kaputt")
        assertNull(store.load(level.name))
        store.save(SaveGame(GameEngine.start(level)))
        assertNull(store.load("Anderes Level"))
        store.save(SaveGame(GameEngine.start(level), version = 99))
        assertNull(store.load(level.name))
    }

    /** Spätere Versionen dürfen Felder ergänzen oder entfernen, ohne alte Spielstände zu verlieren. */
    @Test fun toleratesUnknownAndMissingFields() {
        val file = File(folder.root, "spiel.json")
        val store = SaveStore(file)
        store.save(SaveGame(GameEngine.start(level)))
        file.writeText(file.readText().replaceFirst("\"state\":{", "\"state\":{\"altesFeld\":3,").replaceFirst("\"zone\":0,", ""))
        assertEquals(GameEngine.start(level), store.load(level.name)!!.state)
    }
}
