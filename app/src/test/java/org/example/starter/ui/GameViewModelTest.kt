package org.example.starter.ui

import org.example.starter.game.BuildOrder
import org.example.starter.game.PlantType
import org.example.starter.game.Quality
import org.example.starter.game.RejectReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameViewModelTest {

    @Test
    fun endMonthAdvancesAndProducesReport() {
        val vm = GameViewModel()
        assertNull(vm.report)
        vm.endMonth()
        assertEquals(1, vm.state.month)
        assertNotNull(vm.report)
    }

    @Test
    fun placingAnOrderCostsMoney() {
        val vm = GameViewModel()
        val before = vm.state.budgetMio
        val reason = vm.place(BuildOrder.BuildPlant(PlantType.SOLAR, "altdorf", 20), Quality.SOLID)
        assertNull(reason)
        assertTrue(vm.state.budgetMio < before)
        assertEquals(1, vm.state.projects.size)
    }

    @Test
    fun tooExpensiveOrderIsRejected() {
        val vm = GameViewModel()
        val reason = vm.place(BuildOrder.BuildPlant(PlantType.COAL, "altdorf", 500), Quality.SOLID)
        assertEquals(RejectReason.NOT_ENOUGH_MONEY, reason)
        assertTrue(vm.state.projects.isEmpty())
    }

    @Test
    fun feeIsClampedToLimits() {
        val vm = GameViewModel()
        vm.setFee(10_000)
        assertEquals(300, vm.state.feePerMwh)
        vm.setFee(-5)
        assertEquals(0, vm.state.feePerMwh)
    }

    @Test
    fun restartResetsEverything() {
        val vm = GameViewModel()
        vm.select(Selection.OfTown("altdorf"))
        vm.endMonth()
        vm.restart()
        assertEquals(0, vm.state.month)
        assertNull(vm.report)
        assertNull(vm.selection)
    }
}
