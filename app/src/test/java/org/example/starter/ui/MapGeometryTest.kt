package org.example.starter.ui

import org.example.starter.game.Line
import org.example.starter.game.Town
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapGeometryTest {
    private val towns = listOf(
        Town("a", "A", 0.0, 0.0, 1000, 10.0),
        Town("b", "B", 100.0, 0.0, 1000, 10.0),
        Town("c", "C", 100.0, 50.0, 1000, 10.0),
    )
    private val bounds = MapBounds.of(towns)
    private fun transform() = MapTransform(1000f, 600f, bounds, paddingPx = 50f)

    @Test
    fun allTownsFitIntoTheViewAtZoomOne() {
        val t = transform()
        for (town in towns) {
            assertTrue(t.screenX(town.xKm) in 50f..950f)
            assertTrue(t.screenY(town.yKm) in 50f..550f)
        }
    }

    @Test
    fun screenAndWorldAreInverse() {
        val t = transform().copy(zoom = 2.5f, panX = 33f, panY = -12f)
        val x = 37.0
        val y = 11.0
        assertEquals(x, t.worldX(t.screenX(x)), 1e-3)
        assertEquals(y, t.worldY(t.screenY(y)), 1e-3)
    }

    @Test
    fun pinchKeepsPointUnderFingerFixed() {
        val t = transform()
        val cx = 700f
        val cy = 200f
        val before = t.worldX(cx) to t.worldY(cy)
        val z = t.gesture(cx, cy, 0f, 0f, 3f)
        assertEquals(3f, z.zoom, 1e-6f)
        assertEquals(before.first, z.worldX(cx), 1e-3)
        assertEquals(before.second, z.worldY(cy), 1e-3)
    }

    @Test
    fun panMovesTheMap() {
        val t = transform()
        val moved = t.gesture(500f, 300f, 40f, -20f, 1f)
        assertEquals(t.screenX(10.0) + 40f, moved.screenX(10.0), 1e-3f)
        assertEquals(t.screenY(10.0) - 20f, moved.screenY(10.0), 1e-3f)
    }

    @Test
    fun zoomIsClamped() {
        val t = transform()
        assertEquals(MapTransform.MAX_ZOOM, t.gesture(0f, 0f, 0f, 0f, 100f).zoom, 1e-6f)
        assertEquals(MapTransform.MIN_ZOOM, t.gesture(0f, 0f, 0f, 0f, 0.001f).zoom, 1e-6f)
    }

    @Test
    fun tappingATownSelectsIt() {
        val t = transform()
        val b = towns[1]
        val hit = hitTown(towns, t, t.screenX(b.xKm) + 5, t.screenY(b.yKm) - 4) { 30f }
        assertEquals("b", hit?.id)
        assertNull(hitTown(towns, t, 500f, 560f) { 30f })
    }

    @Test
    fun tappingBesideALineSelectsTheLine() {
        val t = transform()
        val lines = listOf(Line(1, "a", "b", 50, 100.0), Line(2, "b", "c", 50, 50.0))
        val midX = (t.screenX(0.0) + t.screenX(100.0)) / 2
        val y = t.screenY(0.0)
        assertEquals(1, hitLine(lines, towns, t, midX, y + 10, 24f)?.id)
        assertNull(hitLine(lines, towns, t, midX, y + 200, 24f))
        assertNotNull(hitLine(lines, towns, t, t.screenX(100.0) + 5, (t.screenY(0.0) + t.screenY(50.0)) / 2, 24f))
    }

    @Test
    fun distanceToSegmentClampsAtEnds() {
        assertEquals(5f, distanceToSegment(-5f, 0f, 0f, 0f, 10f, 0f), 1e-4f)
        assertEquals(3f, distanceToSegment(5f, 3f, 0f, 0f, 10f, 0f), 1e-4f)
    }
}
