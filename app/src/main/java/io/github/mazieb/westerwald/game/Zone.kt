package io.github.mazieb.westerwald.game

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Wer gut wirtschaftet, bekommt mehr Verantwortung: Nachbarorte schließen sich an,
 * mit neuen Ortsnetzstationen, Last, Einwohnern und Bauplätzen. Die Anschlussleitung zahlt die Gemeinde,
 * den Ausbau dahinter bezahlst du.
 */
object Zone {
    const val MAX_LEVEL = 8
    const val MIN_MONTHS_BETWEEN = 24
    const val MIN_TRUST = 75.0
    const val MIN_RELIABILITY = 0.98

    private val names = listOf("Nordhang", "Am Bach", "Mühlenfeld", "Sonnenberg", "Kirchtal", "Heidehof", "Buchenau", "Wiesengrund")

    fun ready(state: GameState): Boolean =
        state.outcome == Outcome.RUNNING && state.zone < MAX_LEVEL && !state.zoneOffer &&
            state.starved.values.none { it >= 3 } &&
            state.month - state.lastZoneMonth >= MIN_MONTHS_BETWEEN &&
            state.mayorTrust >= MIN_TRUST && state.reliability >= MIN_RELIABILITY &&
            state.budgetMio >= 1.0 && state.spentOnBuildingMio >= 2.0 * (state.zone + 1) &&
            state.stations.none { it.outageMonthsLeft > 0 }

    /** Wenn die Bedingungen erfüllt sind, bittet ein Nachbarort um Anschluss. Du entscheidest (Politik › Planung). */
    fun offer(state: GameState): Pair<GameState, NewsItem?> {
        if (!ready(state)) return state to null
        val name = names[state.zone % names.size]
        val news = NewsItem(
            state.month, NewsIcon.HOUSE, NewsTone.INFO, "$name bittet um Anschluss",
            "Gute Arbeit hat sich herumgesprochen. Unter Politik › Planung kannst du die Zone erweitern oder ablehnen. Mehr Gebiet heißt mehr Last, mehr Gebühren und mehr Arbeit.",
        )
        return state.copy(zoneOffer = true) to news
    }

    fun decline(state: GameState): GameState = state.copy(zoneOffer = false, lastZoneMonth = state.month)

    /** Nimmt die Anfrage an: die Zone wächst um einen Nachbarort. */
    fun accept(state: GameState): Pair<GameState, NewsItem?> {
        if (!state.zoneOffer || state.zone >= MAX_LEVEL) return state to null
        val z = state.zone + 1
        val name = names[(z - 1) % names.size]
        val count = 2 + z
        val grid = state.stations.filter { it.kind != StationKind.INFEED }
        val cx = grid.sumOf { it.x } / grid.size
        val cy = grid.sumOf { it.y } / grid.size
        val reach = grid.maxOf { hypot(it.x - cx, it.y - cy) }
        val radius = reach + 350.0 + 100.0 * z
        val scale = 1.0 + 0.35 * (z - 1)

        val stations = state.stations.toMutableList()
        val lines = state.lines.toMutableList()
        val baseLoad = state.baseLoadKw.toMutableMap()
        val residents = state.residents.toMutableMap()
        val mood = state.mood.toMutableMap()
        val sites = state.sites.toMutableList()
        var nextId = state.nextId
        var siteId = (state.sites.maxOfOrNull { it.id } ?: 0) + 1
        val phase = z * 0.9
        for (i in 0 until count) {
            val a = phase + 2 * Math.PI * i / count
            val x = cx + radius * cos(a)
            val y = cy + radius * sin(a)
            val house = 170.0 * scale
            val flats = 80.0 * scale
            val shop = if (i % 2 == 0) 60.0 * scale else 0.0
            val industry = if (i % 3 == 2) 120.0 * scale else 0.0
            val peak = house + flats + shop + industry
            val kw = (((peak * 1.5) / 50).toInt() + 1) * 50
            val id = "z${z}_$i"
            stations += Station(id, StationKind.SECONDARY, "ONS $name ${i + 1}", x, y, kw)
            baseLoad[id] = mapOf(
                BuildingType.HOUSE to house, BuildingType.APARTMENTS to flats,
                BuildingType.COMMERCIAL to shop, BuildingType.INDUSTRIAL to industry,
            ).filterValues { it > 0.0 }
            residents[id] = house * 2.5 + flats * 3.5
            mood[id] = Rules.START_MOOD
            // Anschluss an die nächste vorhandene Station (nicht an die Einspeisung).
            val near = (grid + stations.filter { it.id != id && it.id.startsWith("z") }).minBy { hypot(it.x - x, it.y - y) }
            val path = doubleArrayOf(near.x, near.y, x, y)
            lines += Line(
                id = nextId++, voltage = Voltage.MV, from = near.id, to = id,
                capacityKw = max(2000, ((peak * 2.0) / 500).toInt() * 500 + 500),
                lengthM = hypot(near.x - x, near.y - y), path = path,
            )
            for (k in 0 until 3) {
                val aa = a + (k - 1) * 0.6
                sites += Site(siteId++, x + 120 * cos(aa), y + 120 * sin(aa), id, "$name ${i + 1}", null)
            }
        }
        val grown = state.copy(
            stations = stations, lines = lines, baseLoadKw = baseLoad, residents = residents, mood = mood,
            sites = sites, nextId = nextId, zone = z, lastZoneMonth = state.month, zoneOffer = false,
        )
        // Der Vergleichswert für CO₂ wächst mit der Zone, sonst sähe jede Erweiterung wie ein Rückschritt aus.
        val grownBaseline = state.co2BaselineTons + (Society.baseline(grown) - Society.baseline(state))
        val news = NewsItem(
            state.month, NewsIcon.HOUSE, NewsTone.GOOD, "Zone wächst: $name schließt sich an",
            "Gute Arbeit! $count neue Ortsnetzstationen mit Wohnungen und Gewerbe sind angeschlossen. Prüfe im Menü Netz › Engpässe, wo sie dein Netz belasten.",
            big = true,
        )
        return grown.copy(co2BaselineTons = grownBaseline) to news
    }
}
