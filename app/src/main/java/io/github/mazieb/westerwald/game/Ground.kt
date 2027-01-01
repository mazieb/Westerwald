package io.github.mazieb.westerwald.game

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Was in der Region knapp ist. */
enum class Resource(val label: String) {
    LAND("Freie Flächen"),
    WIND("Windflächen"),
    WATER("Wasserkraft"),
    BIOMASS("Gülle und Pflanzen für Biogas"),
    HEAT("Erdwärme"),
    HEIGHT("Gefälle für Pumpspeicher"),
}

/** Belegt und vorhanden: bei [Resource.LAND] in Hektar, sonst in MW. */
data class ResourceUse(val resource: Resource, val used: Double, val total: Double) {
    val free: Double get() = max(0.0, total - used)
}

/**
 * Platz und natürliche Vorkommen. Vor Ort ist beides knapp und wächst nur mit der Zone.
 * Was nicht passt, entsteht anderswo und kommt über das Überlandnetz: Solche Fernkraftwerke hängen an der
 * Einspeisung, teilen sich deren Anschluss mit dem Zukauf und fallen bei einer Störung im Überlandnetz mit aus.
 * Alle Größen sind Annahmen für das Spiel, in realistischer Größenordnung.
 */
object Ground {
    /** Ab diesem Anteil der Windflächen sind die guten Kuppen vergeben. */
    private const val GOOD_WIND_SHARE = 0.3
    /** Ertrag der letzten, windarmen Flächen gegenüber den Kuppen. */
    private const val WORST_WIND = 0.5
    /** Wind an der Küste und Sonne im Süden bringen etwas mehr. */
    private const val FAR_YIELD = 1.1

    fun isFar(state: GameState, stationId: String) = state.station(stationId)?.kind == StationKind.INFEED

    fun resourceOf(type: PlantType): Resource = when (type) {
        PlantType.WIND -> Resource.WIND
        PlantType.HYDRO -> Resource.WATER
        PlantType.BIOGAS -> Resource.BIOMASS
        PlantType.GEOTHERMAL -> Resource.HEAT
        PlantType.PUMPED -> Resource.HEIGHT
        else -> Resource.LAND
    }

    /** Verbrauch je MW: Hektar bei Flächen, sonst zählt die Leistung selbst. */
    fun needPerMw(state: GameState, type: PlantType): Double = when (type) {
        PlantType.SOLAR -> if (state.has(Tech.AGRI_PV)) 0.5 else 1.0
        PlantType.COAL -> 0.5
        PlantType.GAS, PlantType.SEASONAL, PlantType.SMR, PlantType.FUSION -> 0.1
        PlantType.BATTERY, PlantType.FLOW, PlantType.LIQUID_AIR, PlantType.CARNOT -> 0.05
        else -> 1.0
    }

    fun total(state: GameState, r: Resource): Double = when (r) {
        Resource.LAND -> 30.0 + 12.0 * state.zone
        Resource.WIND -> 15.0 + 6.0 * state.zone
        Resource.WATER -> 1.0 + 0.5 * (state.zone / 2)
        Resource.BIOMASS -> 3.0 + state.zone
        Resource.HEAT -> if (state.has(Tech.DEEP_GEO)) 20.0 else 6.0
        Resource.HEIGHT -> if (state.has(Tech.MINE_PUMPED)) 30.0 else 10.0
    }

    /** Belegt durch Anlagen und Baustellen vor Ort. [without] zählt nicht mit, weil es ersetzt wird. */
    private fun used(state: GameState, r: Resource, without: Int? = null): Double {
        fun need(t: PlantType, kw: Int) = if (resourceOf(t) == r) kw / 1000.0 * needPerMw(state, t) else 0.0
        var sum = 0.0
        for (p in state.plants) if (p.id != without && state.station(p.stationId)?.kind == StationKind.SUBSTATION) sum += need(p.type, p.capacityKw)
        for (project in state.projects) when (val o = project.order) {
            is BuildOrder.BuildPlant -> if (!isFar(state, o.stationId)) sum += need(o.type, o.capacityKw)
            // Während des Umbaus zählt, was zusätzlich gebraucht wird.
            is BuildOrder.Repower -> state.plants.firstOrNull { it.id == o.plantId && !isFar(state, it.stationId) }?.let { old ->
                sum += max(0.0, need(o.type, o.capacityKw) - need(old.type, old.capacityKw))
            }
            else -> Unit
        }
        return sum
    }

    fun use(state: GameState): List<ResourceUse> = Resource.entries.map { ResourceUse(it, used(state, it), total(state, it)) }

    /** So viel lässt sich über das Überlandnetz höchstens anbinden, in kW. 0 heißt: wird dort nicht angeboten. */
    private fun farLimitKw(state: GameState, type: PlantType, region: Region?): Int = if (region != null) region.limitKw(state, type) else when (type) {
        PlantType.OFFSHORE -> 150_000
        PlantType.WIND -> 60_000
        PlantType.SOLAR -> 100_000
        PlantType.COAL, PlantType.GAS -> 150_000
        PlantType.HYDRO -> 10_000
        PlantType.BIOGAS -> 10_000
        PlantType.GEOTHERMAL -> 30_000
        PlantType.PUMPED -> 40_000
        PlantType.SMR -> 200_000
        PlantType.FUSION -> 400_000
        else -> 0
    }

    /** So viel kW dieses Typs passen noch an die Station. [replacing] räumt dabei seinen Platz. */
    fun freeKw(state: GameState, type: PlantType, stationId: String, replacing: Plant? = null, region: Region? = replacing?.region): Int {
        val kind = state.station(stationId)?.kind ?: return 0
        val free = when (kind) {
            StationKind.SECONDARY -> 0
            StationKind.INFEED -> {
                val taken = state.plants.filter { it.type == type && it.region == region && it.id != replacing?.id && isFar(state, it.stationId) }.sumOf { it.capacityKw } +
                    state.projects.sumOf { p -> (p.order as? BuildOrder.BuildPlant)?.takeIf { it.type == type && it.region == region && isFar(state, it.stationId) }?.capacityKw ?: 0 }
                farLimitKw(state, type, region) - taken
            }
            StationKind.SUBSTATION -> if (!Home.allows(type)) 0 else {
                val r = resourceOf(type)
                ((total(state, r) - used(state, r, replacing?.id)) / needPerMw(state, type) * 1000 + 1e-6).toInt()
            }
        }
        // Ein Neubau in alter Größe geht immer, auch wenn die Anlage aus der Zeit vor den Grenzen stammt.
        return max(free, if (replacing?.type == type) replacing.capacityKw else 0).coerceAtLeast(0)
    }

    /** Erlaubte Größen mit dem Platz, der noch da ist, oder null, wenn nichts mehr passt. */
    fun range(state: GameState, type: PlantType, stationId: String, replacing: Plant? = null, region: Region? = replacing?.region, deal: Deal = replacing?.deal ?: Deal.OWN): KwRange? {
        if (!Deals.offers(deal, type)) return null
        val kind = state.station(stationId)?.kind ?: return null
        val r = Deals.range(Placement.plantRange(type, kind) ?: return null, deal)
        val top = min(r.max, freeKw(state, type, stationId, replacing, region) / r.step * r.step)
        val same = replacing?.takeIf { it.type == type }?.capacityKw ?: 0
        // Krumme Größen alter Anlagen bleiben erlaubt.
        val max = max(top, min(same, r.max))
        return if (max < r.min) null else r.copy(max = max)
    }

    /** Anlagen am Umspannwerk oder in der Ferne, die gerade gebaut werden könnten, unabhängig vom Platz. */
    fun offered(state: GameState, stationId: String): List<PlantType> {
        val kind = state.station(stationId)?.kind ?: return emptyList()
        return PlantType.entries.filter { Placement.plantRange(it, kind) != null && (kind != StationKind.SUBSTATION || Home.allows(it)) && GameEngine.unlocked(state, it) }
    }

    // ---- Ertrag am Standort ------------------------------------------------------------------

    /** Ertrag der Windflächen beim Anteil [x]: erst die Kuppen, dann immer schwächere Lagen. */
    private fun windAt(x: Double): Double =
        if (x <= GOOD_WIND_SHARE) 1.0 else max(WORST_WIND, 1.0 - (1.0 - WORST_WIND) * (x - GOOD_WIND_SHARE) / (1 - GOOD_WIND_SHARE))

    /** Mittlerer Ertrag der Flächen von [fromKw] bis [toKw]. */
    private fun windMean(state: GameState, fromKw: Int, toKw: Int): Double {
        val total = total(state, Resource.WIND) * 1000
        if (toKw <= fromKw) return windAt(fromKw / total)
        val n = 20
        return (0 until n).sumOf { windAt((fromKw + (toKw - fromKw) * (it + 0.5) / n) / total) } / n
    }

    private fun localWindKw(state: GameState) =
        state.plants.filter { it.type == PlantType.WIND && !isFar(state, it.stationId) }.sumOf { it.capacityKw }

    /** Ertrag der laufenden Anlagen dieses Typs an der Station gegenüber einem guten Standort in der Region. */
    fun siteYield(state: GameState, type: PlantType, stationId: String): Double = when {
        isFar(state, stationId) -> if (type == PlantType.WIND || type == PlantType.SOLAR) FAR_YIELD else 1.0
        type == PlantType.WIND -> windMean(state, 0, localWindKw(state))
        else -> 1.0
    }

    fun siteYield(state: GameState, p: Plant): Double = p.region?.fits?.get(p.type)?.yield ?: siteYield(state, p.type, p.stationId)

    /** Eignung des Standorts. Sind die guten Windlagen weg, sinkt sie. */
    fun grade(state: GameState, type: PlantType, stationId: String, region: Region? = null): Grade {
        val g = (if (region != null) region.fits[type] else Home.fits[type])?.grade ?: Grade.FAIR
        return if (region == null && type == PlantType.WIND && newYield(state, type, stationId, 1500) < 0.8) g.worse else g
    }

    /** Ertrag für [kw] zusätzliche Leistung: Beim Wind sind dann nur noch die nächstbesten Flächen frei. */
    fun newYield(state: GameState, type: PlantType, stationId: String, kw: Int, replacing: Plant? = null, region: Region? = replacing?.region): Double {
        region?.fits?.get(type)?.let { return it.yield }
        if (type != PlantType.WIND || isFar(state, stationId)) return siteYield(state, type, stationId)
        val building = state.projects.sumOf { p -> (p.order as? BuildOrder.BuildPlant)?.takeIf { it.type == type && !isFar(state, it.stationId) }?.capacityKw ?: 0 }
        val old = localWindKw(state) + building - (replacing?.takeIf { it.type == type }?.capacityKw ?: 0)
        return windMean(state, old, old + kw)
    }

    /** Volllaststunden im Jahr: So lange müsste die Anlage mit voller Leistung laufen, um ihren Jahresertrag zu liefern. */
    fun fullLoadHours(state: GameState, type: PlantType, siteYield: Double): Int =
        ((0 until 12).map { (type.availability(it) * GameEngine.techYield(state, type) * siteYield).coerceAtMost(0.95) }.average() * Rules.LOAD_FACTOR * 8760).roundToInt()
}
