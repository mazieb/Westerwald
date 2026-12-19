package org.example.starter.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {

    private val noFailures = object : Random() {
        override fun nextBits(bitCount: Int): Int = 0.inv() ushr (32 - bitCount) // immer "groß": nie Ausfall
    }

    private fun twoTownLevel(
        plants: List<Plant>,
        fee: Int = Rules.REFERENCE_FEE,
        term: Int = 12,
        budget: Double = 200.0,
    ) = LevelConfig(
        name = "Test",
        towns = listOf(
            Town("a", "A", 0.0, 0.0, 10_000, 40.0),
            Town("b", "B", 20.0, 0.0, 10_000, 40.0),
        ),
        lines = listOf(Line(1, "a", "b", 100, 20.0)),
        plants = plants,
        startBudgetMio = budget,
        startFeePerMwh = fee,
        termMonths = term,
        demandGrowthPerMonth = 0.0,
    )

    private fun play(state: GameState, months: Int, random: Random = noFailures): GameState {
        var s = state
        repeat(months) { s = GameEngine.endMonth(s, random).state }
        return s
    }

    @Test
    fun startStateIsConsistent() {
        val s = GameEngine.start(SampleLevel.create())
        assertEquals(0, s.month)
        assertEquals(Outcome.RUNNING, s.outcome)
        assertEquals(5, s.towns.size)
        assertEquals(8, s.nextId)
        assertEquals(Rules.START_MOOD, s.averageMood, 1e-9)
    }

    @Test
    fun monthAdvancesAndMoneyIsEarned() {
        val s0 = GameEngine.start(twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 200))))
        val r = GameEngine.endMonth(s0, noFailures)
        assertEquals(1, r.state.month)
        assertTrue(r.report.revenueMio > 0)
        assertEquals(r.report.demandMw, r.report.servedMw)
        assertEquals(s0.budgetMio + r.report.netMio, r.state.budgetMio, 1e-9)
    }

    @Test
    fun orderDeductsMoneyAndProjectCompletes() {
        val s0 = GameEngine.start(twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 200))))
        val order = BuildOrder.BuildPlant(PlantType.SOLAR, "b", 10)
        val placed = (GameEngine.place(s0, order, Quality.SOLID) as PlaceResult.Placed).state
        assertEquals(s0.budgetMio - PlantType.SOLAR.buildCostPerMw * 10, placed.budgetMio, 1e-9)
        assertEquals(1, placed.projects.size)
        assertEquals(PlantType.SOLAR.buildMonths, placed.projects[0].monthsLeft)

        val done = play(placed, PlantType.SOLAR.buildMonths)
        assertTrue(done.projects.isEmpty())
        assertEquals(2, done.plants.size)
        assertEquals(PlantType.SOLAR, done.plants.last().type)
    }

    @Test
    fun shoddyWorkIsFasterButRiskier() {
        val s0 = GameEngine.start(twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 200))))
        val order = BuildOrder.BuildPlant(PlantType.COAL, "a", 50)
        val solid = (GameEngine.place(s0, order, Quality.SOLID) as PlaceResult.Placed).state.projects[0]
        val shoddy = (GameEngine.place(s0, order, Quality.SHODDY) as PlaceResult.Placed).state.projects[0]
        assertTrue(shoddy.monthsLeft < solid.monthsLeft)
        assertTrue(GameEngine.failureRisk(true, Quality.SHODDY) > GameEngine.failureRisk(true, Quality.SOLID))
        assertTrue(GameEngine.failureRisk(false, Quality.SHODDY) > GameEngine.failureRisk(false, Quality.SOLID))
    }

    @Test
    fun shoddyPlantsActuallyFailMoreOften() {
        fun failures(quality: Quality): Int {
            val rnd = Random(7)
            var s = GameEngine.start(twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 200, quality)), term = 10_000))
            var count = 0
            repeat(2_000) {
                val r = GameEngine.endMonth(s, rnd)
                count += r.report.events.count { it is GameEvent.PlantFailed }
                s = r.state.copy(budgetMio = 1_000.0) // nicht pleitegehen
            }
            return count
        }
        assertTrue(failures(Quality.SHODDY) > 3 * failures(Quality.SOLID))
    }

    @Test
    fun rejectsOrderWithoutMoney() {
        val s0 = GameEngine.start(twoTownLevel(emptyList(), budget = 1.0))
        val r = GameEngine.place(s0, BuildOrder.BuildPlant(PlantType.COAL, "a", 100), Quality.SOLID)
        assertEquals(PlaceResult.Rejected(RejectReason.NOT_ENOUGH_MONEY), r)
    }

    @Test
    fun rejectsInvalidOrders() {
        val s0 = GameEngine.start(twoTownLevel(emptyList()))
        assertEquals(
            PlaceResult.Rejected(RejectReason.UNKNOWN_TOWN),
            GameEngine.place(s0, BuildOrder.BuildPlant(PlantType.WIND, "x", 10), Quality.SOLID),
        )
        assertEquals(
            PlaceResult.Rejected(RejectReason.SAME_TOWN),
            GameEngine.place(s0, BuildOrder.BuildLine("a", "a", 10), Quality.SOLID),
        )
        assertEquals(
            PlaceResult.Rejected(RejectReason.INVALID_CAPACITY),
            GameEngine.place(s0, BuildOrder.BuildPlant(PlantType.WIND, "a", 0), Quality.SOLID),
        )
    }

    @Test
    fun finishedLineGetsLengthFromMap() {
        val s0 = GameEngine.start(twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 200))))
        val order = BuildOrder.BuildLine("a", "b", 50)
        val placed = (GameEngine.place(s0, order, Quality.SOLID) as PlaceResult.Placed).state
        val done = play(placed, placed.projects[0].monthsLeft)
        assertEquals(2, done.lines.size)
        assertEquals(20.0, done.lines.last().lengthKm, 1e-9)
    }

    @Test
    fun blackoutsHurtMood() {
        val withPower = play(GameEngine.start(twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 200)))), 6)
        val without = play(GameEngine.start(twoTownLevel(emptyList())), 6)
        assertTrue(without.averageMood < withPower.averageMood - 20)
    }

    @Test
    fun highFeesHurtMoodAndLowFeesDoNot() {
        val plants = listOf(Plant(2, PlantType.GAS, "a", 200))
        val normal = play(GameEngine.start(twoTownLevel(plants, fee = Rules.REFERENCE_FEE)), 8)
        val dear = play(GameEngine.start(twoTownLevel(plants, fee = 300)), 8)
        assertTrue(dear.averageMood < normal.averageMood - 10)
    }

    @Test
    fun coalDirtyForNeighboursToo() {
        fun moodOfB(type: PlantType): Double {
            val s = play(GameEngine.start(twoTownLevel(listOf(Plant(2, type, "a", 200)))), 8)
            return s.mood.getValue("b")
        }
        assertTrue(moodOfB(PlantType.COAL) < moodOfB(PlantType.GAS))
    }

    @Test
    fun seasonsChangeDemandAndRenewables() {
        assertTrue(PlantType.SOLAR.availability(6) > PlantType.SOLAR.availability(0))
        assertTrue(PlantType.WIND.availability(0) > PlantType.WIND.availability(6))
        val s0 = GameEngine.start(twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 200))))
        val winter = GameEngine.endMonth(s0, noFailures).report.demandMw
        val summer = GameEngine.endMonth(s0.copy(month = 6), noFailures).report.demandMw
        assertTrue(winter > summer)
    }

    @Test
    fun demandGrows() {
        val level = twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 200))).copy(demandGrowthPerMonth = 0.01)
        val s = play(GameEngine.start(level), 12)
        assertTrue(s.towns[0].baseDemandMw > 40.0 * 1.1)
    }

    @Test
    fun happyTermEndsWithReelection() {
        val s = play(GameEngine.start(twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 200)), term = 12)), 12)
        assertEquals(Outcome.REELECTED, s.outcome)
    }

    @Test
    fun blackoutTermEndsWithBeingVotedOut() {
        val s = play(GameEngine.start(twoTownLevel(emptyList(), term = 24, budget = 500.0)), 24)
        assertEquals(Outcome.VOTED_OUT, s.outcome)
    }

    @Test
    fun deepDebtEndsInBankruptcy() {
        val s0 = GameEngine.start(twoTownLevel(listOf(Plant(2, PlantType.COAL, "a", 500)), term = 100))
        val r = GameEngine.endMonth(s0.copy(budgetMio = -49.9, feePerMwh = 0), noFailures)
        assertEquals(Outcome.BANKRUPT, r.state.outcome)
    }

    @Test
    fun finishedGameIgnoresFurtherActions() {
        val s0 = GameEngine.start(twoTownLevel(emptyList())).copy(outcome = Outcome.VOTED_OUT)
        assertEquals(s0, GameEngine.endMonth(s0, noFailures).state)
        assertEquals(
            PlaceResult.Rejected(RejectReason.GAME_OVER),
            GameEngine.place(s0, BuildOrder.BuildPlant(PlantType.WIND, "a", 10), Quality.SOLID),
        )
    }

    @Test
    fun congestedLineIsReported() {
        // A erzeugt viel, B hat Bedarf, die Leitung (100 MW) reicht nicht für 160 MW Bedarf in B
        val level = twoTownLevel(listOf(Plant(2, PlantType.GAS, "a", 400))).copy(
            towns = listOf(
                Town("a", "A", 0.0, 0.0, 10_000, 10.0),
                Town("b", "B", 20.0, 0.0, 10_000, 160.0),
            ),
        )
        val report = GameEngine.endMonth(GameEngine.start(level), noFailures).report
        assertTrue(report.events.any { it is GameEvent.CongestedLine })
        assertTrue(report.events.any { it is GameEvent.Blackout })
        assertTrue(report.unservedMw > 0)
    }
}
