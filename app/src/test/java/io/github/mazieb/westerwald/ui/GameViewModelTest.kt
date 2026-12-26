package io.github.mazieb.westerwald.ui

import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.LevelConfig
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.SaveStore
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.TestLevels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameViewModelTest {
    private val level: LevelConfig = TestLevels.goldhausen()
    private val ons = level.stations.first { it.kind == StationKind.SECONDARY }.id
    private val uw = level.stations.first { it.kind == StationKind.SUBSTATION }.id

    @Test
    fun endMonthAdvancesAndProducesReport() {
        val vm = GameViewModel(level)
        assertNull(vm.report)
        vm.endMonth()
        assertEquals(1, vm.state.month)
        assertNotNull(vm.report)
    }

    @Test
    fun daysAddUpToAMonthWithOneReport() {
        val vm = GameViewModel(level)
        repeat(19) { vm.nextDay() }
        assertNull(vm.report)
        vm.nextDay()
        assertEquals(1, vm.state.month)
        assertEquals(1, vm.history.size)
        while (vm.state.month == 1) vm.skip()
        assertEquals(2, vm.history.size)
    }

    @Test
    fun placingAnOrderCostsMoney() {
        val vm = GameViewModel(level)
        val before = vm.state.budgetMio
        assertNull(vm.place(BuildOrder.BuildPlant(PlantType.SOLAR, uw, 1000)))
        assertTrue(vm.state.budgetMio < before)
        assertEquals(1, vm.state.projects.size)
    }

    @Test
    fun tooExpensiveOrderIsRejected() {
        val vm = GameViewModel(level)
        assertEquals(RejectReason.NOT_ENOUGH_MONEY, vm.place(BuildOrder.BuildPlant(PlantType.COAL, uw, 50_000)))
        assertTrue(vm.state.projects.isEmpty())
    }

    @Test
    fun feeIsClampedToLimits() {
        val vm = GameViewModel(level)
        vm.setFee(10_000)
        assertEquals(300, vm.state.feePerMwh)
        vm.setFee(-5)
        assertEquals(0, vm.state.feePerMwh)
    }

    @Test
    fun restartResetsEverything() {
        val vm = GameViewModel(level)
        vm.select(Selection.OfStation(ons))
        vm.endMonth()
        vm.restart()
        assertEquals(0, vm.state.month)
        assertNull(vm.report)
        assertNull(vm.selection)
    }

    @Test
    fun introShowsAtStartAndAfterRestart() {
        val vm = GameViewModel(level)
        assertTrue(vm.showIntro)
        vm.dismissIntro()
        assertTrue(!vm.showIntro)
        vm.restart()
        assertTrue(vm.showIntro)
    }

    @Test
    fun savedGameContinuesAfterRestartOfTheApp() {
        val file = java.io.File.createTempFile("spielstand", ".json").apply { delete() }
        val vm = GameViewModel(level, SaveStore(file))
        vm.save()
        assertTrue("Vor dem ersten Zug gibt es nichts zu speichern", !file.exists())
        vm.dismissIntro()
        vm.endMonth()
        vm.save()
        val again = GameViewModel(level, SaveStore(file))
        assertEquals(vm.state, again.state)
        assertEquals(vm.report, again.report)
        assertEquals(1, again.history.size)
        assertTrue(!again.showIntro)
        file.delete()
    }

    @Test
    fun slotsKeepTheirOwnGames() {
        val dir = java.nio.file.Files.createTempDirectory("plaetze").toFile()
        val vm = GameViewModel(level, SaveStore(java.io.File(dir, "spielstand.json")))
        vm.dismissIntro()
        vm.endMonth()
        assertTrue(vm.saveTo(0))
        vm.endMonth()
        assertTrue(vm.saveTo(2))
        assertEquals(listOf(1, null, 2), vm.slots.map { it?.month })
        vm.restart(io.github.mazieb.westerwald.game.Scenario.FAST)
        assertEquals(io.github.mazieb.westerwald.game.Scenario.FAST, vm.state.scenario)
        assertTrue(vm.loadFrom(0))
        assertEquals(1, vm.state.month)
        assertEquals(1, vm.history.size)
        assertTrue(!vm.showIntro)
        assertTrue("Leerer Platz", !vm.loadFrom(1))
        assertEquals(1, vm.state.month)
        dir.deleteRecursively()
    }

    @Test
    fun historyCollectsReportsAndPolicyCanBeChanged() {
        val vm = GameViewModel(level)
        vm.endMonth()
        vm.setPolicy(io.github.mazieb.westerwald.game.Trend.PV, 3)
        vm.endMonth()
        assertEquals(2, vm.history.size)
        assertEquals(3, vm.state.policy[io.github.mazieb.westerwald.game.Trend.PV])
        vm.restart()
        assertTrue(vm.history.isEmpty())
    }
}
