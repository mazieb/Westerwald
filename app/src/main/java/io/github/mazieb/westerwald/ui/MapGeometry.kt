package io.github.mazieb.westerwald.ui

import kotlin.math.hypot
import kotlin.math.min
import io.github.mazieb.westerwald.game.Bounds
import io.github.mazieb.westerwald.game.Line
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.Station

/**
 * Umrechnung zwischen Weltkoordinaten in Metern (x nach Osten, y nach Norden) und Bildschirmpixeln.
 * Der Bildschirmmittelpunkt zeigt auf ([centerX], [centerY]), [pxPerM] ist der Maßstab.
 */
data class MapTransform(
    val widthPx: Float,
    val heightPx: Float,
    val centerX: Double,
    val centerY: Double,
    val pxPerM: Float,
) {
    fun screenX(x: Double): Float = ((x - centerX) * pxPerM + widthPx / 2f).toFloat()
    fun screenY(y: Double): Float = ((centerY - y) * pxPerM + heightPx / 2f).toFloat()
    fun worldX(sx: Float): Double = (sx - widthPx / 2f) / pxPerM + centerX
    fun worldY(sy: Float): Double = centerY - (sy - heightPx / 2f) / pxPerM

    /** Meter pro dp: der Maßstab für die Detailstufen, unabhängig von der Bildschirmdichte. */
    fun metersPerDp(density: Float): Float = density / pxPerM

    /** Pinch-/Zieh-Geste: der Punkt unter dem Schwerpunkt der Finger bleibt unter dem Finger. */
    fun gesture(
        centroidX: Float, centroidY: Float, panDx: Float, panDy: Float, zoomChange: Float,
        minPxPerM: Float, maxPxPerM: Float,
    ): MapTransform {
        val newScale = (pxPerM * zoomChange).coerceIn(minPxPerM, maxPxPerM)
        val wx = worldX(centroidX)
        val wy = worldY(centroidY)
        return copy(
            pxPerM = newScale,
            centerX = wx - (centroidX + panDx - widthPx / 2f) / newScale,
            centerY = wy + (centroidY + panDy - heightPx / 2f) / newScale,
        )
    }

    companion object {
        /** Ansicht, die [bounds] mit etwas Rand vollständig zeigt. */
        fun fit(bounds: Bounds, widthPx: Float, heightPx: Float, paddingPx: Float): MapTransform {
            val scale = min(
                (widthPx - 2 * paddingPx) / bounds.width.toFloat(),
                (heightPx - 2 * paddingPx) / bounds.height.toFloat(),
            ).coerceAtLeast(1e-4f)
            return MapTransform(widthPx, heightPx, bounds.centerX, bounds.centerY, scale)
        }
    }
}

fun distanceToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax
    val dy = by - ay
    val lenSq = dx * dx + dy * dy
    if (lenSq == 0f) return hypot(px - ax, py - ay)
    val u = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
    return hypot(px - (ax + u * dx), py - (ay + u * dy))
}

/** Abstand eines Punktes zu einem Linienzug (x0,y0,x1,y1,… in Weltkoordinaten) in Pixeln. */
fun distanceToPath(path: DoubleArray, t: MapTransform, sx: Float, sy: Float): Float {
    var best = Float.MAX_VALUE
    var i = 0
    while (i + 3 < path.size) {
        val d = distanceToSegment(
            sx, sy,
            t.screenX(path[i]), t.screenY(path[i + 1]),
            t.screenX(path[i + 2]), t.screenY(path[i + 3]),
        )
        if (d < best) best = d
        i += 2
    }
    return best
}

/** Nächste Station innerhalb von [radiusPx]. */
fun hitStation(stations: List<Station>, t: MapTransform, sx: Float, sy: Float, radiusPx: Float): Station? =
    stations
        .map { it to hypot(t.screenX(it.x) - sx, t.screenY(it.y) - sy) }
        .filter { it.second <= radiusPx }
        .minByOrNull { it.second }
        ?.first

fun hitPlant(plants: List<Plant>, t: MapTransform, sx: Float, sy: Float, radiusPx: Float): Plant? =
    plants
        .map { it to hypot(t.screenX(it.x) - sx, t.screenY(it.y) - sy) }
        .filter { it.second <= radiusPx }
        .minByOrNull { it.second }
        ?.first

/** Nächste Leitung innerhalb von [touchPx] Pixeln. Es zählen nur Leitungen, die [visible] sind. */
fun hitLine(lines: List<Line>, t: MapTransform, sx: Float, sy: Float, touchPx: Float, visible: (Line) -> Boolean = { true }): Line? =
    lines
        .filter(visible)
        .map { it to distanceToPath(it.path, t, sx, sy) }
        .filter { it.second <= touchPx }
        .minByOrNull { it.second }
        ?.first
