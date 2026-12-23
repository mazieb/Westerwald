package io.github.mazieb.westerwald.game

import kotlin.math.floor

/** Zuschaltbare Kartenebenen. [limits] sind die Untergrenzen der Farbstufen je Hektar. */
enum class MapLayer(val label: String, val unit: String, val trend: Trend?, val limits: List<Double>) {
    PV("Dach-PV", "kW je Hektar", Trend.PV, listOf(0.0, 5.0, 15.0, 30.0, 60.0)),
    HEAT_PUMP("Wärmepumpen", "kW je Hektar", Trend.HEAT_PUMP, listOf(0.0, 5.0, 15.0, 30.0, 60.0)),
    CARS("Elektromobilität", "kW je Hektar", Trend.WALLBOX, listOf(0.0, 5.0, 15.0, 30.0, 60.0)),
    HOME_STORAGE("Private Speicher", "kW je Hektar", Trend.HOME_STORAGE, listOf(0.0, 2.0, 5.0, 10.0, 20.0)),
    ENERGY("Energiedichte", "MWh je Hektar und Jahr", null, listOf(0.0, 50.0, 150.0, 300.0, 600.0));

    /** Farbstufe von 0 bis 4. */
    fun step(value: Double): Int = limits.indexOfLast { value >= it }.coerceAtLeast(0)
}

/** Ein Hektar der Karte, [x] und [y] sind die linke untere Ecke in Metern. */
data class LayerCell(val x: Double, val y: Double, val value: Double)

data class LayerGrid(val layer: MapLayer, val cells: List<LayerCell>, val total: Double)

/**
 * Verteilt die Werte der Ortsnetze auf Felder von einem Hektar. Das Spiel kennt Wärmepumpen, Wallboxen, Dach-PV und
 * Heimspeicher nur je Ortsnetz, deshalb werden sie nach dem Strombedarf auf die Gebäude verteilt.
 */
object MapLayers {
    const val CELL_M = 100.0

    fun grid(state: GameState, map: MapData, layer: MapLayer): LayerGrid {
        val cells = HashMap<Pair<Int, Int>, Double>()
        fun add(x: Double, y: Double, v: Double) {
            if (v > 0) cells.merge(floor(x / CELL_M).toInt() to floor(y / CELL_M).toInt(), v, Double::plus)
        }
        // Volle Last über das Jahr in MWh je kW Spitze.
        val mwhPerKw = 12 * Rules.HOURS_PER_MONTH * Rules.LOAD_FACTOR / 1000.0
        val byStation = map.buildings.filter { it.stationId != null && it.peakKw > 0 && it.type != BuildingType.OTHER }.groupBy { it.stationId }

        for (st in state.stations.filter { it.kind == StationKind.SECONDARY }) {
            val all = byStation[st.id].orEmpty()
            val homes = all.filter { it.type == BuildingType.HOUSE || it.type == BuildingType.APARTMENTS }.ifEmpty { all }
            fun spread(total: Double) {
                val sum = homes.sumOf { it.peakKw }
                if (sum > 0) homes.forEach { add(it.x, it.y, total * it.peakKw / sum) }
                // Angeschlossene Nachbarorte haben keine Gebäude auf der Karte: gleichmäßig um die Station.
                else for (i in -1..1) for (j in -1..1) add(st.x + i * CELL_M, st.y + j * CELL_M, total / 9)
            }
            fun trend(t: Trend) = state.trendKw[t]?.get(st.id) ?: 0.0
            if (layer.trend != null) spread(trend(layer.trend))
            else {
                val use = (1 - state.savingFraction) * mwhPerKw
                if (all.isEmpty()) spread(state.baseLoadKw[st.id].orEmpty().entries.sumOf { (t, kw) -> kw * GameEngine.growth(t.growthPerMonth, state.month) } * use)
                else for ((type, houses) in all.groupBy { it.type }) {
                    // Nach dem Spielstand skaliert: Bei schlechter Versorgung ziehen Bewohner und Betriebe weg.
                    val now = (state.baseLoadKw[st.id]?.get(type) ?: 0.0) * GameEngine.growth(type.growthPerMonth, state.month)
                    val sum = houses.sumOf { it.peakKw }
                    houses.forEach { add(it.x, it.y, now * it.peakKw / sum * use) }
                }
                // Wärmepumpen laufen übers Jahr im Mittel mit halber Leistung.
                spread((trend(Trend.HEAT_PUMP) * 0.5 + trend(Trend.WALLBOX)) * use)
            }
        }
        if (layer == MapLayer.ENERGY) state.settlements.forEach { add(it.x, it.y, it.loadKw * (1 - state.savingFraction) * mwhPerKw) }
        val list = cells.map { (k, v) -> LayerCell(k.first * CELL_M, k.second * CELL_M, v) }
        return LayerGrid(layer, list, list.sumOf { it.value })
    }
}
