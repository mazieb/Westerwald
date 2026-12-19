package org.example.starter.ui

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import org.example.starter.game.Line
import org.example.starter.game.Town

/** Ausschnitt der Weltkoordinaten (km), der alle Orte enthält. */
data class MapBounds(val minX: Double, val maxX: Double, val minY: Double, val maxY: Double) {
    val centerX: Double get() = (minX + maxX) / 2
    val centerY: Double get() = (minY + maxY) / 2
    val spanX: Double get() = max(maxX - minX, 1.0)
    val spanY: Double get() = max(maxY - minY, 1.0)

    companion object {
        fun of(towns: List<Town>): MapBounds {
            if (towns.isEmpty()) return MapBounds(0.0, 1.0, 0.0, 1.0)
            return MapBounds(
                towns.minOf { it.xKm }, towns.maxOf { it.xKm },
                towns.minOf { it.yKm }, towns.maxOf { it.yKm },
            )
        }
    }
}

/** Umrechnung zwischen Weltkoordinaten (km) und Bildschirmpixeln mit Zoom und Verschiebung. */
data class MapTransform(
    val widthPx: Float,
    val heightPx: Float,
    val bounds: MapBounds,
    val paddingPx: Float,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
) {
    /** Pixel pro km, so dass bei Zoom 1 alle Orte ins Bild passen. */
    private val baseScale: Float
        get() = min(
            (widthPx - 2 * paddingPx) / bounds.spanX.toFloat(),
            (heightPx - 2 * paddingPx) / bounds.spanY.toFloat(),
        ).coerceAtLeast(0.0001f)

    fun screenX(x: Double): Float = ((x - bounds.centerX) * baseScale * zoom + widthPx / 2f + panX).toFloat()
    fun screenY(y: Double): Float = ((y - bounds.centerY) * baseScale * zoom + heightPx / 2f + panY).toFloat()
    fun worldX(sx: Float): Double = (sx - widthPx / 2f - panX).toDouble() / (baseScale * zoom) + bounds.centerX
    fun worldY(sy: Float): Double = (sy - heightPx / 2f - panY).toDouble() / (baseScale * zoom) + bounds.centerY

    /**
     * Wendet eine Pinch-/Zieh-Geste an. Der Punkt unter dem Schwerpunkt der Finger bleibt dabei
     * unter dem Finger.
     */
    fun gesture(centroidX: Float, centroidY: Float, panDx: Float, panDy: Float, zoomChange: Float): MapTransform {
        val newZoom = (zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val wx = worldX(centroidX)
        val wy = worldY(centroidY)
        val k = baseScale * newZoom
        val newPanX = centroidX - widthPx / 2f - ((wx - bounds.centerX) * k).toFloat() + panDx
        val newPanY = centroidY - heightPx / 2f - ((wy - bounds.centerY) * k).toFloat() + panDy
        return copy(zoom = newZoom, panX = newPanX, panY = newPanY)
    }

    companion object {
        const val MIN_ZOOM = 0.6f
        const val MAX_ZOOM = 6f
    }
}

/** Nächster Ort, dessen Trefferfläche den Punkt enthält. */
fun hitTown(towns: List<Town>, t: MapTransform, sx: Float, sy: Float, radiusPx: (Town) -> Float): Town? =
    towns
        .map { it to hypot(t.screenX(it.xKm) - sx, t.screenY(it.yKm) - sy) }
        .filter { (town, d) -> d <= radiusPx(town) }
        .minByOrNull { it.second }
        ?.first

/** Nächste Leitung innerhalb von [touchPx] Pixeln. */
fun hitLine(lines: List<Line>, towns: List<Town>, t: MapTransform, sx: Float, sy: Float, touchPx: Float): Line? {
    val byId = towns.associateBy { it.id }
    return lines
        .mapNotNull { l ->
            val a = byId[l.from] ?: return@mapNotNull null
            val b = byId[l.to] ?: return@mapNotNull null
            l to distanceToSegment(
                sx, sy,
                t.screenX(a.xKm), t.screenY(a.yKm),
                t.screenX(b.xKm), t.screenY(b.yKm),
            )
        }
        .filter { it.second <= touchPx }
        .minByOrNull { it.second }
        ?.first
}

fun distanceToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax
    val dy = by - ay
    val lenSq = dx * dx + dy * dy
    if (lenSq == 0f) return hypot(px - ax, py - ay)
    val u = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
    return hypot(px - (ax + u * dx), py - (ay + u * dy))
}
