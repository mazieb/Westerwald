package io.github.mazieb.westerwald.world

import io.github.mazieb.westerwald.game.Bounds
import kotlin.math.floor
import org.json.JSONObject

/** Relief und Bodenbedeckung der echten Landschaft als Raster. Erzeugt von tools/import_terrain.py. */
class Terrain(
    val bounds: Bounds,
    private val heightM: Double,
    private val heights: Array<FloatArray>,
    private val coverM: Double,
    private val cover: List<String>,
    /** Bäche als x0,y0,x1,y1,… in Metern. */
    val streams: List<DoubleArray>,
) {
    /** Höhe in Metern über dem tiefsten Punkt der Karte. */
    fun height(x: Double, y: Double): Float {
        val u = ((x - bounds.west) / heightM).coerceIn(0.0, heights[0].size - 1.001)
        val v = ((y - bounds.south) / heightM).coerceIn(0.0, heights.size - 1.001)
        val i = u.toInt(); val j = v.toInt()
        val fu = (u - i).toFloat(); val fv = (v - j).toFloat()
        val a = heights[j]; val b = heights[j + 1]
        return (a[i] * (1 - fu) + a[i + 1] * fu) * (1 - fv) + (b[i] * (1 - fu) + b[i + 1] * fu) * fv
    }

    /**
     * Bodenbedeckung: f Wald, m Wiese, a Acker, s Gebüsch, r Wohnen, i Industrie, c Gewerbe,
     * q Tongrube, g Park, o Obstwiese, w Wasser. Außerhalb der Karte Wiese.
     */
    fun cover(x: Double, y: Double): Char {
        val i = floor((x - bounds.west) / coverM).toInt()
        val j = floor((y - bounds.south) / coverM).toInt()
        return cover.getOrNull(j)?.getOrNull(i) ?: 'm'
    }

    /** Meter außerhalb der Karte, 0 innerhalb. */
    fun outside(x: Double, y: Double): Double =
        maxOf(0.0, bounds.west - x, x - bounds.east, bounds.south - y, y - bounds.north)

    companion object {
        private const val DIGITS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"

        fun parse(text: String, bounds: Bounds): Terrain {
            val o = JSONObject(text)
            require(o.getInt("version") == 1) { "Unbekannte Gelände-Version" }
            val h = o.getJSONArray("heights")
            val c = o.getJSONArray("cover")
            val s = o.getJSONArray("streams")
            return Terrain(
                bounds, o.getDouble("heightM"),
                Array(h.length()) { r -> h.getString(r).let { row -> FloatArray(row.length / 2) { (DIGITS.indexOf(row[it * 2]) * 62 + DIGITS.indexOf(row[it * 2 + 1])) / 2f } } },
                o.getDouble("coverM"), List(c.length()) { c.getString(it) },
                List(s.length()) { i -> s.getJSONArray(i).let { a -> DoubleArray(a.length()) { k -> a.getDouble(k) } } },
            )
        }
    }
}
