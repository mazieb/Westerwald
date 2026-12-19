package org.example.starter.game

import org.junit.Assert.assertEquals
import org.junit.Test

class PowerFlowTest {

    private fun supply(id: Int, node: String, mw: Int, cost: Int = 0) =
        PowerFlow.Supply(id, node, mw, cost)

    @Test
    fun plantInSameTownCoversDemand() {
        val r = PowerFlow.solve(mapOf("a" to 30), listOf(supply(1, "a", 50)), emptyList())
        assertEquals(30, r.servedMw["a"])
        assertEquals(0, r.unservedMw["a"])
        assertEquals(30, r.producedMw[1])
    }

    @Test
    fun lineCapacityLimitsTransport() {
        val r = PowerFlow.solve(
            demandMw = mapOf("a" to 0, "b" to 80),
            supplies = listOf(supply(1, "a", 100)),
            lines = listOf(PowerFlow.LineCap(10, "a", "b", 50)),
        )
        assertEquals(50, r.servedMw["b"])
        assertEquals(30, r.unservedMw["b"])
        assertEquals(50, r.lineLoadMw[10])
        assertEquals(50, r.producedMw[1])
    }

    @Test
    fun transportWorksInBothDirections() {
        val r = PowerFlow.solve(
            demandMw = mapOf("a" to 40, "b" to 0),
            supplies = listOf(supply(1, "b", 100)),
            lines = listOf(PowerFlow.LineCap(10, "a", "b", 60)),
        )
        assertEquals(40, r.servedMw["a"])
        assertEquals(40, r.lineLoadMw[10])
    }

    @Test
    fun cheapPlantsRunFirst() {
        val r = PowerFlow.solve(
            demandMw = mapOf("a" to 60),
            supplies = listOf(supply(1, "a", 50, cost = 0), supply(2, "a", 50, cost = 90)),
            lines = emptyList(),
        )
        assertEquals(50, r.producedMw[1])
        assertEquals(10, r.producedMw[2])
        assertEquals(60, r.servedMw["a"])
    }

    @Test
    fun noSupplyMeansNoPower() {
        val r = PowerFlow.solve(mapOf("a" to 10, "b" to 5), emptyList(), emptyList())
        assertEquals(10, r.unservedMw["a"])
        assertEquals(5, r.unservedMw["b"])
    }

    @Test
    fun disconnectedTownIsNotServed() {
        val r = PowerFlow.solve(
            demandMw = mapOf("a" to 10, "b" to 10),
            supplies = listOf(supply(1, "a", 100)),
            lines = emptyList(),
        )
        assertEquals(10, r.servedMw["a"])
        assertEquals(0, r.servedMw["b"])
    }

    @Test
    fun routesAroundACongestedLine() {
        // a -> b direkt nur 10 MW, Umweg a -> c -> b mit 30 MW
        val r = PowerFlow.solve(
            demandMw = mapOf("a" to 0, "b" to 40, "c" to 0),
            supplies = listOf(supply(1, "a", 100)),
            lines = listOf(
                PowerFlow.LineCap(1, "a", "b", 10),
                PowerFlow.LineCap(2, "a", "c", 30),
                PowerFlow.LineCap(3, "c", "b", 30),
            ),
        )
        assertEquals(40, r.servedMw["b"])
        assertEquals(10, r.lineLoadMw[1])
        assertEquals(30, r.lineLoadMw[2])
    }
}
