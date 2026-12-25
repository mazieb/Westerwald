package io.github.mazieb.westerwald.world

import io.github.mazieb.westerwald.game.BuildingType
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.MapData
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.SettlementKind
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.Voltage
import io.github.mazieb.westerwald.ui.MapTransform
import io.github.mazieb.westerwald.world.Landscape.Companion.hash
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Malt die Landschaft von schräg oben, wie in einem Aufbauspiel: Relief, Wälder, Felder, Häuser und Kraftwerke.
 * [paint] zeichnet das ruhende Bild (teuer, nur bei neuer Ansicht), [animate] das Bewegte (billig, laufend).
 */
class WorldPainter(
    private val state: GameState, private val map: MapData, private val land: Landscape,
    /** Pixel je dp. */
    private val dp: Float,
) {
    private val terrain = land.terrain

    /** Ein Gegenstand, der steht: Weiter hinten liegende werden zuerst gemalt. */
    private class Item(val y: Float, val draw: () -> Unit)

    fun paint(ink: Ink, t: MapTransform) {
        val w = t.widthPx; val h = t.heightPx
        ground(ink, t, max(2, (dp * 1.1f).toInt()))
        waysAndWater(ink, t)
        val items = ArrayList<Item>(4096)
        val visible = { x: Float, y: Float, m: Float -> x > -m && y > -m && x < w + m && y < h + m * 1.5f }
        forest(ink, t, items)
        houses(ink, t, items, visible)
        pylons(ink, t, items, visible)
        for (s in land.sites) for ((i, p) in s.spots.withIndex()) {
            val x = t.screenX(p.x); val y = t.screenY(p.x, p.y)
            val u = unit(t, s.plant.type)
            if (visible(x, y, u * 3)) items += Item(y) { plant(ink, s, i, x, y, u) }
        }
        items.sortBy { it.y }
        items.forEach { it.draw() }
        if (land.haze > 0.02) smog(ink, t)
    }

    // ---------------------------------------------------------------- Boden

    private fun ground(ink: Ink, t: MapTransform, step: Int) {
        val w = (t.widthPx / step).toInt() + 1
        val h = (t.heightPx / step).toInt() + 1
        val px = IntArray(w * h)
        val m = step / t.pxPerM.toDouble()
        val season = seasonTint()
        // Spalte für Spalte von vorn nach hinten: Hügel verdecken, was dahinter liegt.
        val far = 260 * t.pxPerM / step
        // Die Spalten sind unabhängig: alle Prozessorkerne rechnen mit.
        java.util.stream.IntStream.range(0, w).parallel().forEach { cx ->
            val x = t.worldX(cx * step.toFloat())
            var top = h
            var j = h + far.toInt()
            while (j >= -far.toInt() && top > 0) {
                val y = t.worldY(j * step.toFloat())
                val sy = (t.screenY(x, y) / step).toInt()
                if (sy < top) {
                    val c = soil(x, y, m, season)
                    for (r in max(0, sy) until min(top, h)) px[r * w + cx] = c
                    top = min(top, max(0, sy))
                }
                j--
            }
            val sky = if (top in 1 until h) px[top * w + cx] else 0xFF8FBF5A.toInt()
            for (r in 0 until top) px[r * w + cx] = sky
        }
        ink.image(px, w, h, w * step.toFloat(), h * step.toFloat())
    }

    private fun seasonTint(): Pair<Int, Float> = when (land.month) {
        11, 0, 1 -> 0xFFF1F6FA.toInt() to 0.68f
        2 -> 0xFFCBD98A.toInt() to 0.15f
        3, 4 -> 0xFF8FDB5A.toInt() to 0.18f
        8, 9 -> 0xFFE0B050.toInt() to 0.16f
        10 -> 0xFFB79A68.toInt() to 0.2f
        else -> 0xFFFFE9A0.toInt() to 0.06f
    }

    /** Am Kartenrand beginnt der Nebel des Unbekannten. */
    private fun mist(x: Double, y: Double): Float {
        val inside = minOf(x - terrain.bounds.west, terrain.bounds.east - x, y - terrain.bounds.south, terrain.bounds.north - y)
        return ((420 - inside + (noise(x / 260, y / 260, 61) - 0.5) * 700) / 420).toFloat().coerceIn(0f, 1f)
    }

    private fun soil(x: Double, y: Double, m: Double, season: Pair<Int, Float>): Int {
        val fog = mist(x, y)
        if (fog >= 1f) return Hue.mix(0xFFDDE8E6.toInt(), 0xFFF6F8F2.toInt(), noise(x / 500, y / 380, 62) * 0.6f + noise(x / 140, y / 110, 63) * 0.4f)
        // Verwackelte Grenzen wirken gemalt statt gerastert.
        val wx = x + (noise(x / 38, y / 38, 1) - 0.5) * 34
        val wy = y + (noise(x / 38, y / 38, 2) - 0.5) * 34
        val k = terrain.cover(wx, wy)
        var c = when (k) {
            'f' -> 0xFF4C8A45
            'a' -> field(wx, wy)
            's' -> 0xFF86B356
            'r' -> 0xFFA9CC78
            'i', 'c' -> 0xFFC2BCA2
            'q' -> 0xFFDDB083
            'g', 'o' -> 0xFF7FCB62
            'w' -> 0xFF3FA7C6
            else -> 0xFF93C65E
        }.toInt()
        val petal = max(1.6, m * 1.05)
        val wild = noise(x / 90, y / 90, 3) * 0.6f + noise(x / 17, y / 17, 4) * 0.4f
        if (k != 'w') {
            c = Hue.shade(c, 0.86f + 0.28f * wild)
            if (k == 'q') c = Hue.shade(c, if (((terrain.height(x, y) / 5).toInt() and 1) == 0) 0.9f else 1.04f)
            c = Hue.mix(c, season.first, season.second * (if (k == 'f') 0.6f else 1f))
            // Blühende Wiesen als Lohn für sauberen Strom.
            if (k in "mrgo" && land.month in 3..8 && hash(floor(x / petal).toInt(), floor(y / petal / 0.7).toInt(), 5) < 0.05 + 0.16 * land.bloom) {
                c = Hue.mix(c, FLOWERS[(hash(floor(x / 60).toInt(), floor(y / 60).toInt(), 6) * FLOWERS.size).toInt()], 0.55f)
            }
        }
        val b = land.blight(x, y).toFloat()
        if (b > 0.01f) {
            val dead = if (k == 'w') 0xFF6B6650.toInt() else Hue.shade(0xFF8A8175.toInt(), 0.75f + 0.4f * wild)
            c = Hue.mix(c, dead, (b * 1.35f).coerceAtMost(0.95f))
            // Aufgerissener Boden im Zentrum
            if (b > 0.55f && noise(x / 24, y / 24, 7) > 0.62f) c = Hue.shade(c, 0.72f)
        }
        val e = max(12.0, m * 1.5)
        val dx = (terrain.height(x + e, y) - terrain.height(x - e, y)) / (2 * e)
        val dy = (terrain.height(x, y + e) - terrain.height(x, y - e)) / (2 * e)
        c = Hue.shade(c, (1.0 + dx * 1.9 - dy * 1.5).coerceIn(0.66, 1.22).toFloat())
        return if (fog > 0) Hue.mix(c, 0xFFE9EFEA.toInt(), fog) else c
    }

    /** Äcker als Streifen verschiedener Früchte. */
    private fun field(x: Double, y: Double): Long {
        val a = hash(floor(x / 420).toInt(), floor(y / 420).toInt(), 8) * 3.14
        val u = x * cos(a) + y * sin(a); val v = -x * sin(a) + y * cos(a)
        val n = hash(floor(u / 90).toInt(), floor(v / 210).toInt(), 9)
        val c = when { n < 0.28 -> 0xFFE8CB68; n < 0.5 -> 0xFFB5CF62; n < 0.68 -> 0xFFD8B65E; n < 0.8 -> 0xFFF0DC55; else -> 0xFF96C35A }
        val furrow = ((u / 7) - floor(u / 7)) < 0.35
        return if (furrow) Hue.shade(c.toInt(), 0.93f).toLong() else c
    }

    private fun path(xy: DoubleArray, t: MapTransform, maxStep: Double = 60.0): FloatArray? {
        val out = ArrayList<Float>(xy.size)
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        fun add(x: Double, y: Double) {
            val sx = t.screenX(x); val sy = t.screenY(x, y)
            out += sx; out += sy
            minX = min(minX, sx); maxX = max(maxX, sx); minY = min(minY, sy); maxY = max(maxY, sy)
        }
        add(xy[0], xy[1])
        var i = 2
        while (i + 1 < xy.size) {
            val n = (hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1]) / maxStep).toInt() + 1
            for (k in 1..n) add(xy[i - 2] + (xy[i] - xy[i - 2]) * k / n, xy[i - 1] + (xy[i + 1] - xy[i - 1]) * k / n)
            i += 2
        }
        return if (maxX < 0 || minX > t.widthPx || maxY < 0 || minY > t.heightPx) null else out.toFloatArray()
    }

    private fun waysAndWater(ink: Ink, t: MapTransform) {
        val mPerDp = t.metersPerDp(dp)
        val near = 1 / (1 + mPerDp / 4f)
        for (s in terrain.streams) path(s, t)?.let { ink.line(it, soot(0xFF5FB9D2.toInt(), s, 0xFF6B6650.toInt()), (0.7f + 2.4f * near) * dp) }
        val roads = map.streets.filter { it.category == 0 || it.category == 3 || (it.category == 1 && mPerDp <= 11) || mPerDp <= 5 }
            .sortedByDescending { it.category }.mapNotNull { s -> path(s.xy, t)?.let { Triple(s.category, it, s.xy) } }
        fun width(c: Int) = when (c) { 0 -> 1.6f + 4.2f * near; 1 -> 0.9f + 3.2f * near; 3 -> 1.8f; else -> 0.5f + 1.1f * near } * dp
        for ((c, p, xy) in roads) if (c < 2) ink.line(p, soot(0xFF9C8B66.toInt(), xy, 0xFF55504A.toInt()), width(c) + 1.2f * dp)
        for ((c, p, xy) in roads) ink.line(p, soot(when (c) { 0 -> 0xFFF3E6C4.toInt(); 1 -> 0xFFE9DBB6.toInt(); 3 -> 0xFF6F655A.toInt(); else -> 0xFFCDBB8C.toInt() }, xy, 0xFF8D857A.toInt()), width(c))
    }

    private fun soot(c: Int, xy: DoubleArray, dirty: Int): Int {
        val i = xy.size / 4 * 2
        return Hue.mix(c, dirty, land.blight(xy[i], xy[i + 1]).toFloat() * 1.1f)
    }

    // ---------------------------------------------------------------- Wald

    private fun forest(ink: Ink, t: MapTransform, items: MutableList<Item>) {
        val mPerDp = t.metersPerDp(dp)
        val gap = max(11.0, 6.4 * mPerDp.toDouble())
        val size = max(13f * t.pxPerM, 7.5f * dp)
        val spots = land.sites.filter { it.plant.type == PlantType.SOLAR || it.plant.type == PlantType.COAL || it.plant.type == PlantType.GAS }.flatMap { it.spots }
        val x0 = floor(t.worldX(-size) / gap).toInt(); val x1 = floor(t.worldX(t.widthPx + size) / gap).toInt()
        val y0 = floor(t.worldY(t.heightPx * 1f + 260 * t.pxPerM) / gap).toInt(); val y1 = floor(t.worldY(-260 * t.pxPerM) / gap).toInt()
        for (j in y0..y1) for (i in x0..x1) {
            val x = (i + hash(i, j, 11) * 0.9) * gap; val y = (j + hash(i, j, 12) * 0.9) * gap
            val r = hash(i, j, 13)
            val chance = when (terrain.cover(x, y)) {
                'f' -> 0.96
                's' -> 0.3
                'o' -> 0.4
                'g' -> 0.25
                'r' -> 0.12 + 0.12 * land.bloom
                'm' -> 0.035 + 0.05 * land.bloom
                'a' -> 0.008
                else -> 0.0
            }
            if (r > chance) continue
            val sx = t.screenX(x); val sy = t.screenY(x, y)
            if (sx < -size || sy < 0 || sx > t.widthPx + size || sy > t.heightPx + size * 2) continue
            if (spots.any { hypot(it.x - x, it.y - y) < 55 }) continue
            if (houseNear(x, y) || mist(x, y) > 0.6f) continue
            val b = land.blight(x, y)
            val k = hash(i, j, 14); val z = size * (0.75f + 0.5f * hash(i, j, 15))
            when {
                b > 0.12 && k < b * 1.5 -> if (hash(i, j, 16) < 0.6) items += Item(sy) { deadTree(ink, sx, sy, z, k) }
                noise(x / 420, y / 420, 17) + k * 0.3f > 0.66f -> items += Item(sy) { conifer(ink, sx, sy, z, k, b.toFloat()) }
                else -> items += Item(sy) { broadleaf(ink, sx, sy, z, k, b.toFloat()) }
            }
        }
    }

    private val occupied: HashSet<Long> = HashSet<Long>().apply {
        for (b in map.buildings) add(cellKey(b.x, b.y, 16.0))
    }

    private fun cellKey(x: Double, y: Double, m: Double) = (floor(x / m).toLong() shl 32) xor (floor(y / m).toLong() and 0xFFFFFFFFL)
    private fun houseNear(x: Double, y: Double) = cellKey(x, y, 16.0) in occupied || cellKey(x, y - 14, 16.0) in occupied

    private fun leaf(k: Float, blight: Float, conifer: Boolean): Int {
        val green = if (conifer) Hue.mix(0xFF2F6E4A.toInt(), 0xFF3F8553.toInt(), k) else when (land.month) {
            8, 9 -> Hue.mix(0xFFD98A36.toInt(), 0xFFA9B347.toInt(), k)
            10 -> Hue.mix(0xFFA8683A.toInt(), 0xFF8A7B4A.toInt(), k)
            11, 0, 1 -> Hue.mix(0xFF9FB09A.toInt(), 0xFFB9C3B4.toInt(), k)
            2, 3 -> Hue.mix(0xFF8CC85A.toInt(), 0xFF6DB350.toInt(), k)
            else -> Hue.mix(0xFF5DA348.toInt(), 0xFF84C055.toInt(), k)
        }
        return Hue.mix(green, 0xFF7D7666.toInt(), blight * 1.2f)
    }

    private fun shadow(ink: Ink, x: Float, y: Float, rx: Float) = ink.oval(x + rx * 0.35f, y, rx, rx * 0.42f, 0x40203020)

    private fun conifer(ink: Ink, x: Float, y: Float, s: Float, k: Float, b: Float) {
        val c = leaf(k, b, true)
        shadow(ink, x, y, s * 0.3f)
        for (i in 0..2) {
            val base = y - s * (0.12f + i * 0.27f); val half = s * (0.32f - i * 0.075f); val tip = base - s * 0.46f
            ink.poly(Hue.shade(c, 0.86f + i * 0.08f), x - half, base, x + half, base, x, tip)
            ink.poly(Hue.shade(c, 1.12f + i * 0.08f), x - half, base, x - half * 0.1f, base, x, tip)
        }
        if (land.month in listOf(11, 0, 1) && b < 0.2f) for (i in 0..2) { val top = y - s * (0.58f + i * 0.27f); val q = s * (0.13f - i * 0.02f); ink.poly(0xE8F4F9FA.toInt(), x - q, top + s * 0.19f, x + q * 0.5f, top + s * 0.15f, x, top) }
    }

    private fun broadleaf(ink: Ink, x: Float, y: Float, s: Float, k: Float, b: Float) {
        val c = leaf(k, b, false)
        shadow(ink, x, y, s * 0.36f)
        ink.poly(0xFF7A5B3E.toInt(), x - s * 0.05f, y, x + s * 0.05f, y, x + s * 0.04f, y - s * 0.4f, x - s * 0.04f, y - s * 0.4f)
        ink.oval(x, y - s * 0.52f, s * 0.37f, s * 0.34f, Hue.shade(c, 0.84f))
        ink.oval(x - s * 0.05f, y - s * 0.6f, s * 0.29f, s * 0.26f, c)
        if (land.month in listOf(11, 0, 1) && b < 0.2f) ink.oval(x - s * 0.07f, y - s * 0.65f, s * 0.25f, s * 0.19f, 0xFFF3F8F8.toInt())
        else ink.oval(x - s * 0.11f, y - s * 0.68f, s * 0.15f, s * 0.12f, Hue.shade(c, 1.18f))
    }

    private fun deadTree(ink: Ink, x: Float, y: Float, s: Float, k: Float) {
        val c = 0xFF5E544B.toInt()
        val lean = (k - 0.4f) * s * 0.3f
        val w = max(1f, s * 0.07f)
        ink.line(floatArrayOf(x, y, x + lean, y - s * 0.75f), c, w)
        ink.line(floatArrayOf(x + lean * 0.5f, y - s * 0.38f, x + lean * 0.5f + s * 0.2f, y - s * 0.6f), c, w * 0.7f)
        ink.line(floatArrayOf(x + lean * 0.65f, y - s * 0.5f, x + lean * 0.65f - s * 0.17f, y - s * 0.68f), c, w * 0.7f)
    }

    // ---------------------------------------------------------------- Häuser

    private class Look(val solar: Boolean, val heatPump: Boolean, val car: Boolean, val garden: Boolean, val empty: Boolean, val blight: Float)

    private fun look(zone: ZoneLook, blight: Double, a: Int, b: Int): Look {
        val empty = hash(a, b, 21) < (blight - Landscape.ABANDON_FROM) * 2.2
        fun yes(p: Double, salt: Int) = !empty && hash(a, b, salt) < p
        return Look(yes(zone.solar, 22), yes(zone.heatPump, 23), yes(zone.cars * 0.6, 24), yes(zone.green * (1 - blight * 2), 25), empty, blight.toFloat())
    }

    private fun houses(ink: Ink, t: MapTransform, items: MutableList<Item>, visible: (Float, Float, Float) -> Boolean) {
        val mPerDp = t.metersPerDp(dp)
        val small = 8.5f * dp
        // Weit weg steht ein Haus für mehrere.
        val merge = max(1.0, 9.5 * mPerDp.toDouble())
        val seen = HashSet<Long>()
        for (b in map.buildings.sortedByDescending { it.width * it.height }) {
            val sx = t.screenX(b.x); val sy = t.screenY(b.x, b.y)
            if (!visible(sx, sy, 60 * dp)) continue
            if (merge > 14 && !seen.add(cellKey(b.x, b.y, merge))) continue
            if (merge <= 14 && b.type == BuildingType.OTHER && mPerDp > 2) continue
            val f = max(1f, small / (max(b.width, b.height) * t.pxPerM))
            val a = b.x.toInt(); val c = b.y.toInt()
            val look = look(land.zone(b.stationId), land.blight(b.x, b.y), a, c)
            val pw = b.width * t.pxPerM * f; val ph = max(b.height * t.pxPerM * f, small * 0.6f)
            items += Item(sy) { house(ink, sx, sy, pw, ph, b.angleDeg, b.type, look, hash(a, c, 26), t.tilt) }
        }
        // Umland: Für Orte außerhalb des Netzgebiets gibt es keine einzelnen Häuser in den Daten.
        val gap = max(34.0, 11.0 * mPerDp)
        val core = map.core
        for (j in floor((t.worldY(t.heightPx) - 400) / gap).toInt()..floor((t.worldY(0f) + 400) / gap).toInt())
            for (i in floor(t.worldX(0f) / gap).toInt()..floor(t.worldX(t.widthPx) / gap).toInt()) {
                val x = (i + 0.2 + 0.6 * hash(i, j, 31)) * gap; val y = (j + 0.2 + 0.6 * hash(i, j, 32)) * gap
                if (x in core.west..core.east && y in core.south..core.north) continue
                val k = terrain.cover(x, y)
                if (k !in "ric" || hash(i, j, 33) > 0.62) continue
                val sx = t.screenX(x); val sy = t.screenY(x, y)
                if (!visible(sx, sy, 40 * dp)) continue
                val type = when { k == 'i' -> BuildingType.INDUSTRIAL; k == 'c' -> BuildingType.COMMERCIAL; else -> BuildingType.HOUSE }
                val s = max((if (k == 'r') 13f else 26f) * t.pxPerM, small)
                val look = look(land.zone(null), land.blight(x, y), i, j)
                items += Item(sy) { house(ink, sx, sy, s, s * 0.7f, hash(i, j, 34) * 180, type, look, hash(i, j, 35), t.tilt) }
            }
        // Gewächshaus-Kuppeln: Wo viele Dächer grün sind, entstehen Gemeinschaftsgärten.
        for (st in state.stations) if (st.kind == StationKind.SECONDARY && land.zone(st.id).green > 0.5) {
            val place = (0 until 24).map { val a = it * 2.4; val r = 30.0 + it * 7; Spot(st.x + cos(a) * r, st.y + sin(a) * r) }
                .firstOrNull { !houseNear(it.x, it.y) && !houseNear(it.x + 14, it.y) && !houseNear(it.x - 14, it.y) } ?: continue
            if (land.blight(place.x, place.y) > 0.15) continue
            val sx = t.screenX(place.x); val sy = t.screenY(place.x, place.y); val r = max(9f * t.pxPerM, 5.5f * dp)
            if (visible(sx, sy, r * 2)) items += Item(sy) { greenhouse(ink, sx, sy, r) }
        }
        // Neue Siedlungen
        for (s in state.settlements) {
            val n = when (s.kind) { SettlementKind.HOUSING -> 6; SettlementKind.COMMERCE -> 1; SettlementKind.INDUSTRY -> 2 }
            for (i in 0 until n) {
                val x = s.x + (if (n == 1) 0 else (i % 3 - 1) * 24) ; val y = s.y + (if (n <= 2) 0 else (i / 3) * 26 - 13)
                val sx = t.screenX(x) + (if (mPerDp > 3 && n > 1) (i % 3 - 1) * 5 * dp else 0f); val sy = t.screenY(x, y) + (if (mPerDp > 3 && n > 2) (i / 3) * 5 * dp else 0f)
                if (!visible(sx, sy, 40 * dp)) continue
                val type = when (s.kind) { SettlementKind.HOUSING -> BuildingType.HOUSE; SettlementKind.COMMERCE -> BuildingType.COMMERCIAL; SettlementKind.INDUSTRY -> BuildingType.INDUSTRIAL }
                val m = max((if (n == 6) 13f else 26f) * t.pxPerM, small * (if (n == 6) 0.8f else 1.3f))
                // Neubauten sind von Anfang an modern.
                val z = land.zone(s.stationId).let { ZoneLook(max(0.7, it.solar), max(0.7, it.heatPump), it.cars) }
                val look = look(z, land.blight(x, y) * 0.5, s.id, i)
                items += Item(sy) { house(ink, sx, sy, m, m * 0.7f, 8f, type, look, hash(s.id, i, 36), t.tilt) }
            }
        }
    }

    /** Haus mit Giebeldach. Der Grundriss wird mit [tilt] gestaucht, Wände und Dach stehen senkrecht. */
    private fun house(ink: Ink, x: Float, y: Float, w0: Float, d0: Float, angle: Float, type: BuildingType, l: Look, k: Float, tilt: Float) {
        // Der First läuft über die lange Seite.
        val long = max(w0, d0) / 2; val short = min(w0, d0) / 2
        var a = Math.toRadians((if (w0 >= d0) angle else angle + 90).toDouble())
        // Auf -90 bis 90 Grad bringen: Die Südseite zeigt dann immer zum Betrachter.
        while (a > PI / 2) a -= PI
        while (a < -PI / 2) a += PI
        val ca = cos(a).toFloat(); val sa = -sin(a).toFloat()
        fun px(u: Float, v: Float) = x + u * ca - v * sa
        fun py(u: Float, v: Float, h: Float) = y + (u * sa + v * ca) * tilt - h
        val flat = type == BuildingType.INDUSTRIAL || type == BuildingType.COMMERCIAL
        val wall = min(short * (if (type == BuildingType.APARTMENTS) 1.5f else 0.95f), 16 * dp)
        val roof = if (flat) wall else wall + short * 0.95f
        var wallC = when (type) {
            BuildingType.INDUSTRIAL -> 0xFFC9B9A0.toInt()
            BuildingType.COMMERCIAL -> 0xFFE9DCC0.toInt()
            BuildingType.FARM -> 0xFFD8B98C.toInt()
            else -> WALLS[(k * WALLS.size).toInt()]
        }
        var roofC = when {
            flat && l.garden -> 0xFF79B95A.toInt()
            flat -> 0xFFB5AFA2.toInt()
            l.garden && k < 0.45f -> 0xFF6FB255.toInt()
            else -> ROOFS[((k * 7.3f) % 1f * ROOFS.size).toInt()]
        }
        if (land.month in listOf(11, 0, 1)) roofC = Hue.mix(roofC, 0xFFF4F8FA.toInt(), 0.5f)
        if (l.blight > 0.02f || l.empty) {
            val g = if (l.empty) 0.9f else min(0.75f, l.blight * 1.2f)
            wallC = Hue.mix(wallC, 0xFF8B857C.toInt(), g); roofC = Hue.mix(roofC, 0xFF57524D.toInt(), g)
        }
        ink.poly(0x48203020, px(-long, -short) + wall * 0.7f, py(-long, -short, 0f), px(long, -short) + wall * 0.7f, py(long, -short, 0f),
            px(long, short) + wall * 0.7f, py(long, short, 0f), px(-long, short) + wall * 0.3f, py(-long, short, 0f))
        // Südwand und die Giebelwand, die man sieht
        ink.poly(wallC, px(-long, short), py(-long, short, 0f), px(long, short), py(long, short, 0f), px(long, short), py(long, short, wall), px(-long, short), py(-long, short, wall))
        val e = if (sa > 0) long else -long
        val gable = Hue.shade(wallC, if (e > 0) 0.78f else 0.9f)
        if (abs(sa) > 0.02f) {
            if (flat) ink.poly(gable, px(e, short), py(e, short, 0f), px(e, -short), py(e, -short, 0f), px(e, -short), py(e, -short, wall), px(e, short), py(e, short, wall))
            else ink.poly(gable, px(e, short), py(e, short, 0f), px(e, -short), py(e, -short, 0f), px(e, -short), py(e, -short, wall), px(e, 0f), py(e, 0f, roof), px(e, short), py(e, short, wall))
        }
        // Fenster
        if (long > 4.5f * dp) {
            val n = (long / (3.2f * dp)).toInt().coerceIn(2, 7)
            val glass = if (l.empty) 0xFF3A3632.toInt() else 0xFF7FB6C9.toInt()
            for (i in 0 until n) {
                val u = -long + (i + 0.5f) * 2 * long / n; val q = long / n * 0.38f
                ink.poly(glass, px(u - q, short), py(u - q, short, wall * 0.35f), px(u + q, short), py(u + q, short, wall * 0.35f), px(u + q, short), py(u + q, short, wall * 0.75f), px(u - q, short), py(u - q, short, wall * 0.75f))
            }
        }
        if (flat) {
            ink.poly(roofC, px(-long, short), py(-long, short, wall), px(long, short), py(long, short, wall), px(long, -short), py(long, -short, wall), px(-long, -short), py(-long, -short, wall))
            if (l.solar) for (r in 0..2) {
                val v = short * (0.6f - r * 0.6f)
                ink.poly(PANEL, px(-long * 0.85f, v), py(-long * 0.85f, v, wall), px(long * 0.85f, v), py(long * 0.85f, v, wall), px(long * 0.85f, v - short * 0.34f), py(long * 0.85f, v - short * 0.34f, wall + 1.2f * dp), px(-long * 0.85f, v - short * 0.34f), py(-long * 0.85f, v - short * 0.34f, wall + 1.2f * dp))
            }
        } else {
            val o = short * 0.14f
            ink.poly(Hue.shade(roofC, 0.8f), px(-long - o, -short - o), py(-long - o, -short - o, wall), px(long + o, -short - o), py(long + o, -short - o, wall), px(long + o, 0f), py(long + o, 0f, roof), px(-long - o, 0f), py(-long - o, 0f, roof))
            ink.poly(Hue.shade(roofC, 1.08f), px(-long - o, short + o), py(-long - o, short + o, wall), px(long + o, short + o), py(long + o, short + o, wall), px(long + o, 0f), py(long + o, 0f, roof), px(-long - o, 0f), py(-long - o, 0f, roof))
            fun slope(u0: Float, u1: Float, f0: Float, f1: Float, c: Int) = ink.poly(
                c, px(u0, short * (1 - f0)), py(u0, short * (1 - f0), wall + (roof - wall) * f0), px(u1, short * (1 - f0)), py(u1, short * (1 - f0), wall + (roof - wall) * f0),
                px(u1, short * (1 - f1)), py(u1, short * (1 - f1), wall + (roof - wall) * f1), px(u0, short * (1 - f1)), py(u0, short * (1 - f1), wall + (roof - wall) * f1),
            )
            if (l.solar) {
                slope(-long * 0.82f, long * 0.82f, 0.12f, 0.9f, PANEL)
                slope(-long * 0.7f, -long * 0.1f, 0.55f, 0.82f, PANEL_SHINE)
            } else if (l.empty) slope(-long * 0.3f, long * 0.25f, 0.3f, 0.7f, 0xFF2E2A27.toInt())
        }
        // Wärmepumpe: weißer Kasten mit Ventilator neben dem Haus
        if (l.heatPump) {
            val q = (short * 0.3f).coerceIn(1.7f * dp, 3.2f * dp)
            val hx = px(long + q * 1.1f, short * 0.7f); val hy = py(long + q * 1.1f, short * 0.7f, 0f)
            ink.poly(0xFFF7FAF8.toInt(), hx - q, hy, hx + q, hy, hx + q, hy - q * 1.5f, hx - q, hy - q * 1.5f)
            ink.oval(hx, hy - q * 0.75f, q * 0.55f, q * 0.55f, 0xFF4E9C93.toInt())
        }
        if (l.car && long > 5 * dp) {
            val q = short * 0.5f
            val gx = px(-long * 0.4f, short + q * 1.6f); val gy = py(-long * 0.4f, short + q * 1.6f, 0f)
            ink.oval(gx, gy, q, q * 0.42f, 0xFF58C7B8.toInt()); ink.oval(gx, gy - q * 0.3f, q * 0.6f, q * 0.32f, 0xFFDFF6F2.toInt())
        }
        if (l.garden) {
            val g = min(short * 0.42f, 5 * dp)
            ink.oval(px(-long * 0.9f, short + g * 0.6f), py(-long * 0.9f, short + g * 0.6f, g * 0.4f), g, g * 0.7f, 0xFF5FAE4C.toInt())
            ink.oval(px(-long * 0.55f, short + g * 0.7f), py(-long * 0.55f, short + g * 0.7f, g * 0.3f), g * 0.6f, g * 0.45f, FLOWERS[(k * FLOWERS.size).toInt()])
        }
    }

    // ---------------------------------------------------------------- Strommasten

    private fun pylons(ink: Ink, t: MapTransform, items: MutableList<Item>, visible: (Float, Float, Float) -> Boolean) {
        val gap = max(280.0, 34.0 * t.metersPerDp(dp))
        val s = max(34f * t.pxPerM, 11f * dp)
        for (xy in map.hvBackdrop + state.lines.filter { it.voltage == Voltage.HV }.map { it.path }) {
            var left = gap / 2; var i = 2
            while (i + 1 < xy.size) {
                val dx = xy[i] - xy[i - 2]; val dy = xy[i + 1] - xy[i - 1]; val len = hypot(dx, dy)
                while (left < len) {
                    val x = xy[i - 2] + dx * left / len; val y = xy[i - 1] + dy * left / len
                    val sx = t.screenX(x); val sy = t.screenY(x, y)
                    if (visible(sx, sy, s)) items += Item(sy) { pylon(ink, sx, sy, s) }
                    left += gap
                }
                left -= len; i += 2
            }
        }
    }

    private fun pylon(ink: Ink, x: Float, y: Float, s: Float) {
        val c = 0xFF6E7478.toInt(); val w = max(1f, 0.8f * dp)
        ink.line(floatArrayOf(x - s * 0.14f, y, x, y - s, x + s * 0.14f, y), c, w)
        ink.line(floatArrayOf(x - s * 0.24f, y - s * 0.62f, x + s * 0.24f, y - s * 0.62f), c, w)
        ink.line(floatArrayOf(x - s * 0.17f, y - s * 0.82f, x + s * 0.17f, y - s * 0.82f), c, w)
    }

    // ---------------------------------------------------------------- Kraftwerke

    private fun unit(t: MapTransform, type: PlantType): Float = when (type) {
        PlantType.WIND -> max(105f * t.pxPerM, 30f * dp)
        PlantType.SOLAR -> max(34f * t.pxPerM, 5f * dp)
        PlantType.COAL -> max(75f * t.pxPerM, 21f * dp)
        else -> max(48f * t.pxPerM, 15f * dp)
    }

    private fun box(ink: Ink, x: Float, y: Float, w: Float, d: Float, h: Float, c: Int, top: Int = Hue.shade(c, 1.15f)) {
        val k = d * 0.5f
        ink.poly(c, x - w / 2, y, x + w / 2, y, x + w / 2, y - h, x - w / 2, y - h)
        ink.poly(Hue.shade(c, 0.76f), x + w / 2, y, x + w / 2 + k, y - k * 0.8f, x + w / 2 + k, y - k * 0.8f - h, x + w / 2, y - h)
        ink.poly(top, x - w / 2, y - h, x + w / 2, y - h, x + w / 2 + k, y - h - k * 0.8f, x - w / 2 + k, y - h - k * 0.8f)
    }

    private fun stack(ink: Ink, x: Float, y: Float, w: Float, h: Float, c: Int) {
        ink.poly(c, x - w / 2, y, x + w / 2, y, x + w * 0.36f, y - h, x - w * 0.36f, y - h)
        ink.poly(Hue.shade(c, 0.78f), x + w * 0.1f, y, x + w / 2, y, x + w * 0.36f, y - h, x + w * 0.08f, y - h)
        ink.poly(0xFFB4483A.toInt(), x - w * 0.38f, y - h * 0.86f, x + w * 0.38f, y - h * 0.86f, x + w * 0.37f, y - h * 0.95f, x - w * 0.37f, y - h * 0.95f)
    }

    private fun coolingTower(ink: Ink, x: Float, y: Float, w: Float, h: Float) {
        val c = 0xFFB9B2A6.toInt()
        ink.poly(c, x - w * 0.5f, y, x + w * 0.5f, y, x + w * 0.34f, y - h * 0.55f, x + w * 0.38f, y - h, x - w * 0.38f, y - h, x - w * 0.34f, y - h * 0.55f)
        ink.poly(Hue.shade(c, 0.8f), x + w * 0.12f, y, x + w * 0.5f, y, x + w * 0.34f, y - h * 0.55f, x + w * 0.38f, y - h, x + w * 0.1f, y - h)
        ink.oval(x, y, w * 0.5f, w * 0.13f, Hue.shade(c, 0.9f))
        ink.oval(x, y - h, w * 0.38f, w * 0.1f, 0xFF6E685F.toInt())
    }

    private fun dome(ink: Ink, x: Float, y: Float, r: Float, c: Int) {
        ink.oval(x + r * 0.2f, y, r * 1.05f, r * 0.42f, 0x40203020)
        ink.oval(x, y - r * 0.25f, r, r * 0.8f, Hue.shade(c, 0.85f))
        ink.oval(x - r * 0.12f, y - r * 0.38f, r * 0.78f, r * 0.58f, c)
        ink.oval(x - r * 0.3f, y - r * 0.6f, r * 0.28f, r * 0.16f, Hue.mix(c, -1, 0.6f))
    }

    private fun greenhouse(ink: Ink, x: Float, y: Float, r: Float) {
        ink.oval(x + r * 0.2f, y, r * 1.1f, r * 0.42f, 0x40203020)
        ink.oval(x, y, r * 1.02f, r * 0.42f, 0xFFF3EBD8.toInt())
        ink.oval(x - r * 0.35f, y - r * 0.3f, r * 0.38f, r * 0.36f, 0xFF4E9B45.toInt())
        ink.oval(x + r * 0.3f, y - r * 0.26f, r * 0.42f, r * 0.34f, 0xFF6DB84E.toInt())
        ink.oval(x, y - r * 0.52f, r * 0.3f, r * 0.32f, 0xFF58A648.toInt())
        ink.oval(x, y - r * 0.4f, r, r * 0.82f, 0x5CA8E8E6)
        val w = max(1f, 0.55f * dp)
        for (k in -1..1) ink.line(floatArrayOf(x + k * r * 0.62f, y + r * 0.12f, x + k * r * 0.5f, y - r * 0.72f, x, y - r * 1.2f), 0xD0FFFFFF.toInt(), w)
        ink.line(floatArrayOf(x - r * 0.95f, y - r * 0.4f, x, y - r * 0.24f, x + r * 0.95f, y - r * 0.4f), 0xD0FFFFFF.toInt(), w)
        ink.oval(x - r * 0.4f, y - r * 0.8f, r * 0.2f, r * 0.13f, 0xC0FFFFFF.toInt())
    }

    private fun plant(ink: Ink, s: PlantSite, index: Int, x: Float, y: Float, u: Float) {
        val big = (0.8f + min(0.6f, s.plant.capacityKw / 40_000f))
        when (s.plant.type) {
            PlantType.WIND -> {
                ink.oval(x + u * 0.12f, y, u * 0.16f, u * 0.06f, 0x40203020)
                ink.oval(x, y, u * 0.07f, u * 0.035f, 0xFFD9D3C4.toInt())
                ink.poly(0xFFF8FAF7.toInt(), x - u * 0.032f, y, x + u * 0.032f, y, x + u * 0.016f, y - u, x - u * 0.016f, y - u)
                ink.poly(0xFFCFD8D6.toInt(), x + u * 0.008f, y, x + u * 0.032f, y, x + u * 0.016f, y - u, x + u * 0.004f, y - u)
                // Ein grüner Ring am Fuß: die Ranken der Solarpunk-Welt
                ink.poly(0xFF6FB255.toInt(), x - u * 0.03f, y - u * 0.05f, x + u * 0.03f, y - u * 0.05f, x + u * 0.028f, y - u * 0.14f, x - u * 0.028f, y - u * 0.14f)
            }
            PlantType.SOLAR -> {
                ink.poly(0x30203020, x - u * 0.95f, y + u * 0.45f, x + u * 1.05f, y + u * 0.45f, x + u * 1.05f, y - u * 0.5f, x - u * 0.95f, y - u * 0.5f)
                for (r in 0..2) {
                    val b = y - u * 0.42f + r * u * 0.4f
                    ink.poly(PANEL, x - u * 0.92f, b, x + u * 0.92f, b, x + u * 0.98f, b - u * 0.27f, x - u * 0.86f, b - u * 0.27f)
                    ink.poly(PANEL_SHINE, x - u * 0.7f, b - u * 0.05f, x - u * 0.25f, b - u * 0.05f, x - u * 0.2f, b - u * 0.22f, x - u * 0.65f, b - u * 0.22f)
                }
            }
            PlantType.COAL -> {
                val z = u * big
                ink.oval(x, y + z * 0.1f, z * 1.5f, z * 0.45f, 0x90403A35.toInt())
                coolingTower(ink, x - z * 0.75f, y - z * 0.1f, z * 0.72f, z * 1.05f)
                if (s.plant.capacityKw > 15_000) coolingTower(ink, x - z * 0.15f, y - z * 0.28f, z * 0.72f, z * 1.05f)
                stack(ink, x + z * 0.95f, y - z * 0.1f, z * 0.2f, z * 1.55f, 0xFFA89F93.toInt())
                box(ink, x + z * 0.4f, y + z * 0.08f, z * 0.85f, z * 0.4f, z * 0.55f, 0xFF7C6A5C.toInt())
                box(ink, x + z * 0.18f, y + z * 0.16f, z * 0.45f, z * 0.3f, z * 0.32f, 0xFF93806F.toInt())
                ink.poly(0xFF2C2927.toInt(), x - z * 1.1f, y + z * 0.3f, x - z * 0.25f, y + z * 0.3f, x - z * 0.5f, y + z * 0.06f, x - z * 0.8f, y)
            }
            PlantType.GAS -> {
                val z = u * big
                ink.oval(x, y + z * 0.05f, z * 1.3f, z * 0.38f, 0x70605850)
                stack(ink, x - z * 0.55f, y - z * 0.1f, z * 0.17f, z * 1.15f, 0xFFB9B2A6.toInt())
                stack(ink, x - z * 0.25f, y - z * 0.15f, z * 0.17f, z * 1.15f, 0xFFB9B2A6.toInt())
                box(ink, x + z * 0.1f, y + z * 0.1f, z * 1.1f, z * 0.4f, z * 0.42f, 0xFF9B8D7C.toInt())
                dome(ink, x + z * 0.95f, y + z * 0.12f, z * 0.26f, 0xFFD6CDBD.toInt())
            }
            PlantType.BATTERY, PlantType.FLOW, PlantType.LIQUID_AIR, PlantType.CARNOT, PlantType.SEASONAL -> {
                ink.oval(x, y, u * 1.05f, u * 0.4f, 0x60D9E4C0)
                val c = when (s.plant.type) {
                    PlantType.BATTERY -> 0xFFF1F4EE; PlantType.FLOW -> 0xFF8FDCCB; PlantType.LIQUID_AIR -> 0xFFC4E9F2; PlantType.CARNOT -> 0xFFF2B48C; else -> 0xFFD9C2F2
                }.toInt()
                if (s.plant.type == PlantType.BATTERY) for (r in 0..1) for (i in 0..2) {
                    val bx = x + (i - 1) * u * 0.6f - r * u * 0.1f; val by = y - u * 0.22f + r * u * 0.42f
                    box(ink, bx, by, u * 0.46f, u * 0.24f, u * 0.3f, c, 0xFF7CC065.toInt())
                    ink.oval(bx - u * 0.12f, by - u * 0.15f, u * 0.05f, u * 0.05f, 0xFF35C77A.toInt())
                } else for (i in 0..2) {
                    val bx = x + (i - 1) * u * 0.62f; val r = u * 0.27f; val hh = u * 0.55f
                    ink.oval(bx, y, r, r * 0.4f, Hue.shade(c, 0.8f))
                    ink.poly(c, bx - r, y, bx + r, y, bx + r, y - hh, bx - r, y - hh)
                    ink.poly(Hue.shade(c, 0.84f), bx + r * 0.3f, y + r * 0.3f, bx + r, y, bx + r, y - hh, bx + r * 0.3f, y - hh)
                    ink.oval(bx, y - hh, r, r * 0.4f, Hue.shade(c, 1.1f))
                }
            }
            PlantType.BIOGAS -> {
                dome(ink, x - u * 0.5f, y, u * 0.42f, 0xFF7FBF5F.toInt())
                dome(ink, x + u * 0.42f, y + u * 0.08f, u * 0.48f, 0xFF93CC6B.toInt())
                box(ink, x, y + u * 0.28f, u * 0.42f, u * 0.22f, u * 0.26f, 0xFFD9A06B.toInt())
            }
            PlantType.HYDRO, PlantType.PUMPED -> {
                ink.oval(x, y - u * 0.35f, u * 1.15f, u * 0.5f, 0xFFB9A987.toInt())
                ink.oval(x, y - u * 0.38f, u * 1.02f, u * 0.41f, 0xFF3FA7C6.toInt())
                ink.oval(x - u * 0.3f, y - u * 0.48f, u * 0.36f, u * 0.09f, 0xFF9ADCEB.toInt())
                box(ink, x, y + u * 0.2f, u * 1.0f, u * 0.2f, u * 0.32f, 0xFFE4DCC6.toInt(), 0xFF7CC065.toInt())
            }
            else -> {
                // Geothermie, Kernreaktor, Fusion: helle Kuppel mit begrüntem Sockel
                val c = when (s.plant.type) { PlantType.GEOTHERMAL -> 0xFFE88F6A; PlantType.SMR -> 0xFFB9A6E8; else -> 0xFF8FE3E8 }.toInt()
                ink.oval(x, y + u * 0.08f, u * 1.05f, u * 0.4f, 0xFF8CC765.toInt())
                box(ink, x + u * 0.45f, y + u * 0.15f, u * 0.6f, u * 0.3f, u * 0.32f, 0xFFF0E9D6.toInt(), 0xFF7CC065.toInt())
                dome(ink, x - u * 0.25f, y + u * 0.05f, u * 0.55f, c)
            }
        }
    }

    private fun smog(ink: Ink, t: MapTransform) {
        for (s in land.sites) {
            val f = when (s.plant.type) { PlantType.COAL -> 1f; PlantType.GAS -> 0.5f; else -> continue }
            val x = t.screenX(s.main.x); val y = t.screenY(s.main.x, s.main.y)
            val r = max(620f * t.pxPerM, 60 * dp)
            for (i in 0..5) {
                val a = i * 1.05f
                ink.glow(x + cos(a) * r * 0.5f, y - r * 0.12f + sin(a) * r * 0.3f, r * 0.8f, r * 0.42f, Hue.alpha(0xFF9A9287.toInt(), 0.2f * f))
            }
        }
        // Grauer Schleier über dem ganzen Bild
        ink.poly(Hue.alpha(0xFFA39A8C.toInt(), (land.haze * 0.3f).toFloat()), 0f, 0f, t.widthPx, 0f, t.widthPx, t.heightPx, 0f, t.heightPx)
    }

    // ---------------------------------------------------------------- Bewegung

    private class Herd(val x: Double, val y: Double, val seed: Int, val deer: Boolean)

    /** Tiere: am Fuß der Windräder und auf sauberen Wiesen, mehr mit jedem Fortschritt beim Klimaschutz. */
    private val herds: List<Herd> by lazy {
        val out = ArrayList<Herd>()
        for (s in land.sites) if (s.plant.type == PlantType.WIND) for ((i, p) in s.spots.withIndex()) if (land.blight(p.x, p.y) < 0.15) out += Herd(p.x + 45, p.y - 35, s.plant.id * 31 + i, i % 2 == 0)
        val b = terrain.bounds
        for (i in (b.west / 400).toInt()..(b.east / 400).toInt()) for (j in (b.south / 400).toInt()..(b.north / 400).toInt()) {
            val x = (i + hash(i, j, 41)) * 400.0; val y = (j + hash(i, j, 42)) * 400.0
            if (terrain.cover(x, y) in "mso" && hash(i, j, 43) < 0.12 + 0.5 * land.bloom && land.blight(x, y) < 0.12) out += Herd(x, y, i * 97 + j, hash(i, j, 44) < 0.4)
        }
        out
    }

    /** [seconds] läuft fortlaufend, die Bewegungen sind langsam genug für wenige Bilder pro Sekunde. */
    fun animate(ink: Ink, t: MapTransform, seconds: Float) {
        fun off(x: Float, y: Float, m: Float) = x < -m || y < -m || x > t.widthPx + m || y > t.heightPx + m
        val mPerDp = t.metersPerDp(dp)
        if (mPerDp < 9) for (h in herds) {
            val s = max(3.4f * t.pxPerM, 3.6f * dp)
            val x = t.screenX(h.x); val y = t.screenY(h.x, h.y)
            if (off(x, y, 40 * dp)) continue
            for (k in 0 until 3) {
                val p = seconds * 0.12f + h.seed + k * 2.1f
                animal(ink, x + (k - 1) * s * 2.6f + sin(p) * s * 1.6f, y + (hash(h.seed, k, 45) - 0.5f) * s * 3, s, cos(p) > 0, h.deer)
            }
        }
        for (site in land.sites) {
            val p = site.plant
            val running = p.outageMonthsLeft == 0
            val u = unit(t, p.type)
            for ((i, s) in site.spots.withIndex()) {
                val x = t.screenX(s.x); val y = t.screenY(s.x, s.y)
                if (off(x, y, u * 4)) continue
                when (p.type) {
                    PlantType.WIND -> rotor(ink, x, y - u, u * 0.62f, if (running) seconds * 1.5f + i * 0.7f else i * 0.7f)
                    PlantType.COAL, PlantType.GAS -> if (running) {
                        val z = u * (0.8f + min(0.6f, p.capacityKw / 40_000f))
                        if (p.type == PlantType.COAL) {
                            smoke(ink, x + z * 0.95f, y - z * 1.65f, z * 0.2f, seconds, 0xFF4A4541.toInt(), 0.62f)
                            smoke(ink, x - z * 0.75f, y - z * 1.15f, z * 0.32f, seconds + 3, 0xFFD6D2CA.toInt(), 0.6f)
                        } else for (k in 0..1) smoke(ink, x - z * (0.55f - k * 0.3f), y - z * 1.28f, z * 0.13f, seconds + k * 2, 0xFF9C958A.toInt(), 0.5f)
                    }
                    PlantType.GEOTHERMAL -> if (running) smoke(ink, x - u * 0.25f, y - u * 0.7f, u * 0.12f, seconds, 0xFFFFFFFF.toInt(), 0.45f)
                    else -> Unit
                }
            }
        }
        // Vogelschwärme ziehen, wo die Luft sauber ist.
        val flocks = (1 + land.bloom * 3 - land.haze * 4).toInt()
        for (f in 0 until flocks) {
            val way = (seconds * (0.018f + f * 0.004f) + hash(f, 1, 51)) % 1f
            val x = (way * 1.4f - 0.2f) * t.widthPx; val y = t.heightPx * (0.12f + 0.6f * hash(f, 2, 52)) + sin(seconds * 0.3f + f) * 10 * dp
            for (k in 0 until 5) {
                val bx = x - abs(k - 2) * 7 * dp; val by = y + (k - 2) * 5 * dp; val q = 2.8f * dp; val flap = sin(seconds * 5 + k) * 1.4f * dp
                ink.line(floatArrayOf(bx - q, by - flap, bx, by, bx + q, by - flap), 0xE0F7FBF4.toInt(), 1.2f * dp)
            }
        }
    }

    private fun rotor(ink: Ink, x: Float, y: Float, r: Float, a: Float) {
        for (k in 0..2) {
            val b = a + k * 2.0944f
            val c = cos(b); val s = sin(b); val w = r * 0.055f
            ink.poly(0xFFFBFDFA.toInt(), x - s * w, y + c * w, x + c * r * 0.3f - s * w * 1.3f, y + s * r * 0.3f + c * w * 1.3f, x + c * r, y + s * r, x + s * w * 0.5f, y - c * w * 0.5f)
        }
        ink.oval(x, y, r * 0.085f, r * 0.085f, 0xFFE3B341.toInt())
    }

    private fun smoke(ink: Ink, x: Float, y: Float, r: Float, seconds: Float, c: Int, a: Float) {
        for (k in 0 until 7) {
            val f = (seconds * 0.09f + k / 7f) % 1f
            ink.glow(x + f * f * r * 13 + sin(f * 9 + k) * r * 0.5f, y - f * r * 10, r * (1.3f + f * 4.2f), r * (1.1f + f * 3.2f), Hue.alpha(c, a * (1 - f) * min(1f, f * 8)))
        }
    }

    private fun animal(ink: Ink, x: Float, y: Float, s: Float, right: Boolean, deer: Boolean) {
        val d = if (right) 1f else -1f
        val c = if (deer) 0xFF9C6437.toInt() else 0xFFF8F4EA.toInt()
        val leg = if (deer) 0xFF7A4C29.toInt() else 0xFF4C453D.toInt()
        ink.oval(x, y, s * 0.9f, s * 0.26f, 0x38203020)
        for (l in listOf(-0.5f, -0.3f, 0.3f, 0.5f)) ink.line(floatArrayOf(x + l * s, y - s * 0.5f, x + l * s, y), leg, max(1f, s * 0.13f))
        ink.oval(x, y - s * 0.72f, s * 0.74f, s * (if (deer) 0.32f else 0.44f), c)
        val hx = x + d * s * 0.92f; val hy = y - s * (if (deer) 1.35f else 0.95f)
        if (deer) ink.line(floatArrayOf(x + d * s * 0.55f, y - s * 0.8f, hx, hy), c, s * 0.24f)
        ink.oval(hx, hy, s * 0.27f, s * 0.2f, if (deer) c else leg)
        if (deer) {
            ink.line(floatArrayOf(hx, hy, hx - d * s * 0.05f, hy - s * 0.5f, hx + d * s * 0.22f, hy - s * 0.72f), leg, max(1f, s * 0.09f))
            ink.line(floatArrayOf(hx - d * s * 0.05f, hy - s * 0.42f, hx - d * s * 0.3f, hy - s * 0.68f), leg, max(1f, s * 0.09f))
        }
    }

    companion object {
        private const val PANEL = 0xFF274C7E.toInt()
        private const val PANEL_SHINE = 0xFF5E92CC.toInt()
        private val WALLS = intArrayOf(0xFFF7EED8.toInt(), 0xFFF3E3C3.toInt(), 0xFFEFE9DF.toInt(), 0xFFF2D9B8.toInt(), 0xFFE6EBDD.toInt())
        private val ROOFS = intArrayOf(0xFFC8694A.toInt(), 0xFFB65A41.toInt(), 0xFF626B78.toInt(), 0xFFD07F55.toInt(), 0xFF77706C.toInt())
        private val FLOWERS = intArrayOf(0xFFF6D24A.toInt(), 0xFFE9739B.toInt(), 0xFFF7F3EA.toInt(), 0xFF9E86E0.toInt(), 0xFFF08A4B.toInt())

        /** Weiches Rauschen von 0 bis 1. */
        internal fun noise(x: Double, y: Double, salt: Int): Float {
            val i = floor(x).toInt(); val j = floor(y).toInt()
            var u = (x - i).toFloat(); var v = (y - j).toFloat()
            u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v)
            val a = hash(i, j, salt); val b = hash(i + 1, j, salt); val c = hash(i, j + 1, salt); val d = hash(i + 1, j + 1, salt)
            return (a + (b - a) * u) * (1 - v) + (c + (d - c) * u) * v
        }
    }
}
