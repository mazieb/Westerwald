package io.github.mazieb.westerwald.world

import io.github.mazieb.westerwald.game.BuildingType
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.MapData
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.SettlementKind
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.Trend
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

data class Spot(val x: Double, val y: Double)

/** Wo eine Anlage in der Landschaft steht: Windräder und Solarfelder haben mehrere Plätze. */
data class PlantSite(val plant: Plant, val spots: List<Spot>) {
    val main: Spot get() = spots.first()
}

/** Wie grün die Häuser an einer Ortsnetzstation sind, je 0 bis 1. */
data class ZoneLook(val solar: Double, val heatPump: Double, val cars: Double) {
    val green: Double get() = (solar + heatPump) / 2
}

/**
 * Übersetzt die Entscheidungen des Spielers in das Aussehen der Landschaft. Reine Darstellung:
 * Nichts davon wirkt auf das Spiel zurück.
 */
class Landscape(state: GameState, map: MapData, val terrain: Terrain, known: Map<Int, Spot> = emptyMap()) {
    private class Source(val x: Double, val y: Double, val radius: Double, val strength: Double)

    val month: Int = state.monthOfYear
    val sites: List<PlantSite> = PlantSites.place(state, map, terrain, known)

    /** Fortschritt beim Klimaschutz, 0 bis 1: mehr Blumen, Tiere und klare Luft. */
    val bloom: Double = (state.metrics.co2ReductionPct / 100).coerceIn(0.0, 1.0)

    private val sources: List<Source> = sites.mapNotNull { s ->
        val (full, max) = when (s.plant.type) {
            PlantType.COAL -> 6_000.0 to 1.0
            PlantType.GAS -> 12_000.0 to 0.6
            else -> return@mapNotNull null
        }
        // Eine alte Anlage hat ihre Umgebung stärker gezeichnet als eine neue.
        val age = 0.55 + 0.45 * min(1.0, s.plant.ageMonths / 48.0)
        val strength = max * (1 - exp(-s.plant.capacityKw / full)).coerceAtLeast(0.45) * age
        Source(s.main.x, s.main.y, s.plant.type.pollutionRadiusM * (0.45 + 0.4 * strength), strength)
    } + state.settlements.filter { it.kind == SettlementKind.INDUSTRY }.map { Source(it.x, it.y, 260.0, 0.35) }

    /** Dunst über der ganzen Gegend, 0 bis 1. */
    val haze: Double = (sources.filter { it.radius > 300 }.sumOf { it.strength } * 0.35).coerceAtMost(0.7)

    /** Wie stark ein Ort unter Kohle und Gas leidet: 0 sauber, 1 verödet. */
    fun blight(x: Double, y: Double): Double {
        var clean = 1.0
        for (s in sources) {
            val d = hypot(x - s.x, y - s.y) / s.radius
            if (d < 1) clean *= 1 - s.strength * (1 - d * d).pow(1.3)
        }
        return 1 - clean
    }

    private val zones: Map<String, ZoneLook> = state.stations.filter { it.kind == StationKind.SECONDARY }.associate { st ->
        val base = state.baseLoadKw[st.id]?.values?.sum() ?: 0.0
        // Wurzel: Auch die ersten Anlagen sollen auf den Dächern zu sehen sein.
        fun share(t: Trend) = if (base <= 0) 0.0 else sqrt(((state.trendKw[t]?.get(st.id) ?: 0.0) / (base * t.cap)).coerceIn(0.0, 1.0))
        st.id to ZoneLook(share(Trend.PV), share(Trend.HEAT_PUMP), share(Trend.WALLBOX))
    }
    private val average = if (zones.isEmpty()) ZoneLook(0.0, 0.0, 0.0) else
        ZoneLook(zones.values.map { it.solar }.average(), zones.values.map { it.heatPump }.average(), zones.values.map { it.cars }.average())

    /** Ohne Station (Umland) gilt der Durchschnitt des Netzes. */
    fun zone(stationId: String?): ZoneLook = zones[stationId] ?: average

    companion object {
        /** Ab hier verlassen Bewohner ihre Häuser. */
        const val ABANDON_FROM = 0.3

        /** Fester Zufallswert 0 bis 1 je Feld: Die Landschaft sieht bei jedem Zeichnen gleich aus. */
        fun hash(a: Int, b: Int, salt: Int = 0): Float {
            var h = a * 374761393 + b * 668265263 + salt * 1274126177
            h = (h xor (h ushr 13)) * 1274126177
            return ((h xor (h ushr 16)) and 0xFFFFFF) / 16777216f
        }
    }
}

/** Sucht für jede Anlage am Umspannwerk einen passenden Platz: Windräder auf Kuppen, Solar auf Äcker, Kohle an den Rand. */
object PlantSites {
    private const val REACH = 2300.0
    private const val STEP = 100

    fun place(state: GameState, map: MapData, terrain: Terrain, known: Map<Int, Spot>): List<PlantSite> {
        // Häuser und Neubauflächen in Feldern von 100 m, damit der Abstand schnell zu prüfen ist.
        val built = HashSet<Long>()
        fun key(i: Int, j: Int) = i.toLong() shl 32 xor (j.toLong() and 0xFFFFFFFFL)
        fun cell(v: Double) = floor(v / STEP).toInt()
        for (b in map.buildings) if (b.peakKw > 0) built += key(cell(b.x), cell(b.y))
        for (s in state.sites) built += key(cell(s.x), cell(s.y))
        for (s in state.settlements) built += key(cell(s.x), cell(s.y))
        for (s in state.stations) built += key(cell(s.x), cell(s.y))
        fun free(x: Double, y: Double, cells: Int): Boolean {
            for (i in -cells..cells) for (j in -cells..cells) if (key(cell(x) + i, cell(y) + j) in built) return false
            return terrain.cover(x, y) !in "wric"
        }
        val taken = ArrayList<Spot>()
        fun apart(x: Double, y: Double, d: Double) = taken.none { hypot(it.x - x, it.y - y) < d }

        // Fernkraftwerke stehen weit weg und sind hier nicht zu sehen.
        return state.plants.filter { state.station(it.stationId)?.kind != StationKind.INFEED }.sortedBy { it.id }.map { p ->
            val st = state.station(p.stationId)
            val here = Spot(p.x, p.y)
            val spots = if (st == null || st.kind != StationKind.SUBSTATION) listOf(here) else {
                val first = if (p.name != null) here else known[p.id] ?: best(p.type, st.x, st.y, terrain, ::free, ::apart) ?: here
                when (p.type) {
                    PlantType.WIND -> grow(first, ceil(p.capacityKw / 3000.0).toInt().coerceIn(1, 12), 240.0, 1500) { x, y ->
                        if (!free(x, y, 1) || !apart(x, y, 220.0)) null else terrain.height(x, y) * 6.0 - hypot(x - first.x, y - first.y) * 0.45
                    }
                    PlantType.SOLAR -> grow(first, ceil(p.capacityKw / 500.0).toInt().coerceIn(1, 60), 70.0, 900) { x, y ->
                        if (!free(x, y, 0) || terrain.cover(x, y) == 'f' || !apart(x, y, 70.0)) null else -maxOf(kotlin.math.abs(x - first.x), kotlin.math.abs(y - first.y))
                    }
                    else -> listOf(first)
                }
            }
            taken += spots
            PlantSite(p, spots)
        }
    }

    private fun best(
        type: PlantType, cx: Double, cy: Double, terrain: Terrain,
        free: (Double, Double, Int) -> Boolean, apart: (Double, Double, Double) -> Boolean,
    ): Spot? {
        var top: Spot? = null
        var score = Double.NEGATIVE_INFINITY
        val n = (REACH / STEP).toInt()
        for (i in -n..n) for (j in -n..n) {
            val x = cx + i * STEP + 50; val y = cy + j * STEP + 50
            val d = hypot(x - cx, y - cy)
            if (d > REACH || !free(x, y, if (type == PlantType.WIND || type == PlantType.COAL) 2 else 1) || !apart(x, y, 260.0)) continue
            val h = terrain.height(x, y)
            val slope = hypot((terrain.height(x + 60, y) - h).toDouble(), (terrain.height(x, y + 60) - h).toDouble())
            val c = terrain.cover(x, y)
            val v = when (type) {
                PlantType.WIND -> h * 8.0 - d * 1.1
                PlantType.PUMPED -> h * 8.0 - d * 0.9 - slope * 10
                PlantType.SOLAR -> (if (c == 'f') -900.0 else 0.0) - slope * 25 - d * 0.5
                PlantType.HYDRO -> -h * 6.0 - d * 0.4
                PlantType.COAL -> -kotlin.math.abs(d - 650) - slope * 15
                else -> (if (c == 'f') -250.0 else 0.0) - kotlin.math.abs(d - 450) - slope * 15
            }
            if (v > score) { score = v; top = Spot(x, y) }
        }
        return top
    }

    /** Nimmt nacheinander die besten freien Plätze um [first]. Ein Ausbau verschiebt die bestehenden nicht. */
    private fun grow(first: Spot, count: Int, gap: Double, reach: Int, score: (Double, Double) -> Double?): List<Spot> {
        val out = mutableListOf(first)
        if (count == 1) return out
        val step = (gap / 2).toInt()
        val n = reach / step
        val list = ArrayList<Pair<Double, Spot>>()
        for (i in -n..n) for (j in -n..n) {
            val x = first.x + i * step; val y = first.y + j * step
            score(x, y)?.let { list += it to Spot(x, y) }
        }
        for ((_, s) in list.sortedByDescending { it.first }) {
            if (out.size >= count) break
            if (out.none { hypot(it.x - s.x, it.y - s.y) < gap * 0.95 }) out += s
        }
        return out
    }
}
