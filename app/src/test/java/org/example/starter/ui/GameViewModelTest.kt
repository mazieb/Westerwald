package org.example.starter.ui

import org.example.starter.game.BuildOrder
import org.example.starter.game.LevelConfig
import org.example.starter.game.PlantType
import org.example.starter.game.Quality
import org.example.starter.game.RejectReason
import org.example.starter.game.StationKind
import org.example.starter.game.TestLevels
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
    fun placingAnOrderCostsMoney() {
        val vm = GameViewModel(level)
        val before = vm.state.budgetMio
        assertNull(vm.place(BuildOrder.BuildPlant(PlantType.SOLAR, ons, 20), Quality.SOLID))
        assertTrue(vm.state.budgetMio < before)
        assertEquals(1, vm.state.projects.size)
    }

    @Test
    fun tooExpensiveOrderIsRejected() {
        val vm = GameViewModel(level)
        assertEquals(RejectReason.NOT_ENOUGH_MONEY, vm.place(BuildOrder.BuildPlant(PlantType.COAL, uw, 50_000), Quality.SOLID))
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
}
