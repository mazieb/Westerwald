package io.github.mazieb.westerwald.ui

import io.github.mazieb.westerwald.game.Bounds
import io.github.mazieb.westerwald.game.Line
import io.github.mazieb.westerwald.game.Station
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.Voltage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapGeometryTest {
    private val bounds = Bounds(-500.0, 500.0, -300.0, 300.0)
    private val t = MapTransform.fit(bounds, 1000f, 600f, 50f)

    @Test
    fun fitShowsWholeBoundsWithPadding() {
        assertTrue(t.screenX(bounds.west) >= 49f)
        assertTrue(t.screenX(bounds.east) <= 951f)
        assertTrue(t.screenY(bounds.south) <= 551f)
        assertTrue(t.screenY(bounds.north) >= 49f)
    }

    @Test
    fun northIsUpOnTheScreen() {
        assertTrue(t.screenY(100.0) < t.screenY(-100.0))
        assertTrue(t.screenX(100.0) > t.screenX(-100.0))
    }

    @Test
    fun screenAndWorldAreInverse() {
        val z = t.copy(centerX = 120.0, centerY = -40.0, pxPerM = 3.3f)
        assertEquals(37.0, z.worldX(z.screenX(37.0)), 1e-3)
        assertEquals(-11.0, z.worldY(z.screenY(-11.0)), 1e-3)
    }

    @Test
    fun pinchKeepsPointUnderFingerFixed() {
        val wx = t.worldX(700f)
        val wy = t.worldY(200f)
        val z = t.gesture(700f, 200f, 0f, 0f, 2f, 0.01f, 100f)
        assertEquals(wx, z.worldX(700f), 1e-3)
        assertEquals(wy, z.worldY(200f), 1e-3)
        assertEquals(t.pxPerM * 2, z.pxPerM, 1e-4f)
    }

    @Test
    fun panMovesTheMapWithTheFinger() {
        val wx = t.worldX(300f)
        val z = t.gesture(300f, 300f, 40f, -25f, 1f, 0.01f, 100f)
        assertEquals(340f, z.screenX(wx), 1e-2f)
    }

    @Test
    fun zoomIsClamped() {
        assertEquals(5f, t.gesture(0f, 0f, 0f, 0f, 1000f, 0.01f, 5f).pxPerM, 0f)
        assertEquals(0.5f, t.gesture(0f, 0f, 0f, 0f, 0.0001f, 0.5f, 5f).pxPerM, 0f)
    }

    @Test
    fun metersPerDpGetsSmallerWhenZoomingIn() {
        val z = t.gesture(500f, 300f, 0f, 0f, 4f, 0.01f, 100f)
        assertTrue(z.metersPerDp(2f) < t.metersPerDp(2f))
        assertEquals(2f / t.pxPerM, t.metersPerDp(2f), 1e-4f)
    }

    private val a = Station("a", StationKind.SECONDARY, "A", 0.0, 0.0, 100)
    private val b = Station("b", StationKind.SECONDARY, "B", 200.0, 0.0, 100)
    private val tf = MapTransform(1000f, 600f, 100.0, 0.0, 2f)

    @Test
    fun hitStationPicksNearest() {
        assertEquals("b", hitStation(listOf(a, b), tf, tf.screenX(195.0), tf.screenY(3.0), 30f)?.id)
        assertNull(hitStation(listOf(a, b), tf, tf.screenX(100.0), tf.screenY(100.0), 30f))
    }

    @Test
    fun hitLineFollowsThePathNotJustTheEnds() {
        // Knick nach Norden: die Leitung liegt bei x=100 oben, nicht auf der Geraden a-b.
        val bent = Line(1, Voltage.MV, "a", "b", 1000, 400.0, doubleArrayOf(0.0, 0.0, 100.0, 100.0, 200.0, 0.0))
        assertNotNull(hitLine(listOf(bent), tf, tf.screenX(100.0), tf.screenY(98.0), 20f))
        assertNull(hitLine(listOf(bent), tf, tf.screenX(100.0), tf.screenY(0.0), 20f))
    }

    @Test
    fun hitLineIgnoresInvisibleLines() {
        val l = Line(1, Voltage.MV, "a", "b", 1000, 200.0, doubleArrayOf(0.0, 0.0, 200.0, 0.0))
        assertNull(hitLine(listOf(l), tf, tf.screenX(100.0), tf.screenY(0.0), 20f) { false })
    }

    @Test
    fun distanceToSegmentBasics() {
        assertEquals(5f, distanceToSegment(5f, 5f, 0f, 0f, 10f, 0f), 1e-4f)
        assertEquals(5f, distanceToSegment(-3f, 4f, 0f, 0f, 10f, 0f), 1e-4f)
        assertEquals(5f, distanceToSegment(3f, 4f, 0f, 0f, 0f, 0f), 1e-4f)
    }
}
