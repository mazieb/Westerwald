package io.github.mazieb.westerwald.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelLoaderTest {
    private val level = TestLevels.goldhausen()

    @Test fun hasAllThreeVoltageLevels() {
        assertEquals(1, level.stations.count { it.kind == StationKind.INFEED })
        assertEquals(1, level.stations.count { it.kind == StationKind.SUBSTATION })
        assertTrue(level.stations.count { it.kind == StationKind.SECONDARY } >= 6)
        assertTrue(level.lines.any { it.voltage == Voltage.HV })
        assertTrue(level.lines.any { it.voltage == Voltage.MV })
    }

    @Test fun linesConnectKnownStationsWithMatchingVoltage() {
        val byId = level.stations.associateBy { it.id }
        for (l in level.lines) {
            val a = assertNotNull(byId[l.from]).let { byId.getValue(l.from) }
            val b = byId.getValue(l.to)
            assertEquals("Leitung ${l.id}", l.voltage, Placement.lineVoltage(a.kind, b.kind))
            assertTrue(l.lengthM > 0)
        }
    }

    @Test fun everyStationIsConnected() {
        val reach = mutableSetOf(level.stations.first { it.kind == StationKind.INFEED }.id)
        var changed = true
        while (changed) {
            changed = false
            for (l in level.lines) {
                if ((l.from in reach) != (l.to in reach)) { reach += l.from; reach += l.to; changed = true }
            }
        }
        assertEquals(level.stations.map { it.id }.toSet(), reach)
    }

    @Test fun buildingsReferenceExistingStationsAndCarryLoad() {
        val ids = level.stations.map { it.id }.toSet()
        val withLoad = level.map.buildings.filter { it.peakKw > 0 }
        assertTrue(withLoad.size > 300)
        assertTrue(withLoad.all { it.stationId == null || it.stationId in ids })
    }
}
