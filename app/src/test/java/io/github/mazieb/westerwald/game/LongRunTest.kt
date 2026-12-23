package io.github.mazieb.westerwald.game

import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import kotlin.random.Random

/** Spielfluss über Jahrzehnte: automatische Spieler durch viele Amtszeiten und alle Weltlagen. */
class LongRunTest {
    private val level = TestLevels.goldhausen()

    private fun runs(style: Style, seeds: IntRange, terms: Int, scenario: Scenario? = null) =
        seeds.toList().parallelStream()
            .map { SimPlayers.play(GameEngine.start(level, scenario ?: Scenario.STEADY), style, it, terms, scenario).first }.toList()

    private fun List<List<SimPlayers.Term>>.survived(term: Int) = count { it.size >= term && it[term - 1].outcome == Outcome.REELECTED }

    @Test fun planningAheadBeatsWaiting() {
        val idle = runs(Style.IDLE, 1..8, 5)
        val casual = runs(Style.CASUAL, 1..8, 5)
        val green = runs(Style.GREEN, 1..8, 5)
        val text = "untätig ${idle.survived(5)}, gemächlich ${casual.survived(5)}, grün ${green.survived(5)} von 8 nach 20 Jahren"
        assertTrue(text, idle.survived(5) <= 1)
        assertTrue(text, casual.survived(5) >= 4)
        assertTrue(text, green.survived(5) >= 6)
    }

    @Test fun everyScenarioIsPlayableForDecades() {
        for (sc in Scenario.entries) {
            val r = runs(Style.GREEN, 1..4, 4, sc)
            assertTrue("$sc: ${r.map { it.last().outcome }}", r.survived(4) >= 2)
        }
    }

    @Test fun valuesStayInRangeForFortyYears() {
        for (t in runs(Style.GREEN, 1..3, 10).flatten()) {
            assertTrue("Last ${t.demandMw} MW", t.demandMw in 4.0..250.0)
            assertTrue("Budget ${t.budget}", t.budget.isFinite() && t.budget < 200)
            assertTrue("Gebühr ${t.fee}", t.fee in 60..Rules.MAX_FEE)
        }
    }

    /** Große Auswertung für die Abstimmung, nur mit Umgebungsvariable BALANCE. */
    @Test fun printBalance() {
        Assume.assumeTrue(System.getenv("BALANCE") != null)
        val seeds = 1..(System.getenv("SEEDS")?.toInt() ?: 12)
        for (style in Style.entries) println(SimPlayers.table(style.name, runs(style, seeds, 10), 10).prependIndent("BAL "))
    }

    @Test fun printScenarios() {
        Assume.assumeTrue(System.getenv("BALANCE") != null)
        for (sc in Scenario.entries) {
            for (style in listOf(Style.CASUAL, Style.GREEN, Style.FOSSIL)) {
                val r = runs(style, 1..12, 10, sc)
                println("SCN %-8s %-7s wiedergewählt nach 4/12/24/40 Jahren: %d %d %d %d von 12".format(sc, style, r.survived(1), r.survived(3), r.survived(6), r.survived(10)))
            }
            var s = GameEngine.start(level, sc); val rnd = Random(3); val count = sortedMapOf<String, Int>(); val row = StringBuilder()
            repeat(480) {
                val (m, news) = Economy.step(s, rnd)
                s = s.copy(market = m, month = s.month + 1)
                news.forEach { n -> count[n.title] = (count[n.title] ?: 0) + 1 }
                if (s.month in listOf(12, 48, 120, 240, 480)) row.append("| J${s.month / 12}: Import ${Economy.importPrice(s)} Gas ${Economy.marginalCost(s, PlantType.GAS)} Kohle ${Economy.marginalCost(s, PlantType.COAL)} CO2 ${Economy.co2Eur(s)} Lohn %.2f Solar %.2f Entgelt %.0f fair ${s.fairFee} ".format(m.wage, Economy.plantCostFactor(s, PlantType.SOLAR), Economy.gridFeeEur(s)))
            }
            println("SCN $sc $row")
            println("SCN $sc Ereignisse in 40 Jahren: ${count.values.sum()} $count")
        }
    }
}
